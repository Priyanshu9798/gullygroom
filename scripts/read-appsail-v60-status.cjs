// Read-only Catalyst Development status. Never print secret values.
const base = 'C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const store = require(base + 'util_modules/config-store.js').default;
const dc = require(base + 'util_modules/dc.js').getActiveDC();
require(base + 'authentication/credential.js').default.initToken(store.get(dc + '.credential'), false);
const AppSail = require(base + 'endpoints/lib/appsail.js').default;
new AppSail('75931000000070001', {env:'Development'}).getAllAppsails().then(items => {
  const app = items.find(item => item.name === 'gullygroom-backend');
  if (!app || app.id !== '75931000000070031') throw Error('Development service identity mismatch');
  const env = app.configuration?.environment?.variables || {};
  const url = new URL(String(env.DB_URL || '').replace(/^jdbc:/,''));
  const expected = 'ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech';
  if (url.hostname !== expected || url.pathname !== '/neondb_v59') throw Error('Unexpected database target');
  const summary = {
    serviceId:app.id, active:app.status, deploymentId:app.deployment?.deployment_id,
    deploymentStatus:app.deployment?.status, variableCount:Object.keys(env).length,
    databaseHost:url.hostname, database:url.pathname.slice(1), profile:env.SPRING_PROFILES_ACTIVE,
    flywayEnabled:env.SPRING_FLYWAY_ENABLED, emailProvider:env.EMAIL_PROVIDER,
    mediaIngestionEnabled:env.MEDIA_INGESTION_ENABLED,
    mediaDeliveryEnabled:env.MEDIA_DELIVERY_ENABLED,
    documentStorageEnabled:env.DOCUMENT_STORAGE_ENABLED,
    redisTlsEnabled:env.SPRING_DATA_REDIS_SSL_ENABLED,
    port:app.configuration?.app?.port || app.configuration?.port
  };
  process.stdout.write(JSON.stringify(summary)+'\n');
}).catch(error => { console.error(error.message); process.exitCode = 1; });
