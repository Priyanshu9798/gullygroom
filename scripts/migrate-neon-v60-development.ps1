# Authorized only for Development phase05-staging/neondb_v59 after verified backup.
# Stops on any target, archive, checksum or migration mismatch.
$ErrorActionPreference='Stop'
$endpoint='ep-floral-mode-awc37nom.c-12.us-east-1.aws.neon.tech'
$jdbc='jdbc:postgresql://'+$endpoint+':5432/neondb_v59?sslmode=require'
. (Join-Path $PSScriptRoot 'neon-migration-guards.ps1')
Assert-NeonDevJdbcEndpoint -JdbcUrl $jdbc -ExpectedHost $endpoint -ExpectedDatabase 'neondb_v59'
$archive=Join-Path $env:LOCALAPPDATA 'GullyGroom\backups\neondb_v59-phase05-staging-pre-v60-20261231T033644Z.dump.age'
if(-not (Test-Path -LiteralPath $archive) -or (Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne '90EFAEA3B74C80AA2DC1872F9D2F592D99FBB03FF9331ED7AAB6398029ADDCF9') { throw 'Verified pre-V60 recovery archive is unavailable or changed.' }
$migration=Join-Path $PSScriptRoot '..\gullygroom_backend\src\main\resources\db\migration\V60__platform_booking_settings.sql'
if((Get-FileHash -LiteralPath $migration -Algorithm SHA256).Hash -ne '5AAF3C74B06EC11B21EC500975F1B50BFEF7F3F9A29360E99BE31897E8802C3E') { throw 'V60 SQL checksum changed.' }
$pre=& (Join-Path $PSScriptRoot 'validate-neon-v60-development-readonly.ps1')
if($pre.ChecksumValidation -ne 'PASS' -or $pre.Pending -ne 'V60' -or $pre.ExistingSuccessful -ne 59) { throw 'V60 preflight failed.' }
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
$up=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_USERNAME'])
$pp=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault['NEON_DEV_PASSWORD'])
try {
  $env:FLYWAY_URL=$jdbc
  $env:FLYWAY_USER=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($up)
  $env:FLYWAY_PASSWORD=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($pp)
  $env:MAVEN_OPTS='-Xmx384m -XX:MaxMetaspaceSize=160m'
  $repo=Join-Path $env:USERPROFILE '.m2\repository'
  Push-Location (Join-Path $PSScriptRoot '..\gullygroom_backend')
  try {
    $args=@('-o','-ntp',"-Dmaven.repo.local=$repo",'-Dflyway.locations=filesystem:src/main/resources/db/migration','-Dflyway.target=60','-Dflyway.outOfOrder=false','-Dflyway.baselineOnMigrate=false')
    & mvn.cmd @args flyway:migrate
    if($LASTEXITCODE -ne 0) { throw 'V60 migration failed; stop and inspect hosted state.' }
    & mvn.cmd @args flyway:validate
    if($LASTEXITCODE -ne 0) { throw 'Strict V60 post-migration validation failed.' }
    $info=& mvn.cmd @args flyway:info 2>&1
    if($LASTEXITCODE -ne 0) { throw 'Post-migration Flyway info failed.' }
    $rows=@($info | Where-Object { $_ -match '^\s*(?:\[INFO\]\s*)?\|\s*Versioned\s*\|\s*\d+\s*\|' })
    $success=@($rows | Where-Object { $_ -match '\| Success\s+\|' })
    if($rows.Count -ne 60 -or $success.Count -ne 60 -or @($rows | Where-Object { $_ -match '\| Failed\s+\||\| Pending\s+\|' }).Count -ne 0) { throw 'V60 post-migration history is not exactly 60 successes.' }
    [pscustomobject]@{Target='Development/neondb_v59';SuccessfulMigrations=60;FailedMigrations=0;PendingMigrations=0;StrictValidation='PASS';BackupSha256='90EFAEA3B74C80AA2DC1872F9D2F592D99FBB03FF9331ED7AAB6398029ADDCF9'}
  } finally { Pop-Location }
} finally {
  Remove-Item Env:FLYWAY_URL,Env:FLYWAY_USER,Env:FLYWAY_PASSWORD,Env:MAVEN_OPTS -ErrorAction SilentlyContinue
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($up)
  [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pp)
}
