# Development-only Cloudinary configuration. Secrets travel through stdin and are never logged.
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$vault = Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if ($vault -isnot [Collections.IDictionary]) { throw 'Protected vault unavailable.' }
$keys = @('MEDIA_CLOUD', 'MEDIA_API_KEY', 'MEDIA_API_SECRET', 'MEDIA_SIGNED_PRESET')
$payload = @{}
foreach ($key in $keys) {
  $secure = $vault[$key]
  if ($secure -isnot [Security.SecureString] -or $secure.Length -eq 0) { throw "Protected $key missing." }
  $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secure)
  try { $payload[$key] = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}
try {
  $payload | ConvertTo-Json -Compress | node (Join-Path $PSScriptRoot 'enable-development-cloudinary.cjs')
  if ($LASTEXITCODE -ne 0) { throw 'Development Cloudinary configuration readback failed.' }
} finally {
  foreach ($key in $keys) { $payload[$key] = $null }
}
