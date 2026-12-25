$ErrorActionPreference = "Stop"
. (Join-Path $PSScriptRoot "neon-migration-guards.ps1")

function Assert-Throws([scriptblock]$Block, [string]$Label) {
    try {
        & $Block
        throw "FAILED: Expected exception for '$Label'"
    } catch {
        if ($_.Exception.Message -like "FAILED:*") { throw }
        Write-Host "[PASS] $Label -> $($_.Exception.Message)" -ForegroundColor Green
    }
}

# 1. Wrong endpoint & recovery endpoint
Assert-Throws {
    Assert-NeonDevJdbcEndpoint -JdbcUrl "jdbc:postgresql://ep-wrong.neon.tech/neondb?sslmode=require" -ExpectedHost "ep-dev-123.neon.tech"
} "Wrong endpoint rejected"

Assert-Throws {
    Assert-NeonDevJdbcEndpoint -JdbcUrl "jdbc:postgresql://ep-recovery-branch.neon.tech/neondb?sslmode=require" -ExpectedHost "ep-dev-123.neon.tech"
} "Recovery endpoint rejected"

# 2. Embedded credentials & unexpected parameters
Assert-Throws {
    Assert-NeonDevJdbcEndpoint -JdbcUrl "jdbc:postgresql://user:pass@ep-dev-123.neon.tech/neondb?sslmode=require" -ExpectedHost "ep-dev-123.neon.tech"
} "Embedded authority credentials rejected"

Assert-Throws {
    Assert-NeonDevJdbcEndpoint -JdbcUrl "jdbc:postgresql://ep-dev-123.neon.tech/neondb?sslmode=require&password=secret" -ExpectedHost "ep-dev-123.neon.tech"
} "Embedded query password rejected"

Assert-Throws {
    Assert-NeonDevJdbcEndpoint -JdbcUrl "jdbc:postgresql://ep-dev-123.neon.tech/neondb?sslmode=require&foo=bar" -ExpectedHost "ep-dev-123.neon.tech"
} "Unexpected JDBC parameter rejected"

# 3. Valid exact endpoint
Assert-NeonDevJdbcEndpoint -JdbcUrl "jdbc:postgresql://ep-dev-123.neon.tech:5432/neondb?sslmode=require" -ExpectedHost "ep-dev-123.neon.tech"
Write-Host "[PASS] Exact Neon Development endpoint accepted" -ForegroundColor Green

# 4. Flyway state parsing
$validInfo = ((1..49 | ForEach-Object { "| Versioned | $_ | desc | SQL | V$_.sql | 123 | 2026-12-25 | Success |" }) + "| Versioned | 50 | admin mfa | SQL | V50.sql | 456 | | Pending |") -join "`n"
Assert-FlywayPreMigrationState -FlywayInfoOutput $validInfo
Write-Host "[PASS] V1-V49 Success + V50 Pending accepted" -ForegroundColor Green

$unexpectedPending = $validInfo + "`n| Versioned | 51 | extra | SQL | V51.sql | 789 | | Pending |"
Assert-Throws { Assert-FlywayPreMigrationState -FlywayInfoOutput $unexpectedPending } "Unexpected V51 Pending rejected"

# 5. PreflightOnly safety check
$scriptText = Get-Content (Join-Path $PSScriptRoot "run-neon-dev-migrations.ps1") -Raw
if ($scriptText -notmatch '(?s)if \(\$PreflightOnly\).*?exit 0.*?flyway:migrate') {
    throw "PreflightOnly exit guard missing"
}
Write-Host "[PASS] PreflightOnly exits before migrate" -ForegroundColor Green
