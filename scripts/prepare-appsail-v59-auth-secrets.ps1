# Creates separate Development V59 auth material in the current user's DPAPI vault.
# Never prints secret values or writes them to the repository.
$ErrorActionPreference = 'Stop'
$vaultPath = Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml'
$vault = Import-Clixml -LiteralPath $vaultPath
if (-not ($vault -is [System.Collections.IDictionary])) { throw 'Expected protected dictionary vault' }
$names = @('V59_JWT_PRIVATE_KEY_PEM','V59_JWT_PUBLIC_KEY_PEM','V59_OTP_HMAC_SECRET','V59_MFA_ENCRYPTION_KEY','V59_STAFF_INVITATION_ENCRYPTION_KEY_BASE64')
if (@($names | Where-Object { $vault.Contains($_) }).Count -gt 0) { throw 'V59 auth material already exists; refusing overwrite' }
$nodeScript = @'
const crypto=require('crypto');
const pair=crypto.generateKeyPairSync('rsa',{modulusLength:3072,privateKeyEncoding:{type:'pkcs8',format:'pem'},publicKeyEncoding:{type:'spki',format:'pem'}});
process.stdout.write(JSON.stringify({privateKey:pair.privateKey,publicKey:pair.publicKey,otp:crypto.randomBytes(48).toString('base64'),mfa:crypto.randomBytes(48).toString('base64'),invitation:crypto.randomBytes(32).toString('base64')}));
'@
$material = (& node -e $nodeScript) | ConvertFrom-Json
if ($LASTEXITCODE -ne 0 -or -not $material.privateKey -or -not $material.publicKey) { throw 'V59 key generation failed' }
$vault['V59_JWT_PRIVATE_KEY_PEM'] = ConvertTo-SecureString ([string]$material.privateKey) -AsPlainText -Force
$vault['V59_JWT_PUBLIC_KEY_PEM'] = ConvertTo-SecureString ([string]$material.publicKey) -AsPlainText -Force
try {
    $vault['V59_OTP_HMAC_SECRET'] = ConvertTo-SecureString ([string]$material.otp) -AsPlainText -Force
    $vault['V59_MFA_ENCRYPTION_KEY'] = ConvertTo-SecureString ([string]$material.mfa) -AsPlainText -Force
    $vault['V59_STAFF_INVITATION_ENCRYPTION_KEY_BASE64'] = ConvertTo-SecureString ([string]$material.invitation) -AsPlainText -Force
    $vault | Export-Clixml -LiteralPath $vaultPath -Force
} finally { $material = $null }
$verify = Import-Clixml -LiteralPath $vaultPath
if (@($names | Where-Object { $verify[$_] -isnot [Security.SecureString] }).Count -gt 0) { throw 'V59 auth material verification failed' }
Write-Output 'Separate V59 JWT, OTP, MFA and invitation material saved in the protected vault.'
