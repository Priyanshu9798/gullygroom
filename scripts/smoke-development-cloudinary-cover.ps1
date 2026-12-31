# Synthetic Development owner cover, signed delivery and cleanup. No secret output.
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$fixtures=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\be8-v59-hosted-fixtures.clixml')
$base='https://gullygroom.anonymouschat.online/api/v1'
function Login([string]$role){
  $f=$fixtures[$role];$session=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
  $csrf=Invoke-RestMethod -Uri "$base/auth/csrf" -WebSession $session -TimeoutSec 30
  $ptr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($f.password)
  try{$password=[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)}
  try{$body=@{identifier=$f.email;password=$password}|ConvertTo-Json -Compress;$login=Invoke-RestMethod -Uri "$base/auth/login" -Method Post -ContentType 'application/json' -Headers @{$csrf.headerName=$csrf.token} -Body $body -WebSession $session -TimeoutSec 30}
  finally{$password=$null;$body=$null}
  return @{session=$session;csrf=$csrf;token=$login.accessToken}
}
function Request([string]$method,[string]$path,$identity,$body=$null,[string]$type='application/json'){
  $headers=@{Authorization="Bearer $($identity.token)";Accept='application/json'}
  if($method -in @('POST','DELETE')){$headers[$identity.csrf.headerName]=$identity.csrf.token}
  $p=@{Uri="$base$path";Method=$method;Headers=$headers;WebSession=$identity.session;TimeoutSec=35;SkipHttpErrorCheck=$true}
  if($null -ne $body){$p.Body=$body;$p.ContentType=$type}
  return Invoke-WebRequest @p
}
$owner=Login 'owner_a';$customer=Login 'customer_a';$asset=$null
try{
  $shops=Request 'GET' '/owner/shops' $owner
  if($shops.StatusCode -ne 200){throw "Owned shop list HTTP $($shops.StatusCode)"}
  $owned=@($shops.Content|ConvertFrom-Json)
  if($owned.Count -ne 1 -or [long]$owned[0].id -le 0){throw 'Expected one synthetic owner shop; no mutation performed'}
  $shop=[long]$owned[0].id
  $list=Request 'GET' "/media?kind=COVER&shop=$shop&target=$shop" $owner
  if($list.StatusCode -ne 200){throw "Owner cover list HTTP $($list.StatusCode)"}
  $existing=$list.Content|ConvertFrom-Json
  if(@($existing.items).Count -ne 0){throw 'Existing cover found; no synthetic cover replacement attempted'}
  $denied=Request 'GET' "/media?kind=COVER&shop=$shop&target=$shop" $customer
  if($denied.StatusCode -ne 403){throw "Customer owner-media read expected 403, got $($denied.StatusCode)"}
  Add-Type -AssemblyName System.Drawing
  $stream=[IO.MemoryStream]::new();$bitmap=[Drawing.Bitmap]::new(320,192)
  try{$g=[Drawing.Graphics]::FromImage($bitmap);try{$g.Clear([Drawing.Color]::FromArgb(19,122,94))}finally{$g.Dispose()};$bitmap.Save($stream,[Drawing.Imaging.ImageFormat]::Jpeg);$image=$stream.ToArray()}
  finally{$bitmap.Dispose();$stream.Dispose()}
  $body=@{kind='COVER';shop=$shop;target=$shop;bytes=$image.Length;format='jpg'}|ConvertTo-Json -Compress
  $start=Request 'POST' '/media' $owner $body
  if($start.StatusCode -ne 200){throw "Cover reservation HTTP $($start.StatusCode)"}
  $asset=[string](($start.Content|ConvertFrom-Json).id)
  if($asset -notmatch '^[0-9a-f-]{36}$'){throw 'Invalid cover asset ID'}
  $finish=Request 'POST' "/media/$asset/finish" $owner $image 'application/octet-stream'
  if($finish.StatusCode -ne 200){throw "Cover finalize HTTP $($finish.StatusCode)"}
  $item=$finish.Content|ConvertFrom-Json
  $urls=@($item.sources.PSObject.Properties.Value|Where-Object {$_ -match '^https://res.cloudinary.com/'})
  if($urls.Count -lt 1 -or @($urls|Where-Object {$_ -notmatch '/authenticated/s--'}).Count){throw 'Signed cover URLs missing or unsafe'}
  $signed=Invoke-WebRequest -Uri $urls[0] -TimeoutSec 20 -SkipHttpErrorCheck
  if($signed.StatusCode -ne 200 -or $signed.Headers['Content-Type'] -notmatch 'image/'){throw "Signed cover delivery HTTP $($signed.StatusCode)"}
  $uri=[uri]$urls[0];$unsigned=$uri.AbsoluteUri -replace '/s--[^/]+--/','/'
  $blocked=Invoke-WebRequest -Uri $unsigned -TimeoutSec 20 -SkipHttpErrorCheck
  if($blocked.StatusCode -eq 200){throw 'Unsigned cover delivered publicly'}
  [pscustomobject]@{result='PASS';ownerList=200;customerDenied=403;reservation=200;finish=200;signedDelivery=[int]$signed.StatusCode;unsignedDelivery=[int]$blocked.StatusCode;assetId=$asset;shopId=$shop}|ConvertTo-Json -Compress
}finally{
  if($asset){try{$r=Request 'DELETE' "/media/$asset" $owner;[pscustomobject]@{assetId=$asset;cleanupHttp=[int]$r.StatusCode}|ConvertTo-Json -Compress}catch{[pscustomobject]@{assetId=$asset;cleanup='request-failed'}|ConvertTo-Json -Compress}}
}
