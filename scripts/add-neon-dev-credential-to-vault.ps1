# Operator-run interactive helper. Never accepts a password argument or prints it.
$ErrorActionPreference = "Stop"
$vaultPath = Join-Path $env:LOCALAPPDATA "GullyGroom\phase07-secrets.clixml"
$vault = Import-Clixml -LiteralPath $vaultPath
if (-not ($vault -is [System.Collections.IDictionary])) {
    throw "Expected a protected dictionary vault."
}
$credential = Get-Credential -UserName "neondb_owner" -Message "Enter the rotated Neon Development credential"
if ($null -eq $credential -or $credential.UserName -ne "neondb_owner") {
    throw "Credential entry cancelled or unexpected username."
}
$vault["NEON_DEV_USERNAME"] = ConvertTo-SecureString $credential.UserName -AsPlainText -Force
$vault["NEON_DEV_PASSWORD"] = $credential.Password
$vault | Export-Clixml -LiteralPath $vaultPath -Force
Write-Output "Protected Neon Development credential entries saved for the current Windows user."
