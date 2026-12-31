// Existing Development AppSail only. Receives protected provider values on stdin.
const fs = require('fs');
const base = 'C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const store = require(base + 'util_modules/config-store.js').default;
const dc = require(base + 'util_modules/dc.js').getActiveDC();
require(base + 'authentication/credential.js').default.initToken(store.get(dc + '.credential'), false);
const AppSail = require(base + 'endpoints/lib/appsail.js').default;
const api = new AppSail('75931000000070001', {env:'Development'});
const keys = ['MEDIA_CLOUD','MEDIA_API_KEY','MEDIA_API_SECRET','MEDIA_SIGNED_PRESET'];
const id = '75931000000070031';
const host = 'ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech';
const get = async () => (await api.getAllAppsails()).find(x => x.id === id && x.name === 'gullygroom-backend');
(async () => {
  const provider = JSON.parse(fs.readFileSync(0, 'utf8'));
  if (keys.some(k => typeof provider[k] !== 'string' || !provider[k])) throw Error('Provider vault values missing');
  if (!/^[a-zA-Z0-9_-]{1,64}$/.test(provider.MEDIA_CLOUD) || !/^[0-9]+$/.test(provider.MEDIA_API_KEY) ||
      !/^[a-zA-Z0-9_-]{1,100}$/.test(provider.MEDIA_SIGNED_PRESET)) throw Error('Provider identifier invalid');
  const before = await get();
  if (!before || before.status !== true || before.configuration.port !== 9000 ||
      before.deployment?.deployment_status !== 'success' ||
      before.deployment?.deployment_id !== '75931000000147005') throw Error('New Development deployment is not complete');
  const original = before.configuration.environment.variables;
  const db = new URL(original.DB_URL.replace(/^jdbc:/,''));
  if (db.hostname !== host || db.pathname !== '/neondb_v59' || original.SPRING_PROFILES_ACTIVE !== 'prod' ||
      original.SPRING_FLYWAY_ENABLED !== 'false' || original.EMAIL_PROVIDER !== 'none' ||
      original.MEDIA_DELIVERY_ENABLED !== 'false' || original.SPRING_DATA_REDIS_SSL_ENABLED !== 'true' ||
      Object.keys(original).length !== 24 || original.DOCUMENT_STORAGE_ENABLED === 'true' ||
      original.STRATUS_ENABLED === 'true' || original.DOCUMENT_SCANNER_URL || original.DOCUMENT_SCANNER_TOKEN)
    throw Error('Development security/storage guard failed');
  if (keys.some(k => k in original) || 'MEDIA_INGESTION_ENABLED' in original || 'MEDIA_CLEANUP_ENABLED' in original)
    throw Error('Unexpected existing media configuration');
  const next = {...original, ...provider, MEDIA_INGESTION_ENABLED:'true', MEDIA_CLEANUP_ENABLED:'true', MEDIA_DELIVERY_ENABLED:'true'};
  if (Object.keys(next).length !== 30) throw Error('Variable limit guard failed');
  await api.updateConfig(id, next);
  const after = await get();
  if (!after || after.id !== id || after.deployment?.deployment_id !== before.deployment.deployment_id) throw Error('Deployment changed during configuration update');
  const actual = after.configuration.environment.variables;
  if (Object.keys(actual).length !== 30 || Object.entries(next).some(([k,v]) => actual[k] !== v)) throw Error('Configuration readback mismatch');
  console.log(JSON.stringify({result:'PASS',serviceId:id,deploymentId:after.deployment.deployment_id,variableCount:30,mediaIngestion:true,mediaDelivery:true,mediaCleanup:true,documentStorage:false}));
})().catch(e => {console.error('Development media configuration failed: ' + e.message);process.exitCode=1});
