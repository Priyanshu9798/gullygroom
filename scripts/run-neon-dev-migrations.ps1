# User-Operated Neon Development Migration Script (V32-V50)
# Never prints or logs decrypted credentials.
$ErrorActionPreference = "Stop"

$VaultPath = Join-Path $env:LOCALAPPDATA "GullyGroom\phase07-secrets.clixml"
if (-not (Test-Path $VaultPath)) {
    Write-Error "Credential vault not found at $VaultPath"
    exit 1
}

Write-Host "=== Preflight: Neon Development Recovery & Flyway Check ===" -ForegroundColor Cyan
Write-Host "Expected recovery branch: backup-before-phase07-20261225 (br-floral-block-awi6z6ff)"
Write-Host "Pending migrations: V32 through V50"

$JdbcUrl = Read-Host "Enter Neon Development JDBC URL (e.g. jdbc:postgresql://.../neondb?sslmode=require)" -AsSecureString
$Bstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($JdbcUrl)
$PlainJdbc = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($Bstr)

$DbUser = Read-Host "Enter Neon Development DB username"
$DbPass = Read-Host "Enter Neon Development DB password" -AsSecureString
$PassBstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($DbPass)
$PlainPass = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($PassBstr)

try {
    Push-Location (Join-Path $PSScriptRoot "..\gullygroom_backend")
    Write-Host "Running Flyway info..." -ForegroundColor Yellow
    mvn flyway:info "-Dflyway.url=$PlainJdbc" "-Dflyway.user=$DbUser" "-Dflyway.password=$PlainPass"
    if ($LASTEXITCODE -ne 0) { throw "flyway:info failed." }

    $Confirm = Read-Host "Type YES to apply pending migrations V32-V50 to Neon Development"
    if ($Confirm -ne "YES") {
        Write-Host "Migration cancelled by operator." -ForegroundColor Yellow
        exit 0
    }

    mvn flyway:migrate "-Dflyway.url=$PlainJdbc" "-Dflyway.user=$DbUser" "-Dflyway.password=$PlainPass"
    if ($LASTEXITCODE -ne 0) { throw "flyway:migrate failed. Restore from Neon branch backup-before-phase07-20261225 if needed." }

    Write-Host "Verifying final Flyway state..." -ForegroundColor Green
    mvn flyway:info "-Dflyway.url=$PlainJdbc" "-Dflyway.user=$DbUser" "-Dflyway.password=$PlainPass"
} finally {
    Pop-Location
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($Bstr)
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($PassBstr)
}
