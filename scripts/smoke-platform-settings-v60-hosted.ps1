Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$fixtures=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\be8-v59-hosted-fixtures.clixml')
$base='https://admin-gullygroom.anonymouschat.online/api/v1'
$results=@()
foreach($role in @('admin','customer_a')) {
  $fixture=$fixtures[$role]
  $session=New-Object Microsoft.PowerShell.Commands.WebRequestSession
  $csrf=$null
  for($attempt=1;$attempt -le 5;$attempt++) {
    try { $csrf=Invoke-RestMethod -Uri "$base/auth/csrf" -WebSession $session -TimeoutSec 25; break }
    catch {
      $code=if($_.Exception.Response){[int]$_.Exception.Response.StatusCode}else{0}
      if($code -notin @(502,503,504) -or $attempt -eq 5){throw}
      Start-Sleep -Seconds ([Math]::Min(2*$attempt,8))
    }
  }
  $secret=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($fixture['password'])
  try { $password=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($secret) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($secret) }
  try {
    $body=@{identifier=$fixture['email'];password=$password}|ConvertTo-Json -Compress
    $login=Invoke-RestMethod -Uri "$base/auth/login" -Method Post -ContentType 'application/json' -Headers @{$csrf.headerName=$csrf.token} -Body $body -WebSession $session -TimeoutSec 25
  } finally { $password=$null; $body=$null }
  $jwtPart=$login.accessToken.Split('.')[1].Replace('-','+').Replace('_','/')
  $jwtPart=$jwtPart.PadRight($jwtPart.Length + ((4-$jwtPart.Length%4)%4),'=')
  $claims=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($jwtPart))|ConvertFrom-Json
  $status=0; $booking=$null
  try {
    $response=Invoke-WebRequest -Uri "$base/admin/platform-settings" -Headers @{Authorization="Bearer $($login.accessToken)";Accept='application/json'} -WebSession $session -TimeoutSec 25
    $status=[int]$response.StatusCode
    if($status -eq 200) { $booking=$response.Content|ConvertFrom-Json }
  } catch { if($_.Exception.Response) { $status=[int]$_.Exception.Response.StatusCode } else { throw } }
  $mfaClaim=$claims.PSObject.Properties['mfa_verified']
  $results+=@{role=$role;login='passed';mfaVerified=($null -ne $mfaClaim -and $mfaClaim.Value -eq $true);platformSettingsStatus=$status;revision=$(if($booking){$booking.revision}else{$null});paymentMinutes=$(if($booking){$booking.paymentMinutes}else{$null});approvalMinutes=$(if($booking){$booking.approvalMinutes}else{$null})}
  $login=$null
}
$results|ConvertTo-Json -Depth 4
