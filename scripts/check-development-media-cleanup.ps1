param([Parameter(Mandatory)][string]$AssetIds)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$idsArray=@($AssetIds.Split(','))
if($idsArray.Count -lt 1 -or $idsArray.Count -gt 10 -or @($idsArray|Where-Object {$_ -notmatch '^[0-9a-f-]{36}$'}).Count){throw 'One to ten exact synthetic IDs required.'}
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
try {
  $ids=($idsArray|ForEach-Object {"'$_'"}) -join ','
  $sql="select current_database(),id,state,attempts,provider,object_key,coalesce(greatest(0,extract(epoch from retry_at-now())::int),0) from media_assets where id in ($ids) order by id"
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-F','|','-v','ON_ERROR_STOP=1','-h','ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech','-d','neondb_v59','-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false;$p.RedirectStandardOutput=$true;$p.RedirectStandardError=$true
  $p.Environment['PGUSER']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up)
  $p.Environment['PGPASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $proc=[Diagnostics.Process]::Start($p);$out=$proc.StandardOutput.ReadToEndAsync();$err=$proc.StandardError.ReadToEndAsync();$proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Read-only media state query failed.'}
  $rows=@($out.GetAwaiter().GetResult().Trim().Split("`n",[StringSplitOptions]::RemoveEmptyEntries))
  $result=@(foreach($row in $rows){
    $parts=$row.Trim().Split('|')
    if($parts.Count -ne 7 -or $parts[0] -ne 'neondb_v59' -or $parts[1] -notin $idsArray -or $parts[5] -ne ('gg_'+$parts[1])){throw 'Media identity guard failed.'}
    [pscustomobject]@{assetId=$parts[1];state=$parts[2];attempts=[int]$parts[3];retryInSeconds=[int]$parts[6];provider=($parts[4] -replace '^cloudinary:.*$','cloudinary:Development')}
  })
  $result | ConvertTo-Json -Compress
} finally {
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)
}
