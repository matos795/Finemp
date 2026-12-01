param(
    [Parameter(Mandatory = $true)]
    [string]$ConfigPath,

    [Parameter(Mandatory = $true)]
    [string]$OutputPath
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Resolve-FullPath([string]$Path) {
    return [System.IO.Path]::GetFullPath((Resolve-Path -LiteralPath $Path).Path)
}

function Get-ReferencedSecretNames([string]$PropertiesPath) {
    $names = @()
    foreach ($line in Get-Content -LiteralPath $PropertiesPath) {
        $trimmed = $line.Trim()
        if ($trimmed.Length -eq 0 -or $trimmed.StartsWith("#")) { continue }

        $separator = $trimmed.IndexOf("=")
        if ($separator -lt 1) {
            throw "Formato não suportado no connector.properties."
        }

        $key = $trimmed.Substring(0, $separator).Trim()
        $value = $trimmed.Substring($separator + 1).Trim()
        if ($key.EndsWith("-env", [System.StringComparison]::Ordinal)) {
            if ($value -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$') {
                throw "Referência de ambiente inválida no connector.properties."
            }
            $names += $value
        }
    }

    return @($names | Sort-Object -Unique)
}

function Protect-FileForCurrentAccount([string]$Path, [string]$Identity) {
    & icacls.exe $Path "/inheritance:r" "/grant:r" "${Identity}:(F)" "/grant:r" "SYSTEM:(F)" "/grant:r" "*S-1-5-32-544:(F)" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Não foi possível proteger o arquivo temporário de instalação."
    }
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A preparação segura de secrets exige Windows."
}

$config = Resolve-FullPath $ConfigPath
$output = [System.IO.Path]::GetFullPath($OutputPath)
$parent = Split-Path -Parent $output
if ([string]::IsNullOrWhiteSpace($parent)) {
    throw "Destino temporário inválido."
}
New-Item -ItemType Directory -Force -Path $parent | Out-Null

$currentIdentity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
if ([string]::IsNullOrWhiteSpace($currentIdentity)) {
    throw "Não foi possível identificar a conta Windows atual."
}

$secretNames = Get-ReferencedSecretNames $config
if ($secretNames.Count -eq 0) {
    throw "Nenhuma referência FINEMP_CONNECTOR_* foi encontrada na configuração."
}

$sealedSecrets = @{}
foreach ($name in $secretNames) {
    $value = [Environment]::GetEnvironmentVariable($name, "Process")
    if ([string]::IsNullOrEmpty($value)) {
        throw "Há secrets locais ausentes no processo do Connector Manager."
    }
    $sealedSecrets[$name] = ConvertTo-SecureString $value -AsPlainText -Force
}

# O Java cria o arquivo temporário vazio. Restrinja a ACL antes de gravar
# qualquer SecureString e reaplique depois para manter a fronteira explícita.
Protect-FileForCurrentAccount $output $currentIdentity
$sealedSecrets | Export-Clixml -LiteralPath $output -Force
Protect-FileForCurrentAccount $output $currentIdentity
Write-Host "Secrets locais preparados com DPAPI para a instalação elevada."
