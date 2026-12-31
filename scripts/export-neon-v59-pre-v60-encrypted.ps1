# Read-only Development V59 pre-V60 export. Never writes a plaintext dump or prints credentials.
param([Parameter(Mandatory=$true)][string]$ConfirmedBranchId)
$ErrorActionPreference = 'Stop'
if ($ConfirmedBranchId -ne 'br-fancy-fire-aw8htf3l') { throw 'Development branch confirmation mismatch.' }
$hostName = 'ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech'
$ageDir = Join-Path $env:LOCALAPPDATA 'Microsoft\WinGet\Packages\FiloSottile.age_Microsoft.Winget.Source_8wekyb3d8bbwe\age'
$age = Join-Path $ageDir 'age.exe'
$keygen = Join-Path $ageDir 'age-keygen.exe'
if (-not (Test-Path $age) -or -not (Test-Path $keygen)) { throw 'age executable unavailable.' }
$freeKiB = (Get-CimInstance Win32_OperatingSystem).FreePhysicalMemory
if ($freeKiB -lt 524288) { throw 'Less than 512 MiB available RAM; export stopped.' }
$vault = Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if (-not ($vault['NEON_DEV_USERNAME'] -is [Security.SecureString]) -or -not ($vault['NEON_DEV_PASSWORD'] -is [Security.SecureString])) { throw 'Protected Neon credential unavailable.' }
$backupDir = Join-Path $env:LOCALAPPDATA 'GullyGroom\backups'
$keyDir = Join-Path $env:LOCALAPPDATA 'GullyGroom\keys'
New-Item -ItemType Directory -Path $backupDir,$keyDir -Force | Out-Null
$identity = Join-Path $keyDir 'neon-dev-backup-age-identity.txt'
if (-not (Test-Path $identity)) { & $keygen -o $identity 2>$null | Out-Null; if ($LASTEXITCODE -ne 0) { throw 'Age identity creation failed.' } }
$account = [Security.Principal.WindowsIdentity]::GetCurrent().Name
function Protect-OwnerOnly([string]$path) {
  $acl=Get-Acl -LiteralPath $path
  if($acl.Owner -ne $account) { throw 'Protected file owner mismatch.' }
  if($acl.AreAccessRulesProtected -and @($acl.Access).Count -eq 1 -and $acl.Access[0].IdentityReference.Value -eq $account) { return }
  $acl.SetAccessRuleProtection($true,$false)
  foreach($rule in @($acl.Access)) { [void]$acl.RemoveAccessRuleAll($rule) }
  $acl.AddAccessRule([Security.AccessControl.FileSystemAccessRule]::new($account,'FullControl','Allow'))
  Set-Acl -LiteralPath $path -AclObject $acl
  $verified=Get-Acl -LiteralPath $path
  if(-not $verified.AreAccessRulesProtected -or $verified.Owner -ne $account -or @($verified.Access).Count -ne 1 -or $verified.Access[0].IdentityReference.Value -ne $account) { throw 'Owner-only ACL verification failed.' }
}
Protect-OwnerOnly $identity
$recipient = (& $keygen -y $identity).Trim()
if ($LASTEXITCODE -ne 0 -or $recipient -notmatch '^age1[0-9a-z]+$') { throw 'Age recipient unavailable.' }
$stamp = [DateTime]::UtcNow.ToString('yyyyMMddTHHmmssZ')
$archive = Join-Path $backupDir "neondb_v59-phase05-staging-pre-v60-$stamp.dump.age"
$partial = "$archive.partial"
$userPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$passPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
$dockerProcess = $null; $ageProcess = $null
try {
  $user = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($userPtr)
  $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passPtr)
  $preflight=[Diagnostics.ProcessStartInfo]::new('docker')
  $sql="select current_database()||'|'||current_user||'|'||count(*)||'|'||max(version::int)||'|'||count(*) filter (where not success) from flyway_schema_history"
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=require','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h',$hostName,'-d','neondb_v59','-c',$sql)) { [void]$preflight.ArgumentList.Add($arg) }
  $preflight.UseShellExecute=$false; $preflight.RedirectStandardOutput=$true; $preflight.RedirectStandardError=$true
  $preflight.Environment['PGUSER']=$user; $preflight.Environment['PGPASSWORD']=$password
  $check=[Diagnostics.Process]::Start($preflight)
  $checkOut=$check.StandardOutput.ReadToEndAsync(); $checkErr=$check.StandardError.ReadToEndAsync(); $check.WaitForExit()
  if($check.ExitCode -ne 0 -or $checkOut.GetAwaiter().GetResult().Trim() -ne 'neondb_v59|neondb_owner|59|59|0') { throw 'V59 source identity or successful Flyway history mismatch; export stopped.' }
  $ageInfo = [Diagnostics.ProcessStartInfo]::new($age)
  foreach ($arg in @('-r',$recipient,'-o',$partial)) { [void]$ageInfo.ArgumentList.Add($arg) }
  $ageInfo.UseShellExecute=$false; $ageInfo.RedirectStandardInput=$true; $ageInfo.RedirectStandardError=$true
  $ageProcess=[Diagnostics.Process]::Start($ageInfo)
  $dockerInfo=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach ($arg in @('run','--rm','--pull=never','--memory','256m','--cpus','1','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=require','postgres:18-alpine','pg_dump','--format=custom','--no-owner','--no-acl','--serializable-deferrable','--host',$hostName,'--dbname','neondb_v59')) { [void]$dockerInfo.ArgumentList.Add($arg) }
  $dockerInfo.UseShellExecute=$false; $dockerInfo.RedirectStandardOutput=$true; $dockerInfo.RedirectStandardError=$true
  $dockerInfo.Environment['PGUSER']=$user; $dockerInfo.Environment['PGPASSWORD']=$password
  $started=[DateTime]::UtcNow
  $dockerProcess=[Diagnostics.Process]::Start($dockerInfo)
  $dockerError=$dockerProcess.StandardError.ReadToEndAsync()
  $ageError=$ageProcess.StandardError.ReadToEndAsync()
  $copy=$dockerProcess.StandardOutput.BaseStream.CopyToAsync($ageProcess.StandardInput.BaseStream)
  [void]$copy.GetAwaiter().GetResult()
  $ageProcess.StandardInput.Close()
  $dockerProcess.WaitForExit(); $ageProcess.WaitForExit()
  if ($dockerProcess.ExitCode -ne 0 -or $ageProcess.ExitCode -ne 0) { throw "Streaming export failed; Docker exit $($dockerProcess.ExitCode), age exit $($ageProcess.ExitCode)." }
  if ((Get-Item -LiteralPath $partial).Length -lt 1024) { throw 'Encrypted archive unexpectedly small.' }
  Protect-OwnerOnly $partial
  Move-Item -LiteralPath $partial -Destination $archive
  Protect-OwnerOnly $archive
  $sha=(Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash
  $seconds=[math]::Round(([DateTime]::UtcNow-$started).TotalSeconds,2)
  [pscustomobject]@{ Archive=$archive; Sha256=$sha; Bytes=(Get-Item -LiteralPath $archive).Length; ExportSeconds=$seconds; Branch=$ConfirmedBranchId; Database='neondb_v59' }
} finally {
  if ($dockerProcess -and -not $dockerProcess.HasExited) { $dockerProcess.Kill() }
  if ($ageProcess -and -not $ageProcess.HasExited) { $ageProcess.Kill() }
  if (Test-Path -LiteralPath $partial) { Remove-Item -LiteralPath $partial -Force }
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($userPtr)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passPtr)
  Remove-Variable user,password -ErrorAction SilentlyContinue
}
