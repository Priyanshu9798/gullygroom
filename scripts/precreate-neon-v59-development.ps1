# Read-only SQL guard for the separately approved empty Development database creation.
param([Parameter(Mandatory=$true)][string]$ConfirmedProjectId,[Parameter(Mandatory=$true)][string]$ConfirmedBranchId)
$ErrorActionPreference='Stop'
if($ConfirmedProjectId -ne 'lively-surf-17058201' -or $ConfirmedBranchId -ne 'br-fancy-fire-aw8htf3l'){throw 'Development target confirmation mismatch.'}
$endpoint='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech'
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if(-not ($vault['NEON_DEV_USERNAME'] -is [Security.SecureString]) -or -not ($vault['NEON_DEV_PASSWORD'] -is [Security.SecureString])){throw 'Protected Development credential unavailable.'}
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME']);$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
try{
  $sql=@'
select current_database() as database_name,current_user as role_name,current_setting('server_version') as pg_version,inet_server_addr()::text as server_address, (select rolcreatedb from pg_roles where rolname=current_user) as can_create_database, (select pg_get_userbyid(datdba) from pg_database where datname=current_database()) as current_owner, (select count(*) from pg_database where datname='neondb_v59') as target_exists, (select count(*) from pg_database where datistemplate=false) as database_count, (select pg_size_pretty(sum(pg_database_size(oid))) from pg_database where datistemplate=false) as total_database_size;
'@
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-F','|','-v','ON_ERROR_STOP=1','-h',$endpoint,'-d','neondb','-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false;$p.RedirectStandardOutput=$true;$p.RedirectStandardError=$true
  $p.Environment['PGUSER']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up)
  $p.Environment['PGPASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $proc=[Diagnostics.Process]::Start($p)
  $out=$proc.StandardOutput.ReadToEndAsync();$err=$proc.StandardError.ReadToEndAsync();$proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Development SQL identity and capacity guard failed.'}
  $fields=$out.GetAwaiter().GetResult().Trim() -split '\|'
  if($fields.Count -ne 9 -or $fields[0] -ne 'neondb' -or $fields[2] -notmatch '^18\.' -or $fields[4] -ne 't' -or $fields[6] -ne '0'){throw 'Development database, owner capability, or target absence guard failed.'}
  [pscustomobject]@{Endpoint=$endpoint;Database=$fields[0];Role=$fields[1];PostgreSQL=$fields[2];ServerAddress=$fields[3];CanCreateDatabase=$fields[4];ExistingOwner=$fields[5];TargetExists=$fields[6];DatabaseCount=$fields[7];TotalDatabaseSize=$fields[8]}
}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up);[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)}
