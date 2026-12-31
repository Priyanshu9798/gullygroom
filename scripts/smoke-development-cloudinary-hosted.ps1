# Synthetic Development-only avatar acceptance. Never prints credentials, tokens or image bytes.
param([ValidateSet('customer_a','customer_b')][string]$Owner='customer_a',[switch]$ConcurrentUploadOnly)
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$fixtures = Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\be8-v59-hosted-fixtures.clixml')
$base = 'https://gullygroom.anonymouschat.online/api/v1'
function Login([string]$role) {
  $fixture = $fixtures[$role]
  $session = [Microsoft.PowerShell.Commands.WebRequestSession]::new()
  $csrf = Invoke-RestMethod -Uri "$base/auth/csrf" -WebSession $session -TimeoutSec 30
  $ptr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($fixture.password)
  try { $password = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr) }
  finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr) }
  try {
    $body = @{identifier=$fixture.email;password=$password} | ConvertTo-Json -Compress
    $login = Invoke-RestMethod -Uri "$base/auth/login" -Method Post -ContentType 'application/json' -Headers @{$csrf.headerName=$csrf.token} -Body $body -WebSession $session -TimeoutSec 30
  } finally { $password=$null; $body=$null }
  $part=$login.accessToken.Split('.')[1].Replace('-','+').Replace('_','/')
  $part=$part.PadRight($part.Length+((4-$part.Length%4)%4),'=')
  $claims=[Text.Encoding]::UTF8.GetString([Convert]::FromBase64String($part))|ConvertFrom-Json
  return @{session=$session;csrf=$csrf;token=$login.accessToken;id=[long]$claims.sub}
}
function Request([string]$method,[string]$path,$identity,$body=$null,[string]$type='application/json') {
  $headers=@{Authorization="Bearer $($identity.token)";Accept='application/json'}
  if($path -match '/avatar$'){$headers.Accept='image/jpeg'}
  if($method -in @('POST','PUT','DELETE')) {$headers[$identity.csrf.headerName]=$identity.csrf.token}
  $params=@{Uri="$base$path";Method=$method;Headers=$headers;WebSession=$identity.session;TimeoutSec=35;SkipHttpErrorCheck=$true}
  if($null -ne $body){$params.Body=$body;$params.ContentType=$type}
  return Invoke-WebRequest @params
}
$other=if($Owner -eq 'customer_a'){'customer_b'}else{'customer_a'}
$a=Login $Owner; $b=if($ConcurrentUploadOnly){$null}else{Login $other}; $asset=$null; $cleanup='not-needed'
try {
  $listing=Request 'GET' "/media?kind=AVATAR&target=$($a.id)" $a
  if($listing.StatusCode -ne 200){throw "Own media list HTTP $($listing.StatusCode)"}
  $library=$listing.Content|ConvertFrom-Json
  if(-not $library.enabled -or -not $library.deliveryEnabled){throw 'Hosted media flags are not active'}
  if(-not $ConcurrentUploadOnly){
    $cross=Request 'GET' "/media?kind=AVATAR&target=$($a.id)" $b
    if($cross.StatusCode -ne 403){throw "Cross-account media list expected 403, got $($cross.StatusCode)"}
  }
  Add-Type -AssemblyName System.Drawing
  $stream=[IO.MemoryStream]::new(); $bitmap=[Drawing.Bitmap]::new(192,192)
  try {
    $graphics=[Drawing.Graphics]::FromImage($bitmap)
    try {$graphics.Clear([Drawing.Color]::FromArgb(24,113,161))}
    finally {$graphics.Dispose()}
    $bitmap.Save($stream,[Drawing.Imaging.ImageFormat]::Jpeg)
    $image=$stream.ToArray()
  } finally {$bitmap.Dispose();$stream.Dispose()}
  $request=@{kind='AVATAR';target=$a.id;bytes=$image.Length;format='jpg'}|ConvertTo-Json -Compress
  $start=Request 'POST' '/media' $a $request
  if($start.StatusCode -ne 200){throw "Media reservation HTTP $($start.StatusCode)"}
  $ticket=$start.Content|ConvertFrom-Json
  $asset=[string]$ticket.id
  if($asset -notmatch '^[0-9a-f-]{36}$'){throw 'Media reservation returned invalid ID'}
  if(-not $ConcurrentUploadOnly){
    $foreign=Request 'DELETE' "/media/$asset" $b
    if($foreign.StatusCode -ne 404){throw "Cross-account delete expected concealed 404, got $($foreign.StatusCode)"}
  }
  $finish=Request 'POST' "/media/$asset/finish" $a $image 'application/octet-stream'
  if($finish.StatusCode -ne 200){throw "Media finalize HTTP $($finish.StatusCode)"}
  $item=$finish.Content|ConvertFrom-Json
  if($item.id -ne $asset -or $item.width -le 0 -or $item.height -le 0){throw 'Finalized media response invalid'}
  $avatar=Request 'GET' "/media/$asset/avatar" $a
  if($avatar.StatusCode -ne 200 -or $avatar.Headers['Content-Type'] -notmatch 'image/jpeg'){throw "Private avatar retrieval HTTP $($avatar.StatusCode)"}
  if(-not $ConcurrentUploadOnly){
    $foreignAvatar=Request 'GET' "/media/$asset/avatar" $b
    if($foreignAvatar.StatusCode -ne 404){throw "Cross-account avatar expected concealed 404, got $($foreignAvatar.StatusCode)"}
  }
  [pscustomobject]@{result='PASS';owner=$Owner;ownerList=200;crossList=$(if($ConcurrentUploadOnly){$null}else{403});reservation=200;crossDelete=$(if($ConcurrentUploadOnly){$null}else{404});finish=200;avatar=200;crossAvatar=$(if($ConcurrentUploadOnly){$null}else{404});assetId=$asset;bytes=$image.Length}|ConvertTo-Json -Compress
} finally {
  if($asset){
    try {$deleted=Request 'DELETE' "/media/$asset" $a; $cleanup=[string]$deleted.StatusCode}
    catch {$cleanup='request-failed'}
    [pscustomobject]@{assetId=$asset;cleanupHttp=$cleanup}|ConvertTo-Json -Compress
  }
}
