// Development-only bounded cleanup. Catalyst API values remain in memory; never log them.
const base = 'C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const store = require(base + 'util_modules/config-store.js').default;
const dc = require(base + 'util_modules/dc.js').getActiveDC();
require(base + 'authentication/credential.js').default.initToken(store.get(dc + '.credential'), false);
const AppSail = require(base + 'endpoints/lib/appsail.js').default;
const api = new AppSail('75931000000070001', {env:'Development'});
const groups = {
  infrastructure: {before:37, names:['REDIS_PORT','SERVER_ADDRESS','SERVER_PORT']},
  disabledFeatures: {before:34, names:['ADMIN_BOOTSTRAP_ENABLED','BOOKING_EMAIL_ENABLED','BOOKING_TEST_REFUNDS','DOCUMENT_STORAGE_ENABLED','MEDIA_CLEANUP_ENABLED','MEDIA_INGESTION_ENABLED','SMS_ENABLED']},
  databasePolicy: {before:27, names:['BOOKING_APPROVAL_MINUTES','BOOKING_PAYMENT_MINUTES','BOOKING_FEE_PAISE']},
};
const expected = {
  REDIS_PORT:'6379',SERVER_ADDRESS:'0.0.0.0',SERVER_PORT:'9000',
  ADMIN_BOOTSTRAP_ENABLED:'false',BOOKING_EMAIL_ENABLED:'false',BOOKING_TEST_REFUNDS:'false',
  DOCUMENT_STORAGE_ENABLED:'false',MEDIA_CLEANUP_ENABLED:'false',MEDIA_INGESTION_ENABLED:'false',SMS_ENABLED:'false',
  BOOKING_APPROVAL_MINUTES:'10',BOOKING_PAYMENT_MINUTES:'10',
};
async function getService(){
  const app=(await api.getAllAppsails()).find(x=>x.name==='gullygroom-backend');
  if(!app || app.id!=='75931000000070031' || !app.status) throw Error('Development service guard failed');
  const v=app.configuration?.environment?.variables;
  const db=new URL(v.DB_URL.replace(/^jdbc:/,''));
  if(db.hostname!=='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech' || db.pathname!=='/neondb_v59' || v.SPRING_PROFILES_ACTIVE!=='prod' || v.SPRING_FLYWAY_ENABLED!=='false') throw Error('Database/profile guard failed');
  if(v.EMAIL_PROVIDER!=='none' || v.MEDIA_DELIVERY_ENABLED!=='false' || v.SPRING_DATA_REDIS_SSL_ENABLED!=='true') throw Error('Provider/security guard failed');
  return app;
}
(async()=>{
  const name=process.argv[2], group=groups[name];
  if(!group) throw Error('Specify infrastructure, disabledFeatures, or databasePolicy');
  const before=await getService(), original=before.configuration.environment.variables;
  if(before.deployment?.deployment_id!=='75931000000150004' || Object.keys(original).length!==group.before) throw Error('Unexpected deployment or variable count');
  for(const key of group.names){
    if(!(key in original) || (key in expected && original[key]!==expected[key])) throw Error('Unexpected candidate variable: '+key);
  }
  const next={...original}; for(const key of group.names) delete next[key];
  await api.updateConfig(before.id,next);
  const after=await getService(), actual=after.configuration.environment.variables;
  if(after.deployment?.deployment_id!==before.deployment.deployment_id || Object.keys(actual).length!==group.before-group.names.length) throw Error('Post-update deployment/count mismatch; inspect console before proceeding');
  for(const [key,value] of Object.entries(next)) if(actual[key]!==value) throw Error('Retained variable changed: '+key);
  for(const key of group.names) if(key in actual) throw Error('Removed variable still present: '+key);
  console.log(JSON.stringify({result:'PASS',group:name,serviceId:after.id,deploymentId:after.deployment.deployment_id,removed:group.names,countBefore:group.before,countAfter:Object.keys(actual).length}));
})().catch(error=>{console.error(error.message);process.exitCode=1;});
