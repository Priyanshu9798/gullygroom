// Optional second instance of the actual application on the browser test's disposable data.
// No published ports, registry pulls, mounted files, provider credentials or hosted endpoints.
const { spawnSync } = require("node:child_process");
const { randomUUID, randomBytes, generateKeyPairSync } = require("node:crypto");
const assert = require("node:assert/strict");
const env = process.env;
assert.match(env.GG_ACCEPT_IMAGE, /^sha256:[0-9a-f]{64}$/);
assert.match(env.FIXTURE_PG, /^[0-9a-f]{64}$/);
const network = "gg-accept-" + randomUUID();
function docker(args, input, cleanup = false) {
  const result = spawnSync("docker", args, {
    input,
    encoding: "utf8",
    timeout: input ? 140000 : 50000,
  });
  if (!cleanup && result.status !== 0)
    throw Error("Docker " + args[0] + " failed " + result.stderr.slice(-440));
  if (input) console.log(result.stdout.trim());
  if(args[0]==="logs")return result.stdout+result.stderr;
  return result.stdout?.trim();
}
const pair = generateKeyPairSync("rsa", { modulusLength: 2048 });
Object.assign(env, {
  JWT_PRIVATE_KEY_PEM: pair.privateKey.export({ type: "pkcs8", format: "pem" }),
  JWT_PUBLIC_KEY_PEM: pair.publicKey.export({ type: "spki", format: "pem" }),
  REDIS_PASSWORD: randomUUID(),
  OTP_HMAC_SECRET: randomUUID() + randomUUID(),
  MFA_ENCRYPTION_KEY: randomBytes(32).toString("hex"),
  STAFF_INVITATION_ENCRYPTION_KEY_BASE64: randomBytes(32).toString("base64"),
});
const run = ["run", "--pull=never", "--network", network];
const ids = [];
docker(["network", "create", "--internal", network]);
try {
  docker([
    "network",
    "connect",
    "--alias",
    "fixture-pg",
    network,
    env.FIXTURE_PG,
  ]);
  if (env.GG_REHEARSE_RESTORE === "true") {
    // Keep the backup and new database inside this test's PostgreSQL container.
    const source = new URL(env.DB_URL.slice(5));
    assert.equal(source.hostname, "fixture-pg");
    const original = source.pathname.slice(1);
    assert.match(original, /^[a-zA-Z0-9_]+$/);
    const restored = "recovery_" + randomUUID().replaceAll("-", "");
    const pg = (...args) => docker(["exec", env.FIXTURE_PG, ...args]);
    const snapshot = (database) => pg("psql", "-XAt", "-v", "ON_ERROR_STOP=1",
      "-U", env.DB_USERNAME, "-d", database, "-c", `
      select count(*),max(version::int),bool_and(success),md5(string_agg(checksum::text,',' order by installed_rank))
      from flyway_schema_history;
      select count(*),md5(string_agg(to_jsonb(v)::text,',' order by id)) from gg_visits v;
      select (select count(*) from shops),(select count(*) from users),(select count(*) from shop_staff);`);
    // This server belongs to the disposable browser fixture. No changes to application data.
    if (env.GG_MEDIA_PLANS === "true") {
      const plans = pg("psql", "-XAt", "-v", "ON_ERROR_STOP=1", "-U", env.DB_USERNAME, "-d", original, "-c", `
        begin;
        create temporary table sample_media (like media_assets including all) on commit drop;
        insert into sample_media(id,provider,object_key,actor,shop,kind,target,state,format,width,height,bytes,asset_version,expires,retry_at)
        select gen_random_uuid(),'fixture','fixture_'||n,1,n,case when n<=10000 then 'COVER' else 'GALLERY' end,n,
          case when n%100=0 then 'DELETING' else 'READY' end,'jpg',720,1280,50000,1,now(),now()
        from generate_series(1,20000) n;
        analyze sample_media;
        explain (analyze,buffers) select * from sample_media where state='READY' and kind='COVER'
          and shop in (1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18,19,20);
        explain (analyze,buffers) select id from sample_media where state='DELETING' and provider='fixture'
          and retry_at<=now() order by retry_at limit 1 for update skip locked;
        rollback;`);
      console.log("Local media plans", plans.split("\n").filter(line=>/Scan|Execution Time/.test(line)));
    }
    const before = snapshot(original);
    assert.match(before, /^28[|]28[|]t[|]/);
    const point = new Date().toISOString();
    const started = Date.now();
    const file = "/tmp/" + restored + ".dump";
    pg("pg_dump", "-U", env.DB_USERNAME, "-Fc", "-f", file, original);
    pg("createdb", "-U", env.DB_USERNAME, "-T", "template0", restored);
    pg("pg_restore", "--exit-on-error", "--single-transaction", "-U", env.DB_USERNAME, "-d", restored, file);
    assert.equal(snapshot(restored), before);
    source.pathname = "/" + restored;
    env.DB_URL = "jdbc:" + source.href;
    console.log("Recovery verified", point, "elapsed ms", Date.now() - started, "V28 and fixture match");
  }
  ids.push(
    docker([
      ...run,
      "-d",
      "--network-alias",
      "cache",
      "-e",
      "REDIS_PASSWORD",
      "redis:7.4.12-alpine",
      "sh",
      "-c",
      'exec redis-server --requirepass "$REDIS_PASSWORD"',
    ]),
  );
  ids.push(
    docker([
      ...run,
      "-d",
      "--network-alias",
      "app",
      "--cpus=2",
      "--memory=1024m",
      ...[
        "DB_USERNAME",
        "DB_PASSWORD",
        "DB_URL",
        "JWT_PRIVATE_KEY_PEM",
        "JWT_PUBLIC_KEY_PEM",
        "REDIS_PASSWORD",
        "OTP_HMAC_SECRET",
        "MFA_ENCRYPTION_KEY",
        "STAFF_INVITATION_ENCRYPTION_KEY_BASE64",
        "SPRING_PROFILES_ACTIVE=prod",
        "MEDIA_INGESTION_ENABLED=false",
        "JWT_ISSUER=https://accept.invalid",
        "JWT_AUDIENCE=accept",
        "REDIS_HOST=cache",
        "REDIS_PORT=6379",
        "CORS_ALLOWED_ORIGINS=https://accept.invalid",
        "BOOKING_EMAIL_ENABLED=false",
        "EMAIL_PROVIDER=none",
        "ADMIN_BOOTSTRAP_ENABLED=false",
      ].flatMap((v) => ["-e", v]),
      env.GG_ACCEPT_IMAGE,
    ]),
  );
  const start=Date.now();
  docker(
    [
      ...run,
      "--rm",
      "-i",
      "-e",
      "FIXTURE_LOGIN",
      "node:22-bookworm-slim",
      "node",
      "--input-type=module",
    ],
    "import assert from 'node:assert/strict'; await (" +
      smoke.toString() +
      ")();",
  );
  const app=ids.at(-1);
  console.log("Smoke elapsed ms",Date.now()-start,"resource sample",docker(["stats","--no-stream","--format","{{.MemUsage}} {{.CPUPerc}}",app]));
  docker(["stop","-t","38",app]);
  const logs=docker(["logs","--tail","300",app]);
  if (env.GG_BUILD_REVISION) {
    assert.match(env.GG_BUILD_REVISION,/^[0-9a-f]{40}$/);
    const label=docker(["image","inspect","--format",'{{index .Config.Labels "org.opencontainers.image.revision"}}',env.GG_ACCEPT_IMAGE]);
    assert.equal(label,env.GG_BUILD_REVISION);
    assert.ok(logs.includes("build_revision="+label));
    console.log("Verified startup and image revision",label);
  }
  const state=docker(["inspect","--format","{{.State.ExitCode}} {{.State.OOMKilled}}",app]);
  console.log("Shutdown state",state,"supervisor complete",logs.includes("supervisor shutdown complete"),"forced",logs.includes("shutdown grace expired"));
  assert.ok(logs.includes("supervisor shutdown complete")&&!logs.includes("shutdown grace expired"));
  assert.match(state,/^(143|0) false$/);
} finally {
  for (const id of ids.reverse()) {
    docker(["stop", "-t", "38", id], undefined, true);
    docker(["rm", id], undefined, true);
  }
  docker(["network", "disconnect", network, env.FIXTURE_PG], undefined, true);
  docker(["network", "rm", network], undefined, true);
}

