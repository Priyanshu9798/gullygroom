Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
try {
  $sql="select current_database()||'|'||s.revision||'|'||s.payment_minutes||'|'||s.approval_minutes||'|'||(select count(*) from platform_booking_settings_history)||'|'||(select count(*) from platform_booking_settings_history where revision=s.revision and reason='BE8 V60 hosted same-value acceptance') from platform_booking_settings s where s.id=1"
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h','ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech','-d','neondb_v59','-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false;$p.RedirectStandardOutput=$true;$p.RedirectStandardError=$true
  $p.Environment['PGUSER']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up)
  $p.Environment['PGPASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $proc=[Diagnostics.Process]::Start($p);$out=$proc.StandardOutput.ReadToEndAsync();$err=$proc.StandardError.ReadToEndAsync();$proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Read-only settings query failed.'}
  $parts=$out.GetAwaiter().GetResult().Trim().Split('|')
  if($parts.Count -ne 6 -or $parts[0] -ne 'neondb_v59'){throw 'Settings database identity mismatch.'}
  $result=[ordered]@{database=$parts[0];revision=[int]$parts[1];paymentMinutes=[int]$parts[2];approvalMinutes=[int]$parts[3];historyRows=[int]$parts[4];matchingAcceptanceRows=[int]$parts[5]}
  $result|ConvertTo-Json -Compress
} finally {
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)
}
