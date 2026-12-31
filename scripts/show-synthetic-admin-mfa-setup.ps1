param([switch]$ShowSetupKey)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'

# Read-only recovery for the synthetic Development administrator. The secret is
# decrypted in memory and shown only in the operator's own interactive console.
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
$mk=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['V59_MFA_ENCRYPTION_KEY'])
$keyBytes=$null
$plain=$null
try {
  $sql="select current_database()||'|'||m.enabled||'|'||m.encrypted_secret from admin_mfa_credentials m join users u on u.id=m.user_id where u.email='be8-v59-admin@example.invalid'"
  $p=[Diagnostics.ProcessStartInfo]::new('docker')
  foreach($arg in @('run','--rm','--pull=never','--memory','256m','-e','PGUSER','-e','PGPASSWORD','-e','PGSSLMODE=verify-full','-e','PGSSLROOTCERT=system','postgres:18-alpine','psql','-XAt','-v','ON_ERROR_STOP=1','-h','ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech','-d','neondb_v59','-c',$sql)){[void]$p.ArgumentList.Add($arg)}
  $p.UseShellExecute=$false; $p.RedirectStandardOutput=$true; $p.RedirectStandardError=$true
  $p.Environment['PGUSER']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up)
  $p.Environment['PGPASSWORD']=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $proc=[Diagnostics.Process]::Start($p)
  $stdout=$proc.StandardOutput.ReadToEndAsync(); $stderr=$proc.StandardError.ReadToEndAsync(); $proc.WaitForExit()
  if($proc.ExitCode -ne 0){throw 'Read-only Development MFA query failed.'}
  $parts=$stdout.GetAwaiter().GetResult().Trim().Split('|')
  if($parts.Count -ne 3 -or $parts[0] -ne 'neondb_v59' -or $parts[1] -notin @('t','true')){throw 'Synthetic Admin MFA identity or enrollment mismatch.'}
  $combined=[Convert]::FromBase64String($parts[2])
  if($combined.Length -le 28){throw 'Encrypted MFA payload is invalid.'}
  $keyText=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($mk)
  try {$keyBytes=[Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($keyText))}
  finally {$keyText=$null}
  $nonce=$combined[0..11]
  $ciphertext=$combined[12..($combined.Length-17)]
  $tag=$combined[($combined.Length-16)..($combined.Length-1)]
  $plain=New-Object byte[] $ciphertext.Length
  $aes=[Security.Cryptography.AesGcm]::new($keyBytes,16)
  try {$aes.Decrypt($nonce,$ciphertext,$tag,$plain)}
  finally {$aes.Dispose()}
  $setupKey=[Text.Encoding]::UTF8.GetString($plain)
  if($setupKey -notmatch '^[A-Z2-7]{32}$'){throw 'Decrypted MFA key failed format validation.'}
  if($ShowSetupKey){
    if(-not [Environment]::UserInteractive){throw 'Run this only in your own interactive PowerShell window.'}
    Write-Host 'Add a time-based account to your authenticator app using this manual setup key:'
    Write-Host ('Account: be8-v59-admin@example.invalid')
    Write-Host ('Issuer: GullyGroom')
    Write-Host ('Setup key: '+$setupKey)
    Write-Host 'Type: time-based, SHA-1, 6 digits, 30 seconds.'
  } else {Write-Output 'PASS: synthetic Development Admin MFA is enrolled and its protected setup key can be recovered locally.'}
} finally {
  if($plain){[Array]::Clear($plain,0,$plain.Length)}
  if($keyBytes){[Array]::Clear($keyBytes,0,$keyBytes.Length)}
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($mk)
}
