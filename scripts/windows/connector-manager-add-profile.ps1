param(
    [Parameter(Mandatory = $true)]
    [string]$RuntimeRoot,

    [Parameter(Mandatory = $true)]
    [string]$ConfigPath,

    [Parameter(Mandatory = $true)]
    [string]$SealedSecretPath,

    [string]$TaskName = "FINEMP Connector"
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Resolve-FullPath([string]$Path) {
    return [System.IO.Path]::GetFullPath((Resolve-Path -LiteralPath $Path).Path)
}

function Protect-FileForCurrentAccount([string]$Path, [string]$Identity) {
    & icacls.exe $Path "/inheritance:r" "/grant:r" "${Identity}:(F)" "/grant:r" "SYSTEM:(F)" "/grant:r" "*S-1-5-32-544:(F)" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Não foi possível proteger arquivo local do Connector."
    }
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A alteração de perfis do FINEMP Connector exige Windows."
}

$root = Resolve-FullPath $RuntimeRoot
$config = Resolve-FullPath $ConfigPath
$stagedPath = Resolve-FullPath $SealedSecretPath

$runtimeConfigPath = Join-Path $root "connector-windows-runtime.json"
$runtimePropertiesPath = Join-Path $root "connector.properties"
$secretPath = Join-Path $root "connector-secrets.clixml"
$runnerPath = Join-Path $root "connector-windows-run.ps1"

foreach ($required in @($runtimeConfigPath, $runtimePropertiesPath, $secretPath, $runnerPath)) {
    if (-not (Test-Path -LiteralPath $required -PathType Leaf)) {
        throw "Runtime instalado do Connector está incompleto."
    }
}

$currentIdentity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
if ([string]::IsNullOrWhiteSpace($currentIdentity)) {
    throw "Não foi possível identificar a conta Windows atual."
}

$existingSecrets = Import-Clixml -LiteralPath $secretPath
$stagedSecrets = Import-Clixml -LiteralPath $stagedPath
if ($null -eq $existingSecrets -or $null -eq $stagedSecrets -or $stagedSecrets.Count -ne 1) {
    throw "Pacote de secrets inválido."
}

$mergedSecrets = @{}
foreach ($key in $existingSecrets.Keys) {
    if ($existingSecrets[$key] -isnot [System.Security.SecureString]) {
        throw "Cofre local de secrets inválido."
    }
    $mergedSecrets[$key] = $existingSecrets[$key]
}
foreach ($key in $stagedSecrets.Keys) {
    if ($key -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$' -or
        $stagedSecrets[$key] -isnot [System.Security.SecureString]) {
        throw "Novo secret do Connector é inválido."
    }
    if ($mergedSecrets.ContainsKey($key)) {
        throw "A referência de secret já existe no Connector."
    }
    $mergedSecrets[$key] = $stagedSecrets[$key]
}

$backupRoot = Join-Path $root ("profile-backup-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $backupRoot | Out-Null
$backupProperties = Join-Path $backupRoot "connector.properties"
$backupSecrets = Join-Path $backupRoot "connector-secrets.clixml"
Copy-Item -LiteralPath $runtimePropertiesPath -Destination $backupProperties
Copy-Item -LiteralPath $secretPath -Destination $backupSecrets

$tempProperties = Join-Path $root ("connector.properties." + [Guid]::NewGuid().ToString("N") + ".tmp")
$tempSecrets = Join-Path $root ("connector-secrets." + [Guid]::NewGuid().ToString("N") + ".tmp")

$wasRunning = $false
try {
    Copy-Item -LiteralPath $config -Destination $tempProperties
    $mergedSecrets | Export-Clixml -LiteralPath $tempSecrets -Force
    Protect-FileForCurrentAccount $tempProperties $currentIdentity
    Protect-FileForCurrentAccount $tempSecrets $currentIdentity

    $task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
    $wasRunning = $task.State -eq "Running"
    if ($wasRunning) {
        Stop-ScheduledTask -TaskName $TaskName
        for ($attempt = 0; $attempt -lt 30; $attempt++) {
            Start-Sleep -Milliseconds 500
            $task = Get-ScheduledTask -TaskName $TaskName
            if ($task.State -ne "Running") { break }
        }
        if ($task.State -eq "Running") {
            throw "O runtime atual do Connector não encerrou com segurança."
        }
    }

    Move-Item -LiteralPath $tempProperties -Destination $runtimePropertiesPath -Force
    Move-Item -LiteralPath $tempSecrets -Destination $secretPath -Force
    Protect-FileForCurrentAccount $runtimePropertiesPath $currentIdentity
    Protect-FileForCurrentAccount $secretPath $currentIdentity

    & powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File $runnerPath -RuntimeConfigPath $runtimeConfigPath -ValidateOnly | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "A configuração ampliada do Connector foi recusada."
    }

    Start-ScheduledTask -TaskName $TaskName
    Start-Sleep -Seconds 2
    $task = Get-ScheduledTask -TaskName $TaskName
    if ($task.State -ne "Running") {
        throw "O Connector não voltou a executar após adicionar a empresa."
    }

    Remove-Item -LiteralPath $backupRoot -Recurse -Force
    Write-Host "Nova empresa adicionada ao FINEMP Connector."
}
catch {
    Copy-Item -LiteralPath $backupProperties -Destination $runtimePropertiesPath -Force
    Copy-Item -LiteralPath $backupSecrets -Destination $secretPath -Force
    Protect-FileForCurrentAccount $runtimePropertiesPath $currentIdentity
    Protect-FileForCurrentAccount $secretPath $currentIdentity
    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
    }
    throw
}
finally {
    Remove-Item -LiteralPath $tempProperties -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $tempSecrets -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $backupRoot -Recurse -Force -ErrorAction SilentlyContinue
}
