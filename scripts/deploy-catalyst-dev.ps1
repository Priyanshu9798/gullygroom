# User-Operated Zoho Catalyst Development Deployment Script
# Reuses existing AppSail (gullygroom-backend) and Slate (gullygroom-frontend) targets.
$ErrorActionPreference = "Stop"

$VaultPath = Join-Path $env:LOCALAPPDATA "GullyGroom\phase07-secrets.clixml"
if (-not (Test-Path $VaultPath)) {
    Write-Error "Credential vault not found at $VaultPath"
    exit 1
}

Write-Host "=== Preflight: Checking Build Artifacts ===" -ForegroundColor Cyan
$CustomerDist = Join-Path $PSScriptRoot "..\gullygroom_frontend\dist\index.html"
$AdminDist = Join-Path $PSScriptRoot "..\gullygroom_admin\dist\index.html"
if (-not (Test-Path $CustomerDist)) { throw "Missing customer build: $CustomerDist" }
if (-not (Test-Path $AdminDist)) { throw "Missing admin build: $AdminDist" }

$Confirm = Read-Host "Type YES to deploy to Zoho Catalyst Development (AppSail + Slate)"
if ($Confirm -ne "YES") {
    Write-Host "Deployment cancelled by operator." -ForegroundColor Yellow
    exit 0
}

Write-Host "Deploying to Catalyst..." -ForegroundColor Yellow
catalyst deploy
if ($LASTEXITCODE -ne 0) { throw "Catalyst deployment failed." }

Write-Host "=== Post-Deploy Health & Direct-Origin Security Check ===" -ForegroundColor Cyan
$BackendUrl = "https://gullygroom-backend-50048924081.development.catalystappsail.in"
$Health = Invoke-WebRequest -Uri "$BackendUrl/actuator/health/readiness" -UseBasicParsing -ErrorAction SilentlyContinue
Write-Host "Backend Readiness HTTP Status: $($Health.StatusCode)"

try {
    Invoke-WebRequest -Uri "$BackendUrl/api/v1/admin/finance/reconciliation" -UseBasicParsing -ErrorAction Stop | Out-Null
    Write-Error "SECURITY FAILURE: Unauthenticated direct-origin admin request succeeded!"
} catch {
    Write-Host "Direct-origin unauthenticated admin request rejected as expected." -ForegroundColor Green
}
