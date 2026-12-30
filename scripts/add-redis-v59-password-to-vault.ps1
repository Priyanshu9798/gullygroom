# Operator-run interactive helper. Never accepts or prints the password as an argument.
$ErrorActionPreference = 'Stop'
$vaultPath = Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml'
$vault = Import-Clixml -LiteralPath $vaultPath
if (-not ($vault -is [System.Collections.IDictionary])) { throw 'Expected a protected dictionary vault' }
if ($vault.Contains('REDIS_V59_PASSWORD')) { throw 'REDIS_V59_PASSWORD already exists; refusing silent overwrite' }
$password = Read-Host 'Enter the separate V59 Upstash Redis password (default user)' -AsSecureString
if ($null -eq $password -or $password.Length -eq 0) { throw 'Password entry cancelled or empty' }
$vault['REDIS_V59_PASSWORD'] = $password
$vault | Export-Clixml -LiteralPath $vaultPath -Force
Write-Output 'Protected REDIS_V59_PASSWORD vault entry saved for the current Windows user.'
