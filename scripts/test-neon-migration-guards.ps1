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

# 4. Flyway 12.11.0 [INFO] table state parsing (7 columns with Undoable)
$validInfo = ((1..49 | ForEach-Object { "[INFO] | Versioned | $_ | desc | SQL | 2026-12-25 07:45:57 | Success | No |" }) + "[INFO] | Versioned | 50 | admin mfa security | SQL | | Pending | No |") -join "`n"
Assert-FlywayPreMigrationState -FlywayInfoOutput $validInfo
Write-Host "[PASS] Flyway 12.11.0 [INFO] V1-V49 Success + V50 Pending accepted" -ForegroundColor Green

$unexpectedPending = $validInfo + "`n[INFO] | Versioned | 51 | extra | SQL | | Pending | No |"
Assert-Throws { Assert-FlywayPreMigrationState -FlywayInfoOutput $unexpectedPending } "Unexpected V51 Pending rejected"

# 5. PreflightOnly safety check
$scriptText = Get-Content (Join-Path $PSScriptRoot "run-neon-dev-migrations.ps1") -Raw
if ($scriptText -notmatch '(?s)if \(\$PreflightOnly\).*?exit 0.*?flyway:migrate') {
    throw "PreflightOnly exit guard missing"
}
Write-Host "[PASS] PreflightOnly exits before migrate" -ForegroundColor Green
