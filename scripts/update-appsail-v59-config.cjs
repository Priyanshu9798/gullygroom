// Receives protected configuration through stdin. Prints no secret values.
const fs = require('fs');
const base = 'C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const store = require(base + 'util_modules/config-store.js').default;
const dc = require(base + 'util_modules/dc.js').getActiveDC();
require(base + 'authentication/credential.js').default.initToken(store.get(dc + '.credential'), false);
const AppSail = require(base + 'endpoints/lib/appsail.js').default;
const api = new AppSail('75931000000070001', {env:'Development'});

(async () => {
  const payload = JSON.parse(fs.readFileSync(0, 'utf8'));
  const expected = payload.variables;
  if (payload.serviceId !== '75931000000070031' || payload.previousDeploymentId !== '75931000000144016') throw Error('Unexpected service or deployment guard');
  if (new URL(expected.DB_URL.replace(/^jdbc:/,'')).pathname !== '/neondb_v59') throw Error('Wrong V59 database target');
  if (expected.SPRING_PROFILES_ACTIVE !== 'prod' || expected.SPRING_FLYWAY_ENABLED !== 'false') throw Error('Wrong Spring/Flyway settings');
  if (expected.REDIS_HOST !== 'wondrous-kiwi-174128.upstash.io' || expected.REDIS_PORT !== '6379' || !expected.REDIS_PASSWORD) throw Error('Wrong Redis target');
  if (expected.RAZORPAY_KEY_ID || expected.RAZORPAY_KEY_SECRET || expected.EMAIL_PROVIDER !== 'none' || expected.MEDIA_INGESTION_ENABLED !== 'false') throw Error('Provider dispatch guard failed');
  const before = (await api.getAllAppsails()).find(item => item.name === 'gullygroom-backend');
  if (!before || before.id !== payload.serviceId || before.status !== false || before.deployment?.deployment_id !== payload.previousDeploymentId) throw Error('Service state changed before configuration update');
  if (new URL(before.configuration.environment.variables.DB_URL.replace(/^jdbc:/,'')).pathname !== '/neondb') throw Error('Old DB target changed before update');
  await api.updateConfig(payload.serviceId, expected);
  const after = (await api.getAllAppsails()).find(item => item.id === payload.serviceId);
  if (!after || after.status !== false) throw Error('Service became enabled during configuration update');
  if (after.deployment?.deployment_id !== payload.previousDeploymentId) throw Error('Deployment changed unexpectedly during configuration update');
  if (after.configuration.port !== 9000 || after.configuration.memory !== 2048 || String(after.configuration.disk) !== '1024') throw Error('Runtime configuration changed unexpectedly');
  const actual = after.configuration.environment.variables;
  const differences = Object.keys(expected).filter(key => actual[key] !== expected[key]);
  if (differences.length) throw Error('Configuration readback mismatch in keys: ' + differences.join(','));
  console.log(JSON.stringify({result:'PASS',serviceId:after.id,status:after.status,deploymentId:after.deployment.deployment_id,dbName:new URL(actual.DB_URL.replace(/^jdbc:/,'')).pathname,redisHost:actual.REDIS_HOST,profile:actual.SPRING_PROFILES_ACTIVE,flyway:actual.SPRING_FLYWAY_ENABLED,port:after.configuration.port,environmentKeyCount:Object.keys(actual).length}));
})().catch(error => { console.error('V59 configuration update failed:', error.message); process.exitCode=1; });
