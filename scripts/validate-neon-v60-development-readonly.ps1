# Validates candidate V1-V59 checksums against Development neondb_v59.
# V60 must be the only pending migration. Never runs flyway:migrate.
$ErrorActionPreference='Stop'
$endpoint='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech'
$jdbc='jdbc:postgresql://'+$endpoint+':5432/neondb_v59?sslmode=require'
. (Join-Path $PSScriptRoot 'neon-migration-guards.ps1')
Assert-NeonDevJdbcEndpoint -JdbcUrl $jdbc -ExpectedHost $endpoint -ExpectedDatabase 'neondb_v59'
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
if(-not ($vault['NEON_DEV_USERNAME'] -is [Security.SecureString]) -or -not ($vault['NEON_DEV_PASSWORD'] -is [Security.SecureString])) { throw 'Protected Development credential unavailable.' }
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
try {
  $env:FLYWAY_URL=$jdbc
  $env:FLYWAY_USER=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up)
  $env:FLYWAY_PASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $env:MAVEN_OPTS='-Xmx384m -XX:MaxMetaspaceSize=160m'
  $repo=Join-Path $env:USERPROFILE '.m2\repository'
  $backend=Join-Path $PSScriptRoot '..\gullygroom_backend'
  Push-Location $backend
  try {
    $args=@('-o','-ntp',"-Dmaven.repo.local=$repo",'-Dflyway.locations=filesystem:src/main/resources/db/migration')
    $info=& mvn.cmd @args flyway:info 2>&1
    if($LASTEXITCODE -ne 0) { throw 'Flyway info failed.' }
    $rows=@($info | Where-Object { $_ -match '^\s*(?:\[INFO\]\s*)?\|\s*Versioned\s*\|\s*\d+\s*\|' })
    $success=@($rows | Where-Object { $_ -match '\| Success\s+\|' })
    $pending=@($rows | Where-Object { $_ -match '\| Pending\s+\|' })
    if($rows.Count -ne 60 -or $success.Count -ne 59 -or $pending.Count -ne 1 -or $pending[0] -notmatch '\|\s+60\s+\|') {
      $sample=@($info | Where-Object { $_ -match 'Versioned|Pending|Success' } | Select-Object -Last 3)
      throw "Flyway candidate sequence mismatch: rows=$($rows.Count), success=$($success.Count), pending=$($pending.Count); sample=$($sample -join ' ; ')"
    }
    & mvn.cmd @args '-Dflyway.ignoreMigrationPatterns=*:pending' flyway:validate 2>&1 | Out-Null
    if($LASTEXITCODE -ne 0) { throw 'Candidate V1-V59 checksum validation failed.' }
    [pscustomobject]@{Target='Development/neondb_v59';ExistingSuccessful=59;Pending='V60';ChecksumValidation='PASS';HostedMigrationExecuted=$false}
  } finally { Pop-Location }
} finally {
  Remove-Item Env:FLYWAY_URL,Env:FLYWAY_USER,Env:FLYWAY_PASSWORD,Env:MAVEN_OPTS -ErrorAction SilentlyContinue
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)
}
