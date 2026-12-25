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

$KeyId = $Secrets.RAZORPAY_KEY_ID
if ([string]::IsNullOrWhiteSpace($KeyId) -or -not ($KeyId -like "rzp_test_*")) {
    throw "SAFETY ABORT: RAZORPAY_KEY_ID must be a non-empty Test Mode key (rzp_test_*)."
}
Write-Host "[PASS] Razorpay Test Mode key prefix verified (rzp_test_*)." -ForegroundColor Green

# 1. Health & readiness
$Health = Invoke-WebRequest -Uri "$BackendUrl/actuator/health/readiness" -UseBasicParsing
if ($Health.StatusCode -ne 200) { throw "Backend readiness failed: $($Health.StatusCode)" }
Write-Host "[PASS] Backend readiness 200 OK." -ForegroundColor Green

# 2. Invalid webhook signature rejection
try {
    Invoke-WebRequest -Uri "$BackendUrl/api/v1/visits/webhook" -Method POST `
        -ContentType "application/json" `
        -Headers @{ "X-Razorpay-Signature" = "invalid_signature_test" } `
        -Body '{"event":"payment.captured","payload":{}}' `
        -UseBasicParsing -ErrorAction Stop | Out-Null
    throw "SECURITY FAILURE: Invalid webhook signature was accepted!"
} catch {
    $Code = $_.Exception.Response.StatusCode.value__
    if ($Code -ge 400 -and $Code -lt 500) {
        Write-Host "[PASS] Invalid webhook signature rejected with HTTP $Code." -ForegroundColor Green
    } else {
        throw "Unexpected webhook error status: $Code"
    }
}

Write-Host "Hosted Razorpay Test Mode baseline checks passed." -ForegroundColor Green