async function smoke() {
  const root = "http://app:9000";
  const url = root + "/api/v1";
  let ready = false;
  for (let i = 0; i < 100; i++) {
    try {
      const r = await fetch(root + "/actuator/health/readiness", {
        signal: AbortSignal.timeout(1800),
      });
      if (r.ok && (await r.json()).status === "UP") {
        ready = true;
        break;
      }
    } catch {
      /* waiting for nginx */
    }
    await new Promise((resolve) => setTimeout(resolve, 1000));
  }
  assert.ok(ready, "prod readiness");
  for (const probe of ["", "/liveness"]) {
    const health = await fetch(root + "/actuator/health" + probe);
    assert.equal(health.status, 200);
    assert.equal((await health.json()).status, "UP");
  }
  async function login(role) {
    const csrf = await fetch(url + "/auth/csrf");
    const cookie = csrf.headers.get("set-cookie").split(";")[0];
    const token = await csrf.json();
    const r = await fetch(url + "/auth/login", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        cookie,
        [token.headerName]: token.token,
      },
      body: JSON.stringify({
        identifier: role + "@example.invalid",
        password: process.env.FIXTURE_LOGIN,
      }),
    });
    assert.equal(r.status, 200, "prod login " + role + " " + r.status);
    const access = (await r.json()).accessToken;
    return async (path, data, expected = 200) => {
      const res = await fetch(url + path, {
        method: data ? "POST" : "GET",
        headers: {
          Authorization: "Bearer " + access,
          "Content-Type": "application/json",
        },
        body: JSON.stringify(data),
      });
      assert.equal(res.status, expected, path + " HTTP " + res.status);
      return res.json();
    };
  }
  const owner = await login("owner");
  const [shop] = await owner("/owner/shops");
  const details = "/visits/readiness/" + shop.id + "/details";
  assert.ok((await owner(details)).ready);
  const customer = await login("customer");
  await customer(details, undefined, 403);
  const options = await customer("/visits/options?slug=" + shop.slug);
  assert.equal(options.offers.length, 2);
  assert.equal(options.unavailable.length, 1);
  const visit = (await customer("/visits?owner=false&staff=false")).rows.find(
    (v) => v.state === "CONFIRMED",
  );
  assert.ok(visit);
  const date = new Date(visit.starts).toISOString().slice(0, 10);
  const offer = options.offers.find((o) => o.barber === "Second Barber");
  const slots = await customer("/visits/slots", {
    date,
    pick: {
      shop: shop.id,
      chair: 0,
      mode: "SPECIFIC",
      staff: offer.staff,
      services: [offer.service],
    },
  });
  assert.ok(
    slots.length &&
      slots.every((s) => Date.parse(s.pick.start) > Date.parse(visit.starts)),
  );
  assert.equal(slots[0].pick.start, date + "T04:15:00Z");
  const quote = await customer("/visits/quote", slots[0].pick);
  assert.equal(quote.pick.start, slots[0].pick.start);
  console.log(
    "Prod image verified login, owner readiness, customer denial, 2 offers, 1 unavailable, confirmed visit, next slot 09:45 IST and quote",
  );
}
