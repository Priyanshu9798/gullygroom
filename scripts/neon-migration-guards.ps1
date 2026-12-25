function Assert-NeonDevJdbcEndpoint {
    param(
        [Parameter(Mandatory = $true)][string]$JdbcUrl,
        [Parameter(Mandatory = $true)][string]$ExpectedHost,
        [int]$ExpectedPort = 5432,
        [string]$ExpectedDatabase = "neondb"
    )
    if ([string]::IsNullOrWhiteSpace($JdbcUrl) -or [string]::IsNullOrWhiteSpace($ExpectedHost)) {
        throw "SAFETY ABORT: JDBC URL and expected host cannot be empty."
    }
    if ($JdbcUrl -notmatch '^jdbc:postgresql://([^/?#]+)/([^?#]+)(\?([^#]*))?$') {
        throw "SAFETY ABORT: Invalid PostgreSQL JDBC URL format."
    }
    $authority = $Matches[1]
    $database = $Matches[2]
    $query = $Matches[4]

    if ($authority -match '@') {
        throw "SAFETY ABORT: Embedded credentials in JDBC authority are forbidden."
    }
    $hostPort = $authority -split ':'
    $actualHost = $hostPort[0]
    $actualPort = if ($hostPort.Count -gt 1) { [int]$hostPort[1] } else { 5432 }

    if ($actualHost -ne $ExpectedHost -or $actualPort -ne $ExpectedPort -or $database -ne $ExpectedDatabase) {
        throw "SAFETY ABORT: JDBC target ($actualHost`:$actualPort/$database) does not match expected Development target ($ExpectedHost`:$ExpectedPort/$ExpectedDatabase)."
    }

    $hasSslRequire = $false
    if (-not [string]::IsNullOrWhiteSpace($query)) {
        foreach ($pair in ($query -split '&')) {
            $kv = $pair -split '=', 2
            $k = $kv[0]
            $v = if ($kv.Count -gt 1) { $kv[1] } else { "" }
            if ($k -in @("user", "password")) {
                throw "SAFETY ABORT: Embedded credentials in JDBC query parameters are forbidden."
            }
            if ($k -notin @("sslmode", "channel_binding")) {
                throw "SAFETY ABORT: Unexpected JDBC parameter '$k'."
            }
            if ($k -eq "sslmode" -and $v -eq "require") {
                $hasSslRequire = $true
            }
        }
    }
    if (-not $hasSslRequire) {
        throw "SAFETY ABORT: JDBC URL must include sslmode=require."
    }
}

function Assert-FlywayPreMigrationState {
    param([Parameter(Mandatory = $true)][string]$FlywayInfoOutput)

    $versions = @{}
    foreach ($rawLine in ($FlywayInfoOutput -split "`r?`n")) {
        $line = ($rawLine -replace "`e\[[0-9;]*[mK]", "") -replace '^\s*\[INFO\]\s*', ''
        $line = $line.Trim()
        if ($line -match '^\|\s*Versioned\s*\|\s*(\d+)\s*\|.*\|\s*(Success|Pending|Failed|Outdated|Future|Missing)\s*\|\s*(?:Yes|No)?\s*\|?$') {
            $versions[[int]$Matches[1]] = $Matches[2]
        }
    }
    if ($versions.Count -eq 0) {
        throw "SAFETY ABORT: Could not parse any Flyway migration rows."
    }
    for ($v = 1; $v -le 49; $v++) {
        if ($versions[$v] -ne "Success") {
            throw "SAFETY ABORT: Expected V$v to be Success, found '$($versions[$v])'."
        }
    }
    if ($versions[50] -ne "Pending") {
        throw "SAFETY ABORT: Expected V50 to be Pending, found '$($versions[50])'."
    }
    foreach ($k in $versions.Keys) {
        if ($k -lt 1 -or $k -gt 50) {
            throw "SAFETY ABORT: Unexpected migration version V$k ($($versions[$k]))."
        }
    }
}
