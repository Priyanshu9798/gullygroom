# Read-only connection check for the separate V59 Upstash database.
$ErrorActionPreference = 'Stop'
$vault = Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if ($vault['REDIS_V59_PASSWORD'] -isnot [Security.SecureString]) { throw 'Protected REDIS_V59_PASSWORD is unavailable' }
$snapshot = Join-Path $env:LOCALAPPDATA 'GullyGroom\backups\appsail-development-v50-configuration-2026-12-30.dpapi.txt'
$raw = [System.Net.NetworkCredential]::new('', (ConvertTo-SecureString -String ([System.IO.File]::ReadAllText($snapshot)))).Password
$oldHost = [string](($raw | ConvertFrom-Json).service.configuration.environment.variables.REDIS_HOST)
$newHost = 'wondrous-kiwi-174128.upstash.io'
if ($oldHost -ceq $newHost) { throw 'V59 Redis host is not isolated from V50' }
$pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['REDIS_V59_PASSWORD'])
try {
    $env:GG_PREFLIGHT_REDIS_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    $python = @'
import os, redis
r=redis.Redis(host='wondrous-kiwi-174128.upstash.io',port=6379,username='default',password=os.environ['GG_PREFLIGHT_REDIS_PASSWORD'],ssl=True,socket_connect_timeout=5,socket_timeout=5)
assert r.ping() is True
print('V59 Redis TLS PING passed; endpoint differs from V50')
'@
    & python -c $python
    if ($LASTEXITCODE -ne 0) { throw 'V59 Redis connection verification failed' }
} finally {
    Remove-Item Env:GG_PREFLIGHT_REDIS_PASSWORD -ErrorAction SilentlyContinue
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
}
