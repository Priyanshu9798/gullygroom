// Disposable local image check. No hosted endpoints, provider credentials or persistent volumes.
const { spawnSync } = require('node:child_process');
const { randomUUID, generateKeyPairSync, randomBytes } = require('node:crypto');
const assert = require('node:assert/strict');

const image = 'gullygroom-backend:be8-v59';
const network = `gg-be8-${randomUUID().slice(0, 8)}`;
const containers = [];
function docker(args, allowFailure = false) {
  const result = spawnSync('docker', args, { encoding: 'utf8', timeout: 180000, maxBuffer: 4 * 1024 * 1024 });
  if (!allowFailure && result.status !== 0) throw new Error(`docker ${args[0]} failed: ${result.stderr.slice(-500)}`);
  return ((result.stdout || '') + (args[0] === 'logs' ? result.stderr || '' : '')).trim();
}
function run(alias, memory, variables, extra, imageName, command = []) {
  const id = docker(['run', '-d', '--pull=never', '--network', network, '--network-alias', alias,
    '--memory', memory, ...Object.keys(variables).flatMap(name => ['-e', name]),
    ...extra, imageName, ...command]);
  containers.push(id);
  return id;
}
function delay(ms) { return new Promise(resolve => setTimeout(resolve, ms)); }

async function main() {
  const identity = docker(['image', 'inspect', '--format', '{{.Id}}', image]);
  assert.match(identity, /^sha256:[0-9a-f]{64}$/);
  const password = randomUUID() + randomUUID();
  const redisPassword = randomUUID();
  const pair = generateKeyPairSync('rsa', { modulusLength: 2048 });
  const fixtureEnv = {
    POSTGRES_PASSWORD: password,
    DB_USERNAME: 'postgres', DB_PASSWORD: password,
    DB_URL: 'jdbc:postgresql://fixture-pg:5432/gullygroom',
    REDIS_HOST: 'fixture-redis', REDIS_PORT: '6379', REDIS_PASSWORD: redisPassword,
    JWT_PRIVATE_KEY_PEM: pair.privateKey.export({ type: 'pkcs8', format: 'pem' }),
    JWT_PUBLIC_KEY_PEM: pair.publicKey.export({ type: 'spki', format: 'pem' }),
    JWT_ISSUER: 'https://local.invalid', JWT_AUDIENCE: 'local',
    OTP_HMAC_SECRET: randomUUID() + randomUUID(),
    MFA_ENCRYPTION_KEY: randomBytes(32).toString('hex'),
    STAFF_INVITATION_ENCRYPTION_KEY_BASE64: randomBytes(32).toString('base64'),
    SPRING_PROFILES_ACTIVE: 'prod', AUTH_COOKIE_SECURE: 'true',
    CORS_ALLOWED_ORIGINS: 'https://local.invalid',
    MEDIA_INGESTION_ENABLED: 'false', EMAIL_PROVIDER: 'none', SMS_PROVIDER: 'none',
    BOOKING_EMAIL_ENABLED: 'false', GG_ADMIN_PROVISION_ENABLED: 'false',
    RAZORPAY_KEY_ID: '', RAZORPAY_KEY_SECRET: '', RAZORPAY_WEBHOOK_SECRET: '',
  };
  Object.assign(process.env, fixtureEnv);
  docker(['network', 'create', network]);
  try {
    const pg = run('fixture-pg', '384m', { POSTGRES_PASSWORD: password }, [], 'postgres:18-alpine',
      ['-c', 'shared_buffers=32MB', '-c', 'max_connections=20']);
    run('fixture-redis', '96m', { REDIS_PASSWORD: redisPassword }, [], 'redis:7.4.12-alpine',
      ['sh', '-c', 'exec redis-server --requirepass "$REDIS_PASSWORD" --maxmemory 64mb --save "" --appendonly no']);
    let pgReady = false;
    for (let i = 0; i < 40; i++) {
      if (spawnSync('docker', ['exec', pg, 'pg_isready', '-U', 'postgres'], { stdio: 'ignore' }).status === 0) { pgReady = true; break; }
      await delay(1000);
    }
    assert.ok(pgReady, 'PostgreSQL readiness');
    docker(['exec', pg, 'createdb', '-U', 'postgres', 'gullygroom']);
    const started = Date.now();
    const app = run('fixture-app', '1024m', fixtureEnv,
      ['--cpus', '2', '-p', '127.0.0.1::9000'], identity);
    const address = docker(['port', app, '9000/tcp']).split('\n')[0];
    assert.match(address, /^127\.0\.0\.1:\d+$/);
    const base = `http://${address}`;
    async function get(path) {
      try { return await fetch(base + path, { signal: AbortSignal.timeout(2500) }); }
      catch { return null; }
    }
    let ready = false;
    for (let i = 0; i < 150; i++) {
      const response = await get('/actuator/health/readiness');
      if (response?.status === 200) { ready = true; break; }
      const state = docker(['inspect', '--format', '{{.State.Running}} {{.State.OOMKilled}}', app]);
      if (state !== 'true false') {
        const diagnostics = docker(['logs', '--tail', '100', app]).split('\n')
          .filter(line => !line.includes('connect() failed') && !line.includes('HTTP/1.1'))
          .slice(-12).map(line => line.slice(0, 500)).join('\n');
        throw new Error(`App exited before readiness: ${state}\n${diagnostics}`);
      }
      await delay(1000);
    }
    assert.ok(ready, 'Application readiness within 150 seconds');
    console.log(`readiness_seconds=${((Date.now() - started) / 1000).toFixed(2)}`);
    const flyway = docker(['exec', pg, 'psql', '-U', 'postgres', '-d', 'gullygroom', '-XAt', '-v', 'ON_ERROR_STOP=1', '-c',
      'select count(*),max(version::int),count(*) filter (where not success) from flyway_schema_history']);
    assert.equal(flyway, '59|59|0');
    console.log(`flyway=${flyway}`);
    for (const path of ['/api/v1/status', '/api/v1/shops', '/api/v1/amenities', '/api/v1/auth/csrf']) {
      const response = await get(path);
      assert.equal(response?.status, 200, path);
      assert.match(response.headers.get('content-type') || '', /json/, path);
      console.log(`${path}=200 JSON`);
    }
    for (const path of ['/api/v1/admin/monitoring', '/api/v1/owner/shops', '/api/v1/visits', '/api/v1/notifications']) {
      const response = await get(path);
      assert.ok([401, 403].includes(response?.status), `${path}: ${response?.status}`);
      console.log(`${path}=${response.status} denied`);
    }
    const logout = await fetch(base + '/api/v1/auth/logout', { method: 'POST', signal: AbortSignal.timeout(2500) });
    assert.ok([401, 403].includes(logout.status), `anonymous logout: ${logout.status}`);
    console.log(`anonymous_logout=${logout.status}`);
    console.log(`resources=${docker(['stats', '--no-stream', '--format', '{{.MemUsage}} {{.CPUPerc}}', app])}`);
    const shutdownStarted = Date.now();
    docker(['stop', '-t', '45', app]);
    const shutdown = docker(['inspect', '--format', '{{.State.ExitCode}} {{.State.OOMKilled}}', app]);
    const logs = docker(['logs', '--tail', '300', app]);
    assert.match(logs, /supervisor shutdown complete/);
    assert.doesNotMatch(logs, /shutdown grace expired/);
    assert.match(shutdown, /^(0|143) false$/);
    console.log(`shutdown_seconds=${((Date.now() - shutdownStarted) / 1000).toFixed(2)} state=${shutdown} supervisor=complete`);
    console.log(`image_id=${identity}`);
  } finally {
    for (const id of containers.reverse()) docker(['rm', '-f', '-v', id], true);
    docker(['network', 'rm', network], true);
    for (const name of ['POSTGRES_PASSWORD', 'DB_PASSWORD', 'REDIS_PASSWORD', 'JWT_PRIVATE_KEY_PEM', 'JWT_PUBLIC_KEY_PEM', 'OTP_HMAC_SECRET', 'MFA_ENCRYPTION_KEY', 'STAFF_INVITATION_ENCRYPTION_KEY_BASE64']) delete process.env[name];
  }
}
main().catch(error => { console.error(error.message); process.exitCode = 1; });
