# Uses the current user's DPAPI-protected GullyGroom vault; prints no credentials.
$ErrorActionPreference = "Stop"
$vaultPath = Join-Path $env:LOCALAPPDATA "GullyGroom\phase07-secrets.clixml"
$vault = Import-Clixml -LiteralPath $vaultPath
if (-not ($vault -is [System.Collections.IDictionary]) -or
    -not ($vault["NEON_DEV_USERNAME"] -is [Security.SecureString]) -or
    -not ($vault["NEON_DEV_PASSWORD"] -is [Security.SecureString])) {
    throw "Protected NEON_DEV_USERNAME and NEON_DEV_PASSWORD entries are unavailable."
}

$hostName = "ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech"
$jdbcUrl = "jdbc:postgresql://" + $hostName + ":5432/neondb?sslmode=require"
. (Join-Path $PSScriptRoot "neon-migration-guards.ps1")
Assert-NeonDevJdbcEndpoint -JdbcUrl $jdbcUrl -ExpectedHost $hostName -ExpectedPort 5432 -ExpectedDatabase "neondb"

$userPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault["NEON_DEV_USERNAME"])
$passPtr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault["NEON_DEV_PASSWORD"])
try {
    $env:FLYWAY_URL = $jdbcUrl
    $env:FLYWAY_USER = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($userPtr)
    $env:FLYWAY_PASSWORD = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($passPtr)
    $driver = Join-Path $env:USERPROFILE ".m2\repository\org\postgresql\postgresql\42.7.14\postgresql-42.7.14.jar"
    if (-not (Test-Path $driver)) { throw "PostgreSQL JDBC driver 42.7.14 is unavailable." }
    & java --class-path $driver (Join-Path $PSScriptRoot "NeonDevReadOnly.java")
    if ($LASTEXITCODE -ne 0) { throw "Read-only aggregate query failed." }
    & (Join-Path $PSScriptRoot "preflight-neon-v59-readonly.ps1") -ExpectedHost $hostName -ConfirmedProjectId "lively-surf-17058201" -ConfirmedBranchId "br-fancy-fire-aw8htf3l"
} finally {
    Remove-Item Env:FLYWAY_URL,Env:FLYWAY_USER,Env:FLYWAY_PASSWORD -ErrorAction SilentlyContinue
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($userPtr)
    [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($passPtr)
}
