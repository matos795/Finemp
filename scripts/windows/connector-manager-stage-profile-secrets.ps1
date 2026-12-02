param(
    [Parameter(Mandatory = $true)]
    [string]$SecretNamesCsv,

    [Parameter(Mandatory = $true)]
    [string]$OutputPath
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "O staging seguro de secrets do FINEMP Connector exige Windows."
}

$names = @($SecretNamesCsv.Split(",") | ForEach-Object { $_.Trim() } | Where-Object { $_ })
if ($names.Count -lt 1 -or $names.Count -gt 8 -or (@($names | Sort-Object -Unique)).Count -ne $names.Count) {
    throw "Referências de secret inválidas."
}
foreach ($name in $names) {
    if ($name -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$') {
        throw "Referência de secret inválida."
    }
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

$sealed = @{}
foreach ($name in $names) {
    $value = [Environment]::GetEnvironmentVariable($name, "Process")
    if ([string]::IsNullOrEmpty($value) -or $value.Length -gt 4096) {
        throw "Secret local indisponível para staging."
    }
    if ($value.ToCharArray() | Where-Object { [int]$_ -lt 32 -or [int]$_ -eq 127 }) {
        throw "Secret local inválido para staging."
    }
    $sealed[$name] = ConvertTo-SecureString $value -AsPlainText -Force
    $value = $null
}

$sealed | Export-Clixml -LiteralPath $target -Force

& icacls.exe $target "/inheritance:r" "/grant:r" "${currentIdentity}:(F)" "/grant:r" "SYSTEM:(F)" "/grant:r" "*S-1-5-32-544:(F)" | Out-Null
if ($LASTEXITCODE -ne 0) {
    Remove-Item -LiteralPath $target -Force -ErrorAction SilentlyContinue
    throw "Não foi possível proteger o pacote temporário de secrets."
}

Write-Host "Secrets temporários protegidos para atualização local."
