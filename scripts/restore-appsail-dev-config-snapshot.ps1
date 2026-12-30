# Restore only the saved Development environment map after a rejected configuration attempt.
$ErrorActionPreference='Stop'
$path=Join-Path $env:LOCALAPPDATA 'GullyGroom\backups\appsail-development-v50-configuration-2026-12-30.dpapi.txt'
$raw=[System.Net.NetworkCredential]::new('',(ConvertTo-SecureString -String ([System.IO.File]::ReadAllText($path)))).Password
$saved=$raw|ConvertFrom-Json
if($saved.projectId -ne '75931000000070001' -or $saved.environment -ne 'Development' -or $saved.service.id -ne '75931000000070031'){throw 'Snapshot guard failed'}
$variables=@{}
foreach($property in $saved.service.configuration.environment.variables.PSObject.Properties){$variables[$property.Name]=[string]$property.Value}
$payload=@{serviceId='75931000000070031';variables=$variables}|ConvertTo-Json -Depth 8 -Compress
$nodeScript=@'
const fs=require('fs'); const b='C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const s=require(b+'util_modules/config-store.js').default,d=require(b+'util_modules/dc.js').getActiveDC();
require(b+'authentication/credential.js').default.initToken(s.get(d+'.credential'),false);
const a=new (require(b+'endpoints/lib/appsail.js').default)('75931000000070001',{env:'Development'});
(async()=>{const p=JSON.parse(fs.readFileSync(0,'utf8'));let y=(await a.getAllAppsails()).find(z=>z.id===p.serviceId);if(!y||y.status||y.deployment.deployment_id!=='75931000000144016')throw Error('Service state changed');await a.updateConfig(p.serviceId,p.variables);y=(await a.getAllAppsails()).find(z=>z.id===p.serviceId);const v=y.configuration.environment.variables;const bad=Object.keys(p.variables).filter(k=>v[k]!==p.variables[k]);if(y.status||bad.length)throw Error('Snapshot readback failed: '+bad.join(','));console.log(JSON.stringify({restored:true,disabled:!y.status,db:new URL(v.DB_URL.replace(/^jdbc:/,'')).pathname,environmentKeys:Object.keys(v).length}))})().catch(e=>{console.error('Snapshot restore failed:',e.message);process.exitCode=1});
'@
$payload | & node -e $nodeScript
if($LASTEXITCODE -ne 0){throw 'Keep service disabled; configuration restore failed'}
