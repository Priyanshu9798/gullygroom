# Read-only candidate Flyway preflight. Never run against an unverified target.
param(
    [Parameter(Mandatory = $true)][string]$ExpectedHost,
    [Parameter(Mandatory = $true)][string]$ConfirmedProjectId,
    [Parameter(Mandatory = $true)][string]$ConfirmedBranchId
)

$ErrorActionPreference = "Stop"
if ($ConfirmedProjectId -ne "lively-surf-17058201" -or
    $ConfirmedBranchId -ne "br-fancy-fire-aw8htf3l") {
    throw "SAFETY ABORT: Supplied Development project/branch IDs differ from the recorded target."
}
if (-not $env:FLYWAY_URL -or -not $env:FLYWAY_USER -or -not $env:FLYWAY_PASSWORD) {
    throw "SAFETY ABORT: Supply process-scoped Flyway credentials from the protected Development source."
}
. (Join-Path $PSScriptRoot "neon-migration-guards.ps1")
Assert-NeonDevJdbcEndpoint -JdbcUrl $env:FLYWAY_URL -ExpectedHost $ExpectedHost -ExpectedPort 5432 -ExpectedDatabase "neondb"

$backend = Join-Path $PSScriptRoot "..\gullygroom_backend"
Push-Location $backend
try {
    $info = & mvn -ntp flyway:info 2>&1
    if ($LASTEXITCODE -ne 0) { throw "Flyway info failed. Stop before migration." }
    $text = $info | Out-String
    $versions = @{}
    foreach ($line in ($text -split "`r?`n")) {
        if ($line -match '^\s*(?:\[INFO\]\s*)?\|\s*Versioned\s*\|\s*(\d+)\s*\|.*\|\s*(Success|Pending|Failed|Outdated|Future|Missing)\s*\|') {
            $versions[[int]$Matches[1]] = $Matches[2]
        }
    }
    if ($versions.Count -ne 59) { throw "Flyway info did not parse exactly V1-V59. Stop and inspect captured output securely." }
    for ($v = 1; $v -le 50; $v++) {
        if ($versions[$v] -ne "Success") { throw "V$v is not Success. Stop." }
    }
    for ($v = 51; $v -le 59; $v++) {
        if ($versions[$v] -ne "Pending") { throw "V$v is not Pending. Stop." }
    }
    & mvn -ntp flyway:validate '-Dflyway.ignoreMigrationPatterns=*:pending' 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "Candidate checksum validation failed. Stop; do not repair history." }
    Write-Output "READ-ONLY PREFLIGHT PASS: V1-V50 Success and candidate checksums valid; V51-V59 Pending."
} finally {
    Pop-Location
}
