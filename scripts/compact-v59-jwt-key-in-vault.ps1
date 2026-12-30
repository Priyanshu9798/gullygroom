# Replaces the undeployed V59 RSA key pair with a 2048-bit pair to fit Catalyst environment limits.
$ErrorActionPreference='Stop'
$path=Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml'
$vault=Import-Clixml -LiteralPath $path
if($vault['V59_JWT_PRIVATE_KEY_PEM'] -isnot [Security.SecureString]){throw 'V59 JWT key is missing'}
$node=@'
const crypto=require('crypto');const p=crypto.generateKeyPairSync('rsa',{modulusLength:2048,privateKeyEncoding:{type:'pkcs8',format:'pem'},publicKeyEncoding:{type:'spki',format:'pem'}});process.stdout.write(JSON.stringify(p));
'@
$pair=(& node -e $node)|ConvertFrom-Json
if($LASTEXITCODE -ne 0 -or -not $pair.privateKey -or -not $pair.publicKey){throw 'JWT pair generation failed'}
$vault['V59_JWT_PRIVATE_KEY_PEM']=ConvertTo-SecureString ([string]$pair.privateKey) -AsPlainText -Force
$vault['V59_JWT_PUBLIC_KEY_PEM']=ConvertTo-SecureString ([string]$pair.publicKey) -AsPlainText -Force
$vault|Export-Clixml -LiteralPath $path -Force
Write-Output 'Undeployed V59 JWT key pair replaced in protected vault with separate RSA-2048 pair.'
