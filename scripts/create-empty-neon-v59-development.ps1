# Run only after operator confirms Neon console endpoint/branch and project capacity.
param(
  [Parameter(Mandatory=$true)][string]$ConfirmedProjectId,
  [Parameter(Mandatory=$true)][string]$ConfirmedBranchId,
  [Parameter(Mandatory=$true)][string]$ConfirmedEndpoint,
  [Parameter(Mandatory=$true)][string]$ConfirmedOwner,
  [Parameter(Mandatory=$true)][string]$CapacityEvidence
)
$ErrorActionPreference='Stop'
$endpoint='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech'
if($ConfirmedProjectId -ne 'lively-surf-17058201' -or $ConfirmedBranchId -ne 'br-fancy-fire-aw8htf3l' -or $ConfirmedEndpoint -ne $endpoint -or $ConfirmedOwner -ne 'neondb_owner' -or [string]::IsNullOrWhiteSpace($CapacityEvidence)){throw 'Console target, owner or capacity evidence missing.'}
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if(-not ($vault['NEON_DEV_USERNAME'] -is [Security.SecureString]) -or -not ($vault['NEON_DEV_PASSWORD'] -is [Security.SecureString])){throw 'Protected Development credential unavailable.'}
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME']);$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
function Invoke-DevSql([string]$db,[string]$sql,[string]$user,[string]$password){
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h',$endpoint,'-d',$db,'-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false;$p.RedirectStandardOutput=$true;$p.RedirectStandardError=$true
  $p.Environment['PGUSER']=$user;$p.Environment['PGPASSWORD']=$password
  $proc=[Diagnostics.Process]::Start($p)
  $out=$proc.StandardOutput.ReadToEndAsync();$err=$proc.StandardError.ReadToEndAsync();$proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Development SQL execution failed; inspect the target before any retry.'}
  return $out.GetAwaiter().GetResult().Trim()
}
try{
  $user=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up);$password=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $before=Invoke-DevSql 'neondb' "select current_database()||'|'||current_user||'|'||(select rolcreatedb from pg_roles where rolname=current_user)||'|'||(select count(*) from pg_database where datname='neondb_v59')" $user $password
  if($before -ne 'neondb|neondb_owner|true|0'){throw "Creation guard failed: source, role or target state differs ($before)."}
  $created=Invoke-DevSql 'neondb' 'CREATE DATABASE neondb_v59 OWNER neondb_owner TEMPLATE template0' $user $password
  if($created -ne 'CREATE DATABASE'){throw 'Creation response unexpected; inspect the target before retry.'}
  $check=Invoke-DevSql 'neondb_v59' "select current_database()||'|'||current_user||'|'||current_setting('server_version')||'|'||(select pg_get_userbyid(datdba) from pg_database where datname=current_database())||'|'||(select count(*) from information_schema.tables where table_schema='public')||'|'||(select count(*) from information_schema.views where table_schema='public')||'|'||(select count(*) from pg_namespace where nspname='public')" $user $password
  if($check -notmatch '^neondb_v59\|neondb_owner\|18\.[^|]+\|neondb_owner\|0\|0\|1$'){throw 'New database was created but its empty/accessibility verification failed; inspect before further action.'}
  [pscustomobject]@{Result='PASS';Project=$ConfirmedProjectId;Branch=$ConfirmedBranchId;Endpoint=$endpoint;Database='neondb_v59';Owner='neondb_owner';PostgreSQL=($check -split '\|')[2];PublicTables=0;PublicViews=0;FlywayHistory='absent';CapacityEvidence=$CapacityEvidence}
}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up);[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp);Remove-Variable user,password -ErrorAction SilentlyContinue}
