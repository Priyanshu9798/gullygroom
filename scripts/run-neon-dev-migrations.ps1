# User-Operated Neon Development Migration Script (V50)
# Uses process-scoped Flyway environment variables (never command-line credentials).
param(
    [switch]$PreflightOnly
)

$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "neon-migration-guards.ps1")

$VaultPath = Join-Path $env:LOCALAPPDATA "GullyGroom\phase07-secrets.clixml"
if (-not (Test-Path $VaultPath)) {
    Write-Error "Credential vault not found at $VaultPath"
    exit 1
}

Write-Host "=== Preflight: Neon Development Recovery & Flyway Check ===" -ForegroundColor Cyan
Write-Host "Expected recovery branch: backup-before-phase07-20261225 (br-floral-block-awi6z6ff)"
Write-Host "Target migration: V50 (Admin MFA Security)"

$ExpectedHost = Read-Host "Enter independently verified Neon Development hostname (e.g. ep-xxx.ap-southeast-1.aws.neon.tech)"
$ExpectedDb = Read-Host "Enter expected Development database name (default: neondb)"
if ([string]::IsNullOrWhiteSpace($ExpectedDb)) { $ExpectedDb = "neondb" }

$JdbcSec = Read-Host "Enter Neon Development JDBC URL (must match ${ExpectedHost}:5432/${ExpectedDb}?sslmode=require)" -AsSecureString
$JdbcBstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($JdbcSec)
$PlainJdbc = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($JdbcBstr)

Assert-NeonDevJdbcEndpoint -JdbcUrl $PlainJdbc -ExpectedHost $ExpectedHost -ExpectedPort 5432 -ExpectedDatabase $ExpectedDb

$DbUser = Read-Host "Enter Neon Development DB username"
if ([string]::IsNullOrWhiteSpace($DbUser)) {
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($JdbcBstr)
    throw "SAFETY ABORT: DB username cannot be empty."
}
$PassSec = Read-Host "Enter Neon Development DB password" -AsSecureString
$PassBstr = [System.Runtime.InteropServices.Marshal]::SecureStringToBSTR($PassSec)
$PlainPass = [System.Runtime.InteropServices.Marshal]::PtrToStringAuto($PassBstr)
if ([string]::IsNullOrWhiteSpace($PlainPass)) {
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($JdbcBstr)
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($PassBstr)
    throw "SAFETY ABORT: DB password cannot be empty."
}

try {
    $env:FLYWAY_URL = $PlainJdbc
    $env:FLYWAY_USER = $DbUser
    $env:FLYWAY_PASSWORD = $PlainPass

    Push-Location (Join-Path $PSScriptRoot "..\gullygroom_backend")

    Write-Host "Running Flyway preflight validate (allowing pending V50)..." -ForegroundColor Yellow
    mvn flyway:validate "-Dflyway.target=50" "-Dflyway.ignoreMigrationPatterns=*:pending"
    if ($LASTEXITCODE -ne 0) { throw "flyway:validate failed (exit $LASTEXITCODE)." }

    Write-Host "Running Flyway info..." -ForegroundColor Yellow
    $InfoOut = mvn flyway:info "-Dflyway.target=50" | Out-String
    Write-Host $InfoOut
    if ($LASTEXITCODE -ne 0) { throw "flyway:info failed (exit $LASTEXITCODE)." }
    Assert-FlywayPreMigrationState -FlywayInfoOutput $InfoOut

    if ($PreflightOnly) {
        Write-Host "Preflight-only mode complete. No migrations applied." -ForegroundColor Green
        exit 0
    }

    $Confirm = Read-Host "Type YES to apply pending migration V50 to Neon Development ($ExpectedHost/$ExpectedDb)"
    if ($Confirm -ne "YES") {
        Write-Host "Migration cancelled by operator." -ForegroundColor Yellow
        exit 0
    }

    mvn flyway:migrate "-Dflyway.target=50"
    if ($LASTEXITCODE -ne 0) {
        throw "flyway:migrate failed (exit $LASTEXITCODE). Restore from Neon branch backup-before-phase07-20261225 if needed."
    }

    Write-Host "Verifying final Flyway state (strict validate)..." -ForegroundColor Green
    mvn flyway:validate "-Dflyway.target=50"
    if ($LASTEXITCODE -ne 0) { throw "Post-migration strict flyway:validate failed (exit $LASTEXITCODE)." }
    mvn flyway:info "-Dflyway.target=50"
    if ($LASTEXITCODE -ne 0) { throw "Post-migration flyway:info failed (exit $LASTEXITCODE)." }
} finally {
    Pop-Location
    Remove-Item Env:FLYWAY_URL -ErrorAction SilentlyContinue
    Remove-Item Env:FLYWAY_USER -ErrorAction SilentlyContinue
    Remove-Item Env:FLYWAY_PASSWORD -ErrorAction SilentlyContinue
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($JdbcBstr)
    [System.Runtime.InteropServices.Marshal]::ZeroFreeBSTR($PassBstr)
}
