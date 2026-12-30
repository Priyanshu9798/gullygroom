# Approved isolated rehearsal only. Reads hosted Development metadata; writes only to local Docker PG18.
param([Parameter(Mandatory=$true)][string]$Archive,[Parameter(Mandatory=$true)][string]$ConfirmedBranchId)
$ErrorActionPreference='Stop'
if ($ConfirmedBranchId -ne 'br-fancy-fire-aw8htf3l') { throw 'Development branch confirmation mismatch.' }
$hostName='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech'
$backupDir=Join-Path $env:LOCALAPPDATA 'GullyGroom\backups'
$archivePath=(Resolve-Path -LiteralPath $Archive).Path
if (-not $archivePath.StartsWith(([IO.Path]::GetFullPath($backupDir).TrimEnd('\')+'\'),[StringComparison]::OrdinalIgnoreCase) -or $archivePath -notmatch 'neondb_v59-phase05-staging-pre-v60-\d{8}T\d{6}Z\.dump\.age$') { throw 'Archive path outside approved private backup directory.' }
$identity=Join-Path $env:LOCALAPPDATA 'GullyGroom\keys\neon-dev-backup-age-identity.txt'
if (-not (Test-Path $identity)) { throw 'Separate local age identity unavailable.' }
$age=Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Packages\FiloSottile.age_Microsoft.Winget.Source_8wekyb3d8bbwe\age\age.exe'
if (-not (Test-Path $age)) { throw 'age executable unavailable.' }
$freeKiB=(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory
if ($freeKiB -lt 524288) { throw 'Less than 512 MiB available RAM; restore stopped.' }
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if (-not ($vault['NEON_DEV_USERNAME'] -is [Security.SecureString]) -or -not ($vault['NEON_DEV_PASSWORD'] -is [Security.SecureString])) { throw 'Protected Neon credential unavailable.' }
$userPtr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$passPtr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
$container=$null; $ageProcess=$null; $restoreProcess=$null
$flywaySql="select count(*)||'|'||max(version::int)||'|'||count(*) filter (where not success)||'|'||md5(string_agg(version||':'||coalesce(checksum::text,'')||':'||success::text,',' order by installed_rank)) from flyway_schema_history"
$countsSql="select string_agg(label||':'||n,',' order by label) from (select 'users' label,count(*) n from users union all select 'shops',count(*) from shops union all select 'visits',count(*) from gg_visits union all select 'payment_attempts',count(*) from visit_attempts union all select 'refunds',count(*) from visit_refunds union all select 'settlement_items',count(*) from settlement_items union all select 'media_assets',count(*) from media_assets union all select 'private_documents',count(*) from shop_documents union all select 'staff_invitations',count(*) from staff_invitations union all select 'refresh_sessions',count(*) from refresh_sessions) x"
$schemaSql="select md5(string_agg(item,E'\n' order by item)) from (select 'column:'||table_name||'.'||column_name||':'||data_type||':'||is_nullable item from information_schema.columns where table_schema='public' union all select 'index:'||tablename||'.'||indexname from pg_indexes where schemaname='public' union all select 'constraint:'||n.nspname||'.'||c.conname||':'||c.contype::text from pg_constraint c join pg_namespace n on n.oid=c.connamespace where n.nspname='public') x"
function Invoke-SourceQuery([string]$sql,[string]$pgUser,[string]$pgPassword) {
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=require','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h',$hostName,'-d','neondb_v59','-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false; $p.RedirectStandardOutput=$true; $p.RedirectStandardError=$true
  $p.Environment['PGUSER']=$pgUser; $p.Environment['PGPASSWORD']=$pgPassword
  $proc=[Diagnostics.Process]::Start($p)
  $stdout=$proc.StandardOutput.ReadToEndAsync(); $stderr=$proc.StandardError.ReadToEndAsync()
  $proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Read-only source metadata query failed.'}
  return $stdout.GetAwaiter().GetResult().Trim()
}
try {
  $pgUser=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($userPtr)
  $pgPassword=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($passPtr)
  $sourceIdentity=Invoke-SourceQuery "select current_database()||'|'||current_setting('server_version')" $pgUser $pgPassword
  if($sourceIdentity -notmatch '^neondb_v59\|18\.') { throw 'Source database or major version mismatch.' }
  $sourceFlyway=Invoke-SourceQuery $flywaySql $pgUser $pgPassword
  if($sourceFlyway -notmatch '^59\|59\|0\|[0-9a-f]{32}$') { throw 'Source Flyway V59 history is not entirely successful.' }
  $sourceCounts=Invoke-SourceQuery $countsSql $pgUser $pgPassword
  $sourceSchema=Invoke-SourceQuery $schemaSql $pgUser $pgPassword
  $hash=(Get-FileHash -LiteralPath $archivePath -Algorithm SHA256).Hash
  $container=(& docker run -d --pull=never --network none --memory 512m --cpus 1 -e POSTGRES_HOST_AUTH_METHOD=trust postgres:18-alpine -c shared_buffers=32MB -c max_connections=20).Trim()
  if($LASTEXITCODE -ne 0 -or $container -notmatch '^[0-9a-f]{64}$'){throw 'Local isolated PostgreSQL container failed to start.'}
  $ready=$false
  for($i=0;$i -lt 30;$i++){& docker exec -u postgres $container pg_isready -q 2>$null; if($LASTEXITCODE -eq 0){$ready=$true;break}; Start-Sleep -Seconds 1}
  if(-not $ready){throw 'Isolated PostgreSQL readiness failed.'}
  $freeKiB=(Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory
  if($freeKiB -lt 262144){throw 'Less than 256 MiB available RAM after starting restore container.'}
  & docker exec -u postgres $container createdb --template template0 gg_restore
  if($LASTEXITCODE -ne 0){throw 'Local restore database creation failed.'}
  $ageInfo=[Diagnostics.ProcessStartInfo]::new($age)
  foreach($arg in @('-d','-i',$identity,$archivePath)){[void]$ageInfo.ArgumentList.Add($arg)}
  $ageInfo.UseShellExecute=$false; $ageInfo.RedirectStandardOutput=$true; $ageInfo.RedirectStandardError=$true
  $restoreInfo=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('exec','-i','-u','postgres',$container,'pg_restore','--no-owner','--no-acl','--exit-on-error','--single-transaction','--dbname','gg_restore')){[void]$restoreInfo.ArgumentList.Add($arg)}
  $restoreInfo.UseShellExecute=$false; $restoreInfo.RedirectStandardInput=$true; $restoreInfo.RedirectStandardError=$true
  $started=[DateTime]::UtcNow
  $ageProcess=[Diagnostics.Process]::Start($ageInfo)
  $restoreProcess=[Diagnostics.Process]::Start($restoreInfo)
  $ageError=$ageProcess.StandardError.ReadToEndAsync(); $restoreError=$restoreProcess.StandardError.ReadToEndAsync()
  $copy=$ageProcess.StandardOutput.BaseStream.CopyToAsync($restoreProcess.StandardInput.BaseStream)
  [void]$copy.GetAwaiter().GetResult(); $restoreProcess.StandardInput.Close()
  $ageProcess.WaitForExit(); $restoreProcess.WaitForExit()
  if($ageProcess.ExitCode -ne 0 -or $restoreProcess.ExitCode -ne 0){throw "Local decrypt/restore failed: age $($ageProcess.ExitCode), pg_restore $($restoreProcess.ExitCode)."}
  $duration=[math]::Round(([DateTime]::UtcNow-$started).TotalSeconds,2)
  $targetFlyway=(& docker exec -u postgres $container psql -XAt -v ON_ERROR_STOP=1 -d gg_restore -c $flywaySql).Trim()
  $targetCounts=(& docker exec -u postgres $container psql -XAt -v ON_ERROR_STOP=1 -d gg_restore -c $countsSql).Trim()
  $targetSchema=(& docker exec -u postgres $container psql -XAt -v ON_ERROR_STOP=1 -d gg_restore -c $schemaSql).Trim()
  if($sourceFlyway -ne $targetFlyway -or $sourceCounts -ne $targetCounts -or $sourceSchema -ne $targetSchema){
    throw "Restore comparison failed (Flyway=$($sourceFlyway -eq $targetFlyway); counts=$($sourceCounts -eq $targetCounts); schema=$($sourceSchema -eq $targetSchema); sourceSchema=$sourceSchema; targetSchema=$targetSchema)."
  }
  $memory=(& docker stats --no-stream --format '{{.MemUsage}}' $container).Trim()
  [pscustomobject]@{ Archive=$archivePath; Sha256=$hash; Source=$sourceIdentity; Flyway=$targetFlyway; AggregateCounts=$targetCounts; SchemaDigest=$targetSchema; RestoreSeconds=$duration; ContainerMemory=$memory; Result='PASS' }
} finally {
  if($ageProcess -and -not $ageProcess.HasExited){$ageProcess.Kill()}
  if($restoreProcess -and -not $restoreProcess.HasExited){$restoreProcess.Kill()}
  if($container){& docker rm -f $container 2>$null | Out-Null}
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($userPtr)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passPtr)
  Remove-Variable pgUser,pgPassword -ErrorAction SilentlyContinue
}
