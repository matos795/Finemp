param(
    [Parameter(Mandatory = $true)]
    [string]$SecretName,

    [Parameter(Mandatory = $true)]
    [string]$OutputPath
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "O staging seguro de secrets do FINEMP Connector exige Windows."
}

if ($SecretName -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$') {
    throw "Referência de secret inválida."
}

$target = [System.IO.Path]::GetFullPath($OutputPath)
$parent = Split-Path -Parent $target
if ([string]::IsNullOrWhiteSpace($parent) -or -not (Test-Path -LiteralPath $parent -PathType Container)) {
    throw "Diretório temporário inválido."
}

$currentIdentity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
if ([string]::IsNullOrWhiteSpace($currentIdentity)) {
    throw "Não foi possível identificar a conta Windows atual."
}

$value = [Environment]::GetEnvironmentVariable($SecretName, "Process")
if ([string]::IsNullOrEmpty($value) -or $value -notmatch '^[A-Za-z0-9_-]{43}$') {
    throw "A credencial do Connector não está disponível para staging."
}

$secure = ConvertTo-SecureString $value -AsPlainText -Force
$value = $null

$sealed = @{}
$sealed[$SecretName] = $secure
$sealed | Export-Clixml -LiteralPath $target -Force

& icacls.exe $target "/inheritance:r" "/grant:r" "${currentIdentity}:(F)" "/grant:r" "SYSTEM:(F)" "/grant:r" "*S-1-5-32-544:(F)" | Out-Null
if ($LASTEXITCODE -ne 0) {
    Remove-Item -LiteralPath $target -Force -ErrorAction SilentlyContinue
    throw "Não foi possível proteger o pacote temporário de secrets."
}

Write-Host "Secret temporário protegido para atualização local."
