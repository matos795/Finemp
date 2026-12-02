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

function Test-SameFile([string]$Expected, [string]$Actual) {
    if (-not (Test-Path -LiteralPath $Expected -PathType Leaf) -or
        -not (Test-Path -LiteralPath $Actual -PathType Leaf)) { return $false }
    $expectedHash = (Get-FileHash -LiteralPath $Expected -Algorithm SHA256).Hash
    $actualHash = (Get-FileHash -LiteralPath $Actual -Algorithm SHA256).Hash
    return [string]::Equals(
        $expectedHash,
        $actualHash,
        [System.StringComparison]::OrdinalIgnoreCase)
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A atualização automática do FINEMP Connector exige Windows."
}

$distributionRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$runnerSource = Join-Path $distributionRoot "connector-windows-run.ps1"
$controlSource = Join-Path $distributionRoot "connector-windows-control.ps1"
if (-not (Test-Path -LiteralPath $runnerSource -PathType Leaf) -or
    -not (Test-Path -LiteralPath $controlSource -PathType Leaf)) {
    throw "Distribuição incompleta: scripts de runtime Windows ausentes."
}
$runnerSource = Resolve-FullPath $runnerSource
$controlSource = Resolve-FullPath $controlSource
$packageRoot = [System.IO.Path]::GetFullPath((Split-Path -Parent $distributionRoot))

$newJar = Resolve-FullPath $ConnectorJarPath
$newJarParent = [System.IO.Path]::GetFullPath((Split-Path -Parent $newJar))
if (-not [string]::Equals(
        $newJarParent,
        $packageRoot,
        [System.StringComparison]::OrdinalIgnoreCase)) {
    throw "Selecione o Connector JAR da mesma distribuição aberta no Connector Manager."
}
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
$currentRunner = Join-Path $RuntimeRoot "connector-windows-run.ps1"
$currentControl = Join-Path $RuntimeRoot "connector-windows-control.ps1"

if (-not (Test-Path -LiteralPath $currentJar -PathType Leaf)) {
    throw "JAR atual do Connector não encontrado."
}
if (-not (Test-Path -LiteralPath $currentRunner -PathType Leaf) -or
    -not (Test-Path -LiteralPath $currentControl -PathType Leaf)) {
    throw "Scripts instalados do FINEMP Connector não foram encontrados."
}
if ([string]::Equals($newJar, $currentJar, [System.StringComparison]::OrdinalIgnoreCase)) {
    throw "Selecione um Connector JAR fora do diretório de runtime instalado."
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

$javaProbe = New-Object System.Diagnostics.ProcessStartInfo
$javaProbe.FileName = $java
$javaProbe.Arguments = "-version"
$javaProbe.UseShellExecute = $false
$javaProbe.RedirectStandardOutput = $true
$javaProbe.RedirectStandardError = $true
$javaProbe.CreateNoWindow = $true

$javaProcess = New-Object System.Diagnostics.Process
$javaProcess.StartInfo = $javaProbe
[void]$javaProcess.Start()
$javaStdout = $javaProcess.StandardOutput.ReadToEnd()
$javaStderr = $javaProcess.StandardError.ReadToEnd()
$javaProcess.WaitForExit()
$versionOutput = $javaStdout + $javaStderr

if ($javaProcess.ExitCode -ne 0 -or $versionOutput -notmatch 'version "21(?:\.|")') {
    throw "O runtime instalado não aponta para Java 21."
}

$secretNames = @()
try {
    $secrets = Import-Clixml -LiteralPath $secretsPath
    $secretNames = @($secrets.Keys)
    foreach ($name in $secretNames) {
        if ($name -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$' -or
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

$jarBackup = "$currentJar.previous"
$runnerBackup = "$currentRunner.previous"
$controlBackup = "$currentControl.previous"
$wasRunning = $false
$swapStarted = $false
$task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
if ($task.State -eq "Running") {
    $wasRunning = $true
    Stop-ScheduledTask -TaskName $TaskName
    Wait-TaskNotRunning $TaskName
}

try {
    Copy-Item -LiteralPath $currentJar -Destination $jarBackup -Force
    Copy-Item -LiteralPath $currentRunner -Destination $runnerBackup -Force
    Copy-Item -LiteralPath $currentControl -Destination $controlBackup -Force

    $swapStarted = $true
    Copy-Item -LiteralPath $newJar -Destination $currentJar -Force
    Copy-Item -LiteralPath $runnerSource -Destination $currentRunner -Force
    Copy-Item -LiteralPath $controlSource -Destination $currentControl -Force

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskRunning $TaskName
        Start-Sleep -Seconds 2
        $stabilizedTask = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
        if ($stabilizedTask.State -ne "Running") {
            throw "O FINEMP Connector iniciou, mas não permaneceu em execução."
        }
    }

    Remove-Item -LiteralPath $jarBackup -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $runnerBackup -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $controlBackup -Force -ErrorAction SilentlyContinue
    Write-Host "FINEMP Connector e scripts de runtime atualizados com sucesso."
} catch {
    $rollbackConfirmed = -not $swapStarted

    if ($wasRunning) {
        try {
            Stop-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
            Wait-TaskNotRunning $TaskName
        } catch {
            $rollbackConfirmed = $false
        }
    }

    if ($swapStarted) {
        try {
            if (-not (Test-Path -LiteralPath $jarBackup -PathType Leaf) -or
                -not (Test-Path -LiteralPath $runnerBackup -PathType Leaf) -or
                -not (Test-Path -LiteralPath $controlBackup -PathType Leaf)) {
                $rollbackConfirmed = $false
            } else {
                Copy-Item -LiteralPath $jarBackup -Destination $currentJar -Force
                Copy-Item -LiteralPath $runnerBackup -Destination $currentRunner -Force
                Copy-Item -LiteralPath $controlBackup -Destination $currentControl -Force

                $rollbackConfirmed =
                        (Test-SameFile $jarBackup $currentJar) -and
                        (Test-SameFile $runnerBackup $currentRunner) -and
                        (Test-SameFile $controlBackup $currentControl)
            }
        } catch {
            $rollbackConfirmed = $false
        }
    }

    if ($wasRunning -and $rollbackConfirmed) {
        try {
            Start-ScheduledTask -TaskName $TaskName -ErrorAction Stop
            Wait-TaskRunning $TaskName
        } catch {
            $rollbackConfirmed = $false
        }
    }

    if ($rollbackConfirmed) {
        Remove-Item -LiteralPath $jarBackup -Force -ErrorAction SilentlyContinue
        Remove-Item -LiteralPath $runnerBackup -Force -ErrorAction SilentlyContinue
        Remove-Item -LiteralPath $controlBackup -Force -ErrorAction SilentlyContinue
        throw "A atualização falhou e o runtime anterior foi restaurado."
    }

    # Preserve *.previous when automatic rollback cannot be confirmed.
    throw "A atualização falhou e a restauração automática não pôde ser confirmada. Backups locais foram preservados."
}
