# Approved Development-only update. Never prints secret values.
param([switch]$DryRun)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$snapshot = Join-Path $env:LOCALAPPDATA 'GullyGroom\backups\appsail-development-v50-configuration-2026-12-30.dpapi.txt'
$raw=[System.Net.NetworkCredential]::new('',(ConvertTo-SecureString -String ([System.IO.File]::ReadAllText($snapshot)))).Password
$saved=$raw | ConvertFrom-Json
if($saved.projectId -ne '75931000000070001' -or $saved.environment -ne 'Development' -or $saved.service.id -ne '75931000000070031' -or $saved.service.deployment.deployment_id -ne '75931000000144016'){throw 'Protected snapshot identity mismatch'}
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
$secretKeys=@('REDIS_V59_PASSWORD','V59_JWT_PRIVATE_KEY_PEM','V59_JWT_PUBLIC_KEY_PEM','V59_OTP_HMAC_SECRET','V59_MFA_ENCRYPTION_KEY','V59_STAFF_INVITATION_ENCRYPTION_KEY_BASE64')
foreach($key in $secretKeys){if($vault[$key] -isnot [Security.SecureString]){throw "Protected vault entry missing: $key"}}
$variables=@{}
foreach($property in $saved.service.configuration.environment.variables.PSObject.Properties){$variables[$property.Name]=[string]$property.Value}
$variables['DB_URL']='jdbc:postgresql://ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech:5432/neondb_v59?sslmode=require'
$variables['SPRING_PROFILES_ACTIVE']='prod'
$variables['SPRING_FLYWAY_ENABLED']='false'
$variables['SPRING_JPA_HIBERNATE_DDL_AUTO']='validate'
$variables['REDIS_HOST']='wondrous-kiwi-174128.upstash.io'
$variables['REDIS_PORT']='6379'
$variables['SPRING_DATA_REDIS_SSL_ENABLED']='true'
$variables['SPRING_DATA_REDIS_USERNAME']='default'
$variables['AUTH_COOKIE_SECURE']='true'
$variables['AUTH_COOKIE_SAME_SITE']='none'
$variables['AUTH_COOKIE_NAME']='gg_v59_refresh_token'
$variables['JWT_ISSUER']='gullygroom-development-v59'
$variables['JWT_AUDIENCE']='gullygroom-web-v59'
$variables['EMAIL_PROVIDER']='none'
$variables['EMAIL_API_KEY']=''
$variables['BOOKING_EMAIL_ENABLED']='false'
$variables['PROMOTIONAL_EMAIL_ENABLED']='false'
$variables['SMS_PROVIDER']='none'
$variables['SMS_ENABLED']='false'
$variables['RAZORPAY_KEY_ID']=''
$variables['RAZORPAY_KEY_SECRET']=''
$variables['RAZORPAY_WEBHOOK_SECRET']=''
$variables['BOOKING_TEST_REFUNDS']='false'
$variables['RAZORPAY_ROUTE_EXECUTION_ENABLED']='false'
$variables['RAZORPAY_DISPUTE_ACTIONS_ENABLED']='false'
$variables['PAYMENTS_FULL_ONLINE_ENABLED']='false'
$variables['MEDIA_INGESTION_ENABLED']='false'
$variables['MEDIA_DELIVERY_ENABLED']='false'
$variables['MEDIA_CLEANUP_ENABLED']='false'
$variables['DOCUMENT_STORAGE_ENABLED']='false'
$variables['STRATUS_ENABLED']='false'
$variables['MEDIA_API_SECRET']=''
$variables['MEDIA_API_KEY']=''
$variables['APP_DEMO_SALON']='false'
$variables['GG_ADMIN_PROVISION_ENABLED']='false'
$variables['ADMIN_BOOTSTRAP_ENABLED']='false'
# Remove unused legacy provider credentials and diagnostic/demo values. Their
# application defaults are empty/off; explicit dispatch controls remain false.
foreach($name in @('MEDIA_CLOUD','MEDIA_API_KEY','MEDIA_API_SECRET','MEDIA_SIGNED_PRESET','EMAIL_API_KEY','EMAIL_FROM_ADDRESS','EMAIL_SENDER_NAME','RAZORPAY_KEY_ID','RAZORPAY_KEY_SECRET','RAZORPAY_WEBHOOK_SECRET','ADMIN_BOOTSTRAP_FULL_NAME','GG_TRACE_SPRING','GG_STARTUP_DIAGNOSTICS','APP_DEMO_SALON','PROMOTIONAL_EMAIL_ENABLED','RAZORPAY_ROUTE_EXECUTION_ENABLED','RAZORPAY_DISPUTE_ACTIONS_ENABLED','PAYMENTS_FULL_ONLINE_ENABLED','STRATUS_ENABLED','GG_ADMIN_PROVISION_ENABLED','SWAGGER_ENABLED','RATE_LIMIT_ENABLED','SPRING_JPA_HIBERNATE_DDL_AUTO','SMS_PROVIDER')){[void]$variables.Remove($name)}
$mapping=@{
  REDIS_PASSWORD='REDIS_V59_PASSWORD'; JWT_PRIVATE_KEY_PEM='V59_JWT_PRIVATE_KEY_PEM'; JWT_PUBLIC_KEY_PEM='V59_JWT_PUBLIC_KEY_PEM'; OTP_HMAC_SECRET='V59_OTP_HMAC_SECRET'; MFA_ENCRYPTION_KEY='V59_MFA_ENCRYPTION_KEY'; STAFF_INVITATION_ENCRYPTION_KEY_BASE64='V59_STAFF_INVITATION_ENCRYPTION_KEY_BASE64'
}
foreach($name in $mapping.Keys){
  $ptr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault[$mapping[$name]])
  try{$variables[$name]=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)}
}
$payload=@{serviceId='75931000000070031';previousDeploymentId='75931000000144016';variables=$variables}|ConvertTo-Json -Depth 8 -Compress
if($DryRun){
  $oldVariables=@{}
  foreach($property in $saved.service.configuration.environment.variables.PSObject.Properties){$oldVariables[$property.Name]=[string]$property.Value}
  [pscustomobject]@{OldEnvironmentJsonChars=(($oldVariables|ConvertTo-Json -Depth 8 -Compress).Length); NewEnvironmentJsonChars=(($variables|ConvertTo-Json -Depth 8 -Compress).Length); OldJwtPrivateChars=([string]$oldVariables['JWT_PRIVATE_KEY_PEM']).Length; NewJwtPrivateChars=([string]$variables['JWT_PRIVATE_KEY_PEM']).Length; NewKeyCount=$variables.Count} | Format-List
  return
}
$node=Join-Path $PSScriptRoot 'update-appsail-v59-config.cjs'
$payload | & node $node
if($LASTEXITCODE -ne 0){throw 'Development AppSail V59 configuration update or readback failed; keep service disabled'}
