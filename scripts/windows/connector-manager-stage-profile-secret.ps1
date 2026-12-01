param(
    [Parameter(Mandatory = $true)]
    [ValidatePattern('^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$')]
    [string]$SecretName,

    [Parameter(Mandatory = $true)]
    [string]$OutputPath
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Protect-FileForCurrentAccount([string]$Path, [string]$Identity) {
    & icacls.exe $Path "/inheritance:r" "/grant:r" "${Identity}:(F)" "/grant:r" "SYSTEM:(F)" "/grant:r" "*S-1-5-32-544:(F)" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Não foi possível proteger o pacote temporário de secrets."
    }
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A preparação segura de secrets exige Windows."
}

$value = [Environment]::GetEnvironmentVariable($SecretName, "Process")
if ([string]::IsNullOrEmpty($value)) {
    throw "A credencial local do Connector não foi informada ao processo."
}

$output = [System.IO.Path]::GetFullPath($OutputPath)
$parent = Split-Path -Parent $output
New-Item -ItemType Directory -Force -Path $parent | Out-Null

$currentIdentity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
if ([string]::IsNullOrWhiteSpace($currentIdentity)) {
    throw "Não foi possível identificar a conta Windows atual."
}

$sealed = @{}
$sealed[$SecretName] = ConvertTo-SecureString $value -AsPlainText -Force
Protect-FileForCurrentAccount $output $currentIdentity
$sealed | Export-Clixml -LiteralPath $output -Force
Protect-FileForCurrentAccount $output $currentIdentity
Write-Host "Credencial do Connector preparada com DPAPI."
