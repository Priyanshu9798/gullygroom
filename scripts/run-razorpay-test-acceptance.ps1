# Phase 07 hosted Development acceptance harness. Safe default is dry-run.
[CmdletBinding()]
param([switch]$Execute,[switch]$DryRun)
$ErrorActionPreference='Stop'
$BackendUrl='https://gullygroom-backend-50048924081.development.catalystappsail.in'
$RunId='gg-phase07-'+([guid]::NewGuid().ToString('N').Substring(0,12))
if($Execute -and $DryRun){throw 'Choose -Execute or -DryRun, not both.'}; if(-not $Execute){$DryRun=$true}
function Result([string]$Name,[ValidateSet('PASS','FAIL','BLOCKED','NOT APPLICABLE')][string]$State,[string]$Evidence){[pscustomobject]@{runId=$RunId;test=$Name;result=$State;evidence=$Evidence}|ConvertTo-Json -Compress|Write-Output}
function Status([string]$Uri,[hashtable]$Headers=@{}){try{$r=Invoke-WebRequest $Uri -Headers $Headers -UseBasicParsing -TimeoutSec 30;return $r.StatusCode}catch{if($_.Exception.Response){return [int]$_.Exception.Response.StatusCode};return 0}}
Write-Host "Phase 07 Development acceptance run=$RunId dryRun=$DryRun"
if($BackendUrl -notmatch '\.development\.catalystappsail\.in$'){throw 'Safety abort: non-Development target.'}; Result 'Development target' PASS 'Approved Development AppSail hostname verified.'
$ready=Status "$BackendUrl/actuator/health/readiness"; if($ready -eq 200){Result 'Backend readiness' PASS 'HTTP 200'}else{Result 'Backend readiness' BLOCKED "HTTP $ready";exit 2}
$vault=Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml';$key=$null
if(Test-Path $vault){$s=Import-Clixml $vault;if($s.RAZORPAY_KEY_ID){if($s.RAZORPAY_KEY_ID -is [securestring]){$b=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($s.RAZORPAY_KEY_ID);try{$key=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($b)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($b)}}else{$key=[string]$s.RAZORPAY_KEY_ID}}}
if($key -and $key -like 'rzp_test_*'){Result 'Razorpay Test Mode key' PASS 'Prefix rzp_test_* verified.'}else{Result 'Razorpay Test Mode key' BLOCKED 'Protected Test Mode key unavailable or invalid.';exit 3};$key=$null
foreach($origin in @('https://gullygroom.anonymouschat.online','https://admin-gullygroom.anonymouschat.online')){$h=@{Origin=$origin;'Access-Control-Request-Method'='GET';'Access-Control-Request-Headers'='Authorization,Content-Type,X-XSRF-TOKEN'};$code=Status "$BackendUrl/api/v1/status" $h;if($code -eq 200){Result "Preflight $origin" PASS 'Preflight reached backend; same-origin proxy remains authoritative.'}else{Result "Preflight $origin" BLOCKED "HTTP $code"}}
Result 'Synthetic fixture identification' BLOCKED 'No hosted fixture IDs are hardcoded; operator must approve isolated fixtures.'
Result 'Administrator MFA challenge' BLOCKED 'Requires operator TOTP interaction; this harness never accepts OTPs.'
Result 'Payment/refund/settlement/dispute mutations' 'NOT APPLICABLE' "dryRun=$DryRun; no financial mutation executed. Local OperationsTest evidence is separate."
Write-Host 'Consolidated operator approval is required before any synthetic fixture or Test Mode financial mutation.'
