// Disposable image safety check. No hosted connection or provider credentials.
const {spawnSync}=require('node:child_process');
const {randomUUID,generateKeyPairSync,randomBytes}=require('node:crypto');
const assert=require('node:assert/strict');
const path=require('node:path');
const network=`gg-be8-flyway-${randomUUID().slice(0,8)}`;
const ids=[];
function cmd(args,{env,timeout=180000,allowFailure=false,cwd}={}){
  const p=spawnSync(args[0],args.slice(1),{encoding:'utf8',timeout,env:env||process.env,cwd,maxBuffer:4*1024*1024});
  if(!allowFailure&&p.status!==0)throw Error(`${args[0]} ${args[1]} failed: ${(p.stderr||'').slice(-300)}`);
  return {status:p.status,out:(p.stdout||'').trim(),err:(p.stderr||'').trim(),error:p.error?.code};
}
function docker(...args){const r=cmd(['docker',...args]);return args[0]==='logs'?(r.out+'\n'+r.err):r.out}
function container(alias,memory,vars,image,extra=[],command=[]){
  Object.assign(process.env,vars);
  const id=docker('run','-d','--pull=never','--network',network,'--network-alias',alias,'--memory',memory,...Object.keys(vars).flatMap(k=>['-e',k]),...extra,image,...command);
  ids.push(id);return id;
}
function sql(pg,db,query){return docker('exec',pg,'psql','-U','postgres','-d',db,'-XAt','-v','ON_ERROR_STOP=1','-c',query)}
const delay=ms=>new Promise(r=>setTimeout(r,ms));
async function waitReady(pg){for(let i=0;i<40;i++){if(cmd(['docker','exec',pg,'pg_isready','-U','postgres'],{allowFailure:true}).status===0)return;await delay(1000)}throw Error('PostgreSQL readiness failed')}
async function waitApp(app,seconds){for(let i=0;i<seconds;i++){
  const state=docker('inspect','--format','{{.State.Running}} {{.State.OOMKilled}}',app);
  if(state!=='true false')return false;
  const result=cmd(['docker','exec',app,'sh','-c','wget --no-proxy -q -T 1 -O - http://127.0.0.1:8080/actuator/health/readiness'],{allowFailure:true,timeout:5000});
  if(result.status===0&&result.out.includes('"UP"'))return true;
  await delay(1000);
}return false}
async function main(){
  const image='sha256:39e007979bdff5d48d8ff74887aa27980690292f0335945e79aa4eeb4a135c6b';
  assert.equal(docker('image','inspect','--format','{{.Id}}','gullygroom-backend:be8-v59'),image);
  const pass=randomUUID()+randomUUID(),rp=randomUUID(),pair=generateKeyPairSync('rsa',{modulusLength:2048});
  const env={DB_USERNAME:'postgres',DB_PASSWORD:pass,REDIS_HOST:'redis',REDIS_PORT:'6379',REDIS_PASSWORD:rp,
    JWT_PRIVATE_KEY_PEM:pair.privateKey.export({type:'pkcs8',format:'pem'}),JWT_PUBLIC_KEY_PEM:pair.publicKey.export({type:'spki',format:'pem'}),
    JWT_ISSUER:'https://isolated.invalid',JWT_AUDIENCE:'isolated',OTP_HMAC_SECRET:randomUUID()+randomUUID(),
    MFA_ENCRYPTION_KEY:randomBytes(32).toString('hex'),STAFF_INVITATION_ENCRYPTION_KEY_BASE64:randomBytes(32).toString('base64'),
    CORS_ALLOWED_ORIGINS:'https://isolated.invalid',AUTH_COOKIE_SECURE:'true',SPRING_PROFILES_ACTIVE:'prod',
    EMAIL_PROVIDER:'none',SMS_PROVIDER:'none',SMS_ENABLED:'false',BOOKING_EMAIL_ENABLED:'false',PROMOTIONAL_EMAIL_ENABLED:'false',
    MEDIA_INGESTION_ENABLED:'false',MEDIA_CLEANUP_ENABLED:'false',DOCUMENT_STORAGE_ENABLED:'false',STRATUS_ENABLED:'false',
    BOOKING_TEST_REFUNDS:'false',RAZORPAY_ROUTE_EXECUTION_ENABLED:'false',RAZORPAY_DISPUTE_ACTIONS_ENABLED:'false',
    RAZORPAY_KEY_ID:'',RAZORPAY_KEY_SECRET:'',RAZORPAY_WEBHOOK_SECRET:'',GG_ADMIN_PROVISION_ENABLED:'false',ADMIN_BOOTSTRAP_ENABLED:'false'};
  docker('network','create',network);
  try{
    const pg=container('pg','384m',{POSTGRES_PASSWORD:pass},'postgres:18-alpine',['-p','127.0.0.1::5432'],['-c','shared_buffers=32MB','-c','max_connections=20']);
    container('redis','96m',{REDIS_PASSWORD:rp},'redis:7.4.12-alpine',[],['sh','-c','exec redis-server --requirepass "$REDIS_PASSWORD" --save "" --appendonly no']);
    await waitReady(pg);docker('exec',pg,'createdb','-U','postgres','v59');docker('exec',pg,'createdb','-U','postgres','v50');
    const app59=container('app59','1024m',{...env,DB_URL:'jdbc:postgresql://pg:5432/v59'},image);
    assert.ok(await waitApp(app59,150),'V59 initial migration/startup failed');
    assert.equal(sql(pg,'v59','select count(*)||\'|\'||max(version::int)||\'|\'||count(*) filter(where not success) from flyway_schema_history'),'59|59|0');
    docker('stop','-t','45',app59);
    const historyBefore=sql(pg,'v59',"select md5(string_agg(installed_rank||':'||version||':'||coalesce(checksum::text,'')||':'||success::text,',' order by installed_rank)) from flyway_schema_history");
    const appDisabled=container('app-disabled','1024m',{...env,DB_URL:'jdbc:postgresql://pg:5432/v59',SPRING_FLYWAY_ENABLED:'false'},image);
    assert.ok(await waitApp(appDisabled,120),'V59 startup with Flyway disabled failed');
    const historyAfter=sql(pg,'v59',"select md5(string_agg(installed_rank||':'||version||':'||coalesce(checksum::text,'')||':'||success::text,',' order by installed_rank)) from flyway_schema_history");
    assert.equal(historyAfter,historyBefore,'V59 Flyway history changed');
    docker('stop','-t','45',appDisabled);
    // Build a V50 fixture separately, while no app is running.
    const published=docker('port',pg,'5432/tcp');
    assert.match(published,/^127\.0\.0\.1:\d+$/);
    const port=published.split(':')[1];
    const mvnEnv={...process.env,FLYWAY_URL:`jdbc:postgresql://127.0.0.1:${port}/v50`,FLYWAY_USER:'postgres',FLYWAY_PASSWORD:pass,MAVEN_OPTS:'-Xmx384m'};
    const mvn=cmd(['cmd.exe','/d','/s','/c','mvn -ntp flyway:migrate -Dflyway.target=50 -Dflyway.locations=filesystem:src/main/resources/db/migration'],
      {env:mvnEnv,cwd:path.join(__dirname,'..','gullygroom_backend'),timeout:600000,allowFailure:true});
    if(mvn.status!==0)throw Error('Disposable V50 fixture migration failed: '+(mvn.error||mvn.err||mvn.out).slice(-400));
    assert.equal(sql(pg,'v50',"select count(*)||'|'||max(version::int)||'|'||count(*) filter(where not success) from flyway_schema_history"),'50|50|0');
    const wrong=container('app-wrong','1024m',{...env,DB_URL:'jdbc:postgresql://pg:5432/v50',SPRING_FLYWAY_ENABLED:'false'},image);
    assert.equal(await waitApp(wrong,90),false,'V59 image became ready on V50 with Flyway disabled');
    assert.equal(sql(pg,'v50',"select count(*)||'|'||max(version::int)||'|'||count(*) filter(where not success) from flyway_schema_history"),'50|50|0');
    const wrongLogs=docker('logs','--tail','150',wrong);
    assert.match(wrongLogs,/Schema-validation|missing table|Schema-validation: missing column|missing column/i,'Expected JPA validation failure absent');
    console.log('V50_WRONG_TARGET=NOT_READY FLYWAY_V50_UNCHANGED=PASS JPA_VALIDATION_FAILED=PASS');
    console.log('V59_DISABLED_STARTUP=PASS FLYWAY_HISTORY_UNCHANGED=PASS');
  }finally{for(const id of ids.reverse())cmd(['docker','rm','-f','-v',id],{allowFailure:true});cmd(['docker','network','rm',network],{allowFailure:true});for(const k of Object.keys(env).concat(['POSTGRES_PASSWORD']))delete process.env[k]}
}
main().catch(e=>{console.error(e.message);process.exitCode=1});
