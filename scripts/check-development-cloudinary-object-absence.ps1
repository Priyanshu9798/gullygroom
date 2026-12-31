param([Parameter(Mandatory)][string]$AssetIds)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$ids=@($AssetIds.Split(','))
if($ids.Count -lt 1 -or $ids.Count -gt 10 -or @($ids|Where-Object {$_ -notmatch '^[0-9a-f-]{36}$'}).Count){throw 'One to ten exact synthetic IDs required.'}
$vault=Import-Clixml -LiteralPath (Join-Path $env:LOCALAPPDATA 'GullyGroom\phase07-secrets.clixml')
function Reveal([string]$name){
  $ptr=[Runtime.InteropServices.Marshal]::SecureStringToBSTR($vault[$name])
  try{[Runtime.InteropServices.Marshal]::PtrToStringBSTR($ptr)}finally{[Runtime.InteropServices.Marshal]::ZeroFreeBSTR($ptr)}
}
$cloud=Reveal 'MEDIA_CLOUD';$key=Reveal 'MEDIA_API_KEY';$secret=Reveal 'MEDIA_API_SECRET'
if($cloud -notmatch '^[A-Za-z0-9_-]{1,64}$'){throw 'Development Cloudinary cloud guard failed.'}
$basic=[Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($key+':'+$secret))
try{
  foreach($id in $ids){
    $uri="https://api.cloudinary.com/v1_1/$cloud/resources/image/authenticated/gg_$id"
    $response=Invoke-WebRequest -Uri $uri -Headers @{Authorization='Basic '+$basic} -TimeoutSec 15 -SkipHttpErrorCheck
    $code=[int]$response.StatusCode
    if($code -notin @(200,404)){throw "Cloudinary exact object query returned HTTP $code"}
    [pscustomobject]@{assetId=$id;cloudinaryHttp=$code;absent=($code -eq 404)}|ConvertTo-Json -Compress
  }
}finally{$basic=$null;$key=$null;$secret=$null}
