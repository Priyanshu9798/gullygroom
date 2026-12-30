Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$path = Join-Path $env:LOCALAPPDATA 'GullyGroom\backups\appsail-development-v50-configuration-2026-12-30.dpapi.txt'
$raw = [System.Net.NetworkCredential]::new('', (ConvertTo-SecureString -String ([System.IO.File]::ReadAllText($path)))).Password
$variables = ($raw | ConvertFrom-Json).service.configuration.environment.variables
$env:GG_PREFLIGHT_REDIS_HOST = [string]$variables.REDIS_HOST
$env:GG_PREFLIGHT_REDIS_PORT = [string]$variables.REDIS_PORT
$env:GG_PREFLIGHT_REDIS_PASSWORD = [string]$variables.REDIS_PASSWORD
try {
    $python = @'
import os, redis
try:
    client = redis.Redis(host=os.environ['GG_PREFLIGHT_REDIS_HOST'], port=int(os.environ['GG_PREFLIGHT_REDIS_PORT']), password=os.environ['GG_PREFLIGHT_REDIS_PASSWORD'], ssl=True, socket_connect_timeout=5, socket_timeout=5, db=1)
    client.ping()
    print('Redis logical database 1 supported and reachable')
except Exception as error:
    print('Redis logical database 1 not verified: ' + type(error).__name__)
'@
    & python -c $python
    if ($LASTEXITCODE -ne 0) { throw 'Redis isolation probe failed' }
} finally {
    Remove-Item Env:GG_PREFLIGHT_REDIS_HOST,Env:GG_PREFLIGHT_REDIS_PORT,Env:GG_PREFLIGHT_REDIS_PASSWORD -ErrorAction SilentlyContinue
}
