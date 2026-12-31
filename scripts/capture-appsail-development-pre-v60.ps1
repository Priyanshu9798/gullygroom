param([ValidateSet('pre-v60','pre-variable-cleanup')][string]$Label='pre-v60')
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$nodeScript = @'
const base = 'C:/Users/priya/AppData/Roaming/npm/node_modules/zcatalyst-cli/lib/';
const store = require(base + 'util_modules/config-store.js').default;
const dc = require(base + 'util_modules/dc.js').getActiveDC();
require(base + 'authentication/credential.js').default.initToken(store.get(dc + '.credential'), false);
const AppSail = require(base + 'endpoints/lib/appsail.js').default;
new AppSail('75931000000070001', {env:'Development'}).getAllAppsails().then(items => {
  const service = items.find(item => item.name === 'gullygroom-backend');
  if (!service || service.id !== '75931000000070031') throw Error('Expected Development service not found');
  process.stdout.write(JSON.stringify({capturedAt:new Date().toISOString(), projectId:'75931000000070001', environment:'Development', service}));
}).catch(error => { console.error('Capture failed:', error.code || error.message); process.exitCode = 1; });
'@

$raw = & node -e $nodeScript
if ($LASTEXITCODE -ne 0 -or -not $raw) { throw 'Read-only Catalyst configuration capture failed' }
$json = $raw | ConvertFrom-Json
if ($json.service.id -ne '75931000000070031' -or $json.service.name -ne 'gullygroom-backend') { throw 'Unexpected AppSail identity' }
$targetDirectory = Join-Path $env:LOCALAPPDATA 'GullyGroom\backups'
New-Item -ItemType Directory -Path $targetDirectory -Force | Out-Null
$path = Join-Path $targetDirectory ('appsail-development-' + $Label + '-' + [DateTime]::UtcNow.ToString('yyyyMMddTHHmmssZ') + '.dpapi.txt')
if (Test-Path -LiteralPath $path) { throw 'Protected configuration snapshot already exists; refusing overwrite' }
$cipher = ConvertTo-SecureString -String $raw -AsPlainText -Force | ConvertFrom-SecureString
[System.IO.File]::WriteAllText($path, $cipher, [System.Text.Encoding]::UTF8)
$restored = [System.Net.NetworkCredential]::new('', (ConvertTo-SecureString -String ([System.IO.File]::ReadAllText($path)))).Password
if ($restored -cne $raw) { throw 'Protected configuration round trip failed' }
Write-Output "Protected AppSail Development configuration saved and verified: $path"
Write-Output "Service ID: $($json.service.id); deployment ID: $($json.service.deployment.deployment_id); environment: Development"
