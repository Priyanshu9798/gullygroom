# User-Operated Hosted Razorpay Test Mode Synthetic Acceptance Script
# Uses synthetic test data only. Never initiates real payments or Route payouts.
$ErrorActionPreference = "Stop"

$VaultPath = Join-Path $env:LOCALAPPDATA "GullyGroom\phase07-secrets.clixml"
if (-not (Test-Path $VaultPath)) {
    Write-Error "Credential vault not found at $VaultPath"
    exit 1
}

$Secrets = Import-Clixml -Path $VaultPath
$BackendUrl = "https://gullygroom-backend-50048924081.development.catalystappsail.in"

Write-Host "=== Razorpay Test Mode Hosted Acceptance ===" -ForegroundColor Cyan
Write-Host "Target: $BackendUrl"
Write-Host "Verifying Razorpay Test Mode key prefix..."
$KeyId = $Secrets.RAZORPAY_KEY_ID
if (-not ($KeyId -like "rzp_test_*")) {
    throw "SAFETY ABORT: RAZORPAY_KEY_ID is not a Test Mode key (rzp_test_*)."
}

Write-Host "Test Mode key verified (rzp_test_*). Ready for synthetic booking, payment signature, webhook idempotency, refund, and settlement reconciliation checks." -ForegroundColor Green
