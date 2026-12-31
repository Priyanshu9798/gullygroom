// Read-only Development configuration guard. No values or credentials printed.
const base = 'C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const store = require(base + 'util_modules/config-store.js').default;
const dc = require(base + 'util_modules/dc.js').getActiveDC();
require(base + 'authentication/credential.js').default.initToken(store.get(dc + '.credential'), false);
const AppSail = require(base + 'endpoints/lib/appsail.js').default;
const removable = {
  ADMIN_BOOTSTRAP_ENABLED: 'false',
  BOOKING_APPROVAL_MINUTES: '10',
  BOOKING_EMAIL_ENABLED: 'false',
  BOOKING_FEE_PAISE: null,
  BOOKING_PAYMENT_MINUTES: '10',
  BOOKING_TEST_REFUNDS: 'false',
  DOCUMENT_STORAGE_ENABLED: 'false',
  MEDIA_CLEANUP_ENABLED: 'false',
  MEDIA_INGESTION_ENABLED: 'false',
  REDIS_PORT: '6379',
  SERVER_ADDRESS: '0.0.0.0',
  SERVER_PORT: '9000',
  SMS_ENABLED: 'false',
};
(async () => {
  const items = await new AppSail('75931000000070001', {env:'Development'}).getAllAppsails();
  const app = items.find(x => x.name === 'gullygroom-backend');
  if (!app || app.id !== '75931000000070031' || !app.status || app.deployment?.deployment_id !== '75931000000150004') throw Error('Service/deployment guard failed');
  const v = app.configuration.environment.variables;
  const db = new URL(v.DB_URL.replace(/^jdbc:/,''));
  if (db.hostname !== 'ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech' || db.pathname !== '/neondb_v59') throw Error('Database guard failed');
  if (v.SPRING_PROFILES_ACTIVE !== 'prod' || v.SPRING_FLYWAY_ENABLED !== 'false' || v.EMAIL_PROVIDER !== 'none' || v.MEDIA_DELIVERY_ENABLED !== 'false' || v.SPRING_DATA_REDIS_SSL_ENABLED !== 'true') throw Error('Security or provider guard failed');
  const mismatches = Object.entries(removable).filter(([name,value]) => !(name in v) || (value !== null && v[name] !== value)).map(([name])=>name);
  const result = {serviceId:app.id,deploymentId:app.deployment.deployment_id,variableCount:Object.keys(v).length,removableNames:Object.keys(removable),mismatches};
  process.stdout.write(JSON.stringify(result)+'\n');
  if (Object.keys(v).length !== 37 || mismatches.length) process.exitCode = 1;
})().catch(error => {console.error(error.message);process.exitCode=1;});
