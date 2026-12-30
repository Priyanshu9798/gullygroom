# Approved V1-V59 only, targeting the independently confirmed Development database.
param([Parameter(Mandatory=$true)][string]$ConfirmedProjectId,[Parameter(Mandatory=$true)][string]$ConfirmedBranchId,[switch]$PreflightOnly)
$ErrorActionPreference='Stop'
if($ConfirmedProjectId -ne 'lively-surf-17058201' -or $ConfirmedBranchId -ne 'br-fancy-fire-aw8htf3l'){throw 'Development target mismatch.'}
$endpoint='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech';$database='neondb_v59'
$files=@(Get-ChildItem (Join-Path $PSScriptRoot '..\gullygroom_backend\src\main\resources\db\migration') -Filter 'V*__*.sql' -File)
if($files.Count -ne 59){throw "Expected 59 migration files; found $($files.Count)."}
$versions=@($files | ForEach-Object {if($_.Name -notmatch '^V(\d+)__.+\.sql$'){throw 'Invalid migration filename.'};[int]$Matches[1]} | Sort-Object)
for($i=1;$i -le 59;$i++){if($versions[$i-1] -ne $i){throw "Migration sequence differs at V$i."}}
$migrationHash=([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes((($files | Sort-Object {[int]([regex]::Match($_.Name,'^V(\d+)').Groups[1].Value)} | ForEach-Object { $_.Name+':'+(Get-FileHash $_.FullName -Algorithm SHA256).Hash }) -join "`n"))) | ForEach-Object ToString x2) -join ''
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if(-not ($vault['NEON_DEV_USERNAME'] -is [Security.SecureString]) -or -not ($vault['NEON_DEV_PASSWORD'] -is [Security.SecureString])){throw 'Protected Development credential unavailable.'}
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME']);$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
function Invoke-DevSql([string]$sql,[string]$user,[string]$password){
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h',$endpoint,'-d',$database,'-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false;$p.RedirectStandardOutput=$true;$p.RedirectStandardError=$true
  $p.Environment['PGUSER']=$user;$p.Environment['PGPASSWORD']=$password
  $proc=[Diagnostics.Process]::Start($p);$out=$proc.StandardOutput.ReadToEndAsync();$err=$proc.StandardError.ReadToEndAsync();$proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Target SQL check failed; stop before migration.'}
  return $out.GetAwaiter().GetResult().Trim()
}
try{
  $user=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up);$password=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  if($user -ne 'neondb_owner'){throw 'Development owner credential mismatch.'}
  $preSql="select current_database()||'|'||current_user||'|'||current_setting('server_version')||'|'||(select pg_get_userbyid(datdba) from pg_database where datname=current_database())||'|'||(select count(*) from information_schema.tables where table_schema='public')||'|'||(select count(*) from information_schema.views where table_schema='public')"
  $pre=Invoke-DevSql $preSql $user $password
  if($pre -notmatch '^neondb_v59\|neondb_owner\|18\.[^|]+\|neondb_owner\|0\|0$'){throw "Target is not the expected empty Development database ($pre)."}
  $jdbc="jdbc:postgresql://${endpoint}:5432/${database}?sslmode=require"
  . (Join-Path $PSScriptRoot 'neon-migration-guards.ps1')
  Assert-NeonDevJdbcEndpoint -JdbcUrl $jdbc -ExpectedHost $endpoint -ExpectedDatabase $database
  $env:FLYWAY_URL=$jdbc;$env:FLYWAY_USER=$user;$env:FLYWAY_PASSWORD=$password
  $env:MAVEN_OPTS='-Xmx384m'
  Push-Location (Join-Path $PSScriptRoot '..\gullygroom_backend')
  try{
    $info=& mvn -ntp flyway:info '-Dflyway.locations=filesystem:src/main/resources/db/migration' 2>&1
    if($LASTEXITCODE -ne 0){throw 'Flyway pre-migration info failed.'}
    $pending=@($info | ForEach-Object {if($_ -match '^\s*(?:\[INFO\]\s*)?\|\s*Versioned\s*\|\s*(\d+)\s*\|.*\|\s*Pending\s*\|'){[int]$Matches[1]}} | Sort-Object)
    if($pending.Count -ne 59){throw "Flyway did not report 59 pending migrations (found $($pending.Count))."}
    for($i=1;$i -le 59;$i++){if($pending[$i-1] -ne $i){throw "Flyway pending order differs at V$i."}}
    & mvn -ntp flyway:validate '-Dflyway.locations=filesystem:src/main/resources/db/migration' '-Dflyway.ignoreMigrationPatterns=*:pending' 2>&1 | Out-Null
    if($LASTEXITCODE -ne 0){throw 'Pre-migration Flyway validation failed.'}
    if($PreflightOnly){[pscustomobject]@{Result='PREFLIGHT PASS';Database=$database;Endpoint=$endpoint;MigrationCount=59;Pending=59;MigrationManifestSha256=$migrationHash};return}
    $started=[DateTime]::UtcNow
    & mvn -ntp flyway:migrate '-Dflyway.locations=filesystem:src/main/resources/db/migration' '-Dflyway.target=59' 2>&1 | Out-Null
    if($LASTEXITCODE -ne 0){throw 'Flyway migration failed. Stop; do not repair or retry blindly.'}
    $seconds=[math]::Round(([DateTime]::UtcNow-$started).TotalSeconds,2)
    & mvn -ntp flyway:validate '-Dflyway.locations=filesystem:src/main/resources/db/migration' 2>&1 | Out-Null
    if($LASTEXITCODE -ne 0){throw 'Strict Flyway validation failed. Stop.'}
  }finally{Pop-Location}
  $post=Invoke-DevSql "select count(*)||'|'||max(version::int)||'|'||count(*) filter (where not success)||'|'||count(distinct version) from flyway_schema_history" $user $password
  if($post -ne '59|59|0|59'){throw "Post-migration Flyway state failed ($post)."}
  $schema=Invoke-DevSql "select (select count(*) from information_schema.tables where table_schema='public')||'|'||(select count(*) from pg_indexes where schemaname='public')||'|'||(select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public')||'|'||(select count(*) from pg_trigger t join pg_class c on c.oid=t.tgrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname='public' and not t.tgisinternal)" $user $password
  if($schema -notmatch '^\d+\|\d+\|\d+\|\d+$'){throw 'Post-migration schema inspection failed.'}
  [pscustomobject]@{Result='PASS';Database=$database;Endpoint=$endpoint;Flyway=$post;SchemaCounts=$schema;MigrationSeconds=$seconds;MigrationManifestSha256=$migrationHash}
}finally{
  Remove-Item Env:FLYWAY_URL,Env:FLYWAY_USER,Env:FLYWAY_PASSWORD,Env:MAVEN_OPTS -ErrorAction SilentlyContinue
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up);[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)
  Remove-Variable user,password -ErrorAction SilentlyContinue
}
