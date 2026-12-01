param(
    [Parameter(Mandatory = $true)]
    [string]$ConnectorJarPath,

    [string]$TaskName = "FINEMP Connector",

    [string]$RuntimeRoot = "$env:ProgramData\FINEMP\Connector"
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Resolve-FullPath([string]$Path) {
    return [System.IO.Path]::GetFullPath((Resolve-Path -LiteralPath $Path).Path)
}

function Set-ProcessSecret([string]$Name, [Security.SecureString]$Secret) {
    $bstr = [IntPtr]::Zero
    try {
        $bstr = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secret)
        $value = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($bstr)
        [Environment]::SetEnvironmentVariable($Name, $value, "Process")
        $value = $null
    } finally {
        if ($bstr -ne [IntPtr]::Zero) {
            [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($bstr)
        }
    }
}

function Clear-ProcessSecrets([string[]]$Names) {
    foreach ($name in $Names) {
        [Environment]::SetEnvironmentVariable($name, $null, "Process")
    }
}

function Wait-TaskNotRunning([string]$Name) {
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        Start-Sleep -Milliseconds 500
        $task = Get-ScheduledTask -TaskName $Name -ErrorAction SilentlyContinue
        if ($null -eq $task -or $task.State -ne "Running") { return }
    }
    throw "O runtime atual do FINEMP Connector não encerrou com segurança."
}

function Wait-TaskRunning([string]$Name) {
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        Start-Sleep -Milliseconds 500
        $task = Get-ScheduledTask -TaskName $Name -ErrorAction SilentlyContinue
        if ($null -ne $task -and $task.State -eq "Running") { return }
    }
    throw "O FINEMP Connector não voltou a executar após a atualização."
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A atualização automática do FINEMP Connector exige Windows."
}

$newJar = Resolve-FullPath $ConnectorJarPath
$runtimeConfigPath = Join-Path $RuntimeRoot "connector-windows-runtime.json"
if (-not (Test-Path -LiteralPath $runtimeConfigPath -PathType Leaf)) {
    throw "Runtime do FINEMP Connector não encontrado."
}

$runtime = Get-Content -LiteralPath $runtimeConfigPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ([string]::IsNullOrWhiteSpace($runtime.javaExePath) -or
    [string]::IsNullOrWhiteSpace($runtime.connectorJarPath) -or
    [string]::IsNullOrWhiteSpace($runtime.connectorPropertiesPath) -or
    [string]::IsNullOrWhiteSpace($runtime.secretsPath)) {
    throw "Configuração local do runtime inválida."
}

$java = Resolve-FullPath $runtime.javaExePath
$currentJar = [System.IO.Path]::GetFullPath($runtime.connectorJarPath)
$config = Resolve-FullPath $runtime.connectorPropertiesPath
$secretsPath = Resolve-FullPath $runtime.secretsPath

if (-not (Test-Path -LiteralPath $currentJar -PathType Leaf)) {
    throw "JAR atual do Connector não encontrado."
}

$shaFile = "$newJar.sha256"
if (Test-Path -LiteralPath $shaFile -PathType Leaf) {
    $expected = [regex]::Match((Get-Content -LiteralPath $shaFile -Raw), '[A-Fa-f0-9]{64}').Value
    if ([string]::IsNullOrWhiteSpace($expected)) {
        throw "Arquivo SHA-256 inválido."
    }
    $actual = (Get-FileHash -LiteralPath $newJar -Algorithm SHA256).Hash
    if (-not [string]::Equals($expected, $actual, [System.StringComparison]::OrdinalIgnoreCase)) {
        throw "SHA-256 do Connector JAR não confere."
    }
}

$javaProbe = (& $java -version 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0 -or $javaProbe -notmatch 'version "21(?:\.|")') {
    throw "O runtime instalado não aponta para Java 21."
}

$secretNames = @()
try {
    $secrets = Import-Clixml -LiteralPath $secretsPath
    $secretNames = @($secrets.Keys)
    foreach ($name in $secretNames) {
        if ($name -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}
$backup = "$currentJar.previous"
$wasRunning = $false
$task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
if ($task.State -eq "Running") {
    $wasRunning = $true
    Stop-ScheduledTask -TaskName $TaskName
    Wait-TaskNotRunning $TaskName
}

try {
    Copy-Item -LiteralPath $currentJar -Destination $backup -Force
    Copy-Item -LiteralPath $newJar -Destination $currentJar -Force

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskRunning $TaskName
        Start-Sleep -Seconds 2
        $stabilizedTask = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
        if ($stabilizedTask.State -ne "Running") {
            throw "O FINEMP Connector iniciou, mas não permaneceu em execução."
        }
    }

    Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
    Write-Host "FINEMP Connector atualizado com sucesso."
} catch {
    if (Test-Path -LiteralPath $backup -PathType Leaf) {
        Copy-Item -LiteralPath $backup -Destination $currentJar -Force
    }

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
    }

    Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
    throw "A atualização falhou e o JAR anterior foi restaurado."
}
 -or
            $secrets[$name] -isnot [System.Security.SecureString]) {
            throw "Secrets locais do Connector inválidos."
        }
        Set-ProcessSecret $name $secrets[$name]
    }

    $validation = (& $java -jar $newJar --validate $config 2>&1 | Out-String)
    if ($LASTEXITCODE -ne 0) {
        throw "O novo Connector recusou a configuração local instalada."
    }
} finally {
    Clear-ProcessSecrets $secretNames
}

$backup = "$currentJar.previous"
$wasRunning = $false
$task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
if ($task.State -eq "Running") {
    $wasRunning = $true
    Stop-ScheduledTask -TaskName $TaskName
    Wait-TaskNotRunning $TaskName
}

try {
    Copy-Item -LiteralPath $currentJar -Destination $backup -Force
    Copy-Item -LiteralPath $newJar -Destination $currentJar -Force

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskRunning $TaskName
    }

    Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
    Write-Host "FINEMP Connector atualizado com sucesso."
} catch {
    if (Test-Path -LiteralPath $backup -PathType Leaf) {
        Copy-Item -LiteralPath $backup -Destination $currentJar -Force
    }

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
    }

    Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
    throw "A atualização falhou e o JAR anterior foi restaurado."
}
