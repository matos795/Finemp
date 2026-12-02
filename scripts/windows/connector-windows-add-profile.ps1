param(
    [Parameter(Mandatory = $true)]
    [string]$CandidateConfigPath,

    [Parameter(Mandatory = $true)]
    [string]$StagedSecretPath,

    [string]$ProbeSourceId,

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

function Protect-FileForCurrentAccount([string]$Path, [string]$Identity) {
    & icacls.exe $Path "/inheritance:r" "/grant:r" "${Identity}:(F)" "/grant:r" "SYSTEM:(F)" "/grant:r" "*S-1-5-32-544:(F)" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Não foi possível proteger o arquivo local do Connector."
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
    throw "O FINEMP Connector não voltou a executar após adicionar a fonte."
}

function Test-SameFile([string]$Expected, [string]$Actual) {
    if (-not (Test-Path -LiteralPath $Expected -PathType Leaf) -or
        -not (Test-Path -LiteralPath $Actual -PathType Leaf)) {
        return $false
    }
    $expectedHash = (Get-FileHash -LiteralPath $Expected -Algorithm SHA256).Hash
    $actualHash = (Get-FileHash -LiteralPath $Actual -Algorithm SHA256).Hash
    return [string]::Equals(
        $expectedHash,
        $actualHash,
        [System.StringComparison]::OrdinalIgnoreCase)
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A configuração automática de perfis do FINEMP Connector exige Windows."
}

$candidate = Resolve-FullPath $CandidateConfigPath
$stagedSecret = Resolve-FullPath $StagedSecretPath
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
$jar = Resolve-FullPath $runtime.connectorJarPath
$config = Resolve-FullPath $runtime.connectorPropertiesPath
$secretsPath = Resolve-FullPath $runtime.secretsPath

$currentIdentity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
if ([string]::IsNullOrWhiteSpace($currentIdentity)) {
    throw "Não foi possível identificar a conta Windows atual."
}

$existingSecrets = Import-Clixml -LiteralPath $secretsPath
$newSecrets = Import-Clixml -LiteralPath $stagedSecret
if ($existingSecrets -isnot [System.Collections.IDictionary] -or
    $newSecrets -isnot [System.Collections.IDictionary] -or
    $newSecrets.Count -lt 1 -or
    $newSecrets.Count -gt 8) {
    throw "Pacote local de secrets inválido."
}

$mergedSecrets = @{}
foreach ($name in @($existingSecrets.Keys)) {
    if ($name -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$' -or
        $existingSecrets[$name] -isnot [System.Security.SecureString]) {
        throw "Secrets locais do Connector inválidos."
    }
    $mergedSecrets[$name] = $existingSecrets[$name]
}
foreach ($name in @($newSecrets.Keys)) {
    if ($name -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$' -or
        $newSecrets[$name] -isnot [System.Security.SecureString] -or
        $mergedSecrets.ContainsKey($name)) {
        throw "A nova referência de credencial já existe ou é inválida."
    }
    $mergedSecrets[$name] = $newSecrets[$name]
}

$secretNames = @($mergedSecrets.Keys)
try {
    foreach ($name in $secretNames) {
        Set-ProcessSecret $name $mergedSecrets[$name]
    }

    $validationProbe = New-Object System.Diagnostics.ProcessStartInfo
    $validationProbe.FileName = $java
    $validationProbe.Arguments = '-jar "' + $jar + '" --validate "' + $candidate + '"'
    $validationProbe.UseShellExecute = $false
    $validationProbe.RedirectStandardOutput = $true
    $validationProbe.RedirectStandardError = $true
    $validationProbe.CreateNoWindow = $true

    $validationProcess = New-Object System.Diagnostics.Process
    $validationProcess.StartInfo = $validationProbe
    [void]$validationProcess.Start()
    $validationStdout = $validationProcess.StandardOutput.ReadToEnd()
    $validationStderr = $validationProcess.StandardError.ReadToEnd()
    $validationProcess.WaitForExit()

    if ($validationProcess.ExitCode -ne 0) {
        throw "O Connector recusou a configuração com a nova fonte."
    }

    $validationStdout = $null
    $validationStderr = $null

    if (-not [string]::IsNullOrWhiteSpace($ProbeSourceId)) {
        $probeGuid = [Guid]::Empty
        if (-not [Guid]::TryParse($ProbeSourceId, [ref]$probeGuid) -or
            $probeGuid.ToString() -ne $ProbeSourceId.ToLowerInvariant()) {
            throw "ID da fonte para validação é inválido."
        }

        $probe = New-Object System.Diagnostics.ProcessStartInfo
        $probe.FileName = $java
        $probe.Arguments = '-jar "' + $jar + '" --probe "' + $candidate + '" "' + $ProbeSourceId + '"'
        $probe.UseShellExecute = $false
        $probe.RedirectStandardOutput = $true
        $probe.RedirectStandardError = $true
        $probe.CreateNoWindow = $true

        $probeProcess = New-Object System.Diagnostics.Process
        $probeProcess.StartInfo = $probe
        [void]$probeProcess.Start()
        $probeStdout = $probeProcess.StandardOutput.ReadToEnd()
        $probeStderr = $probeProcess.StandardError.ReadToEnd()
        $probeProcess.WaitForExit()

        if ($probeProcess.ExitCode -ne 0) {
            throw "A nova conexão Firebird não passou na validação segura de origem."
        }

        $probeStdout = $null
        $probeStderr = $null
    }
} finally {
    Clear-ProcessSecrets $secretNames
}

$configBackup = "$config.previous"
$secretsBackup = "$secretsPath.previous"
$configNext = "$config.next"
$secretsNext = "$secretsPath.next"
$wasRunning = $false
$taskStopped = $false
$swapStarted = $false

try {
    Copy-Item -LiteralPath $config -Destination $configBackup -Force
    Copy-Item -LiteralPath $secretsPath -Destination $secretsBackup -Force
    Copy-Item -LiteralPath $candidate -Destination $configNext -Force
    $mergedSecrets | Export-Clixml -LiteralPath $secretsNext -Force
    Protect-FileForCurrentAccount $configNext $currentIdentity
    Protect-FileForCurrentAccount $secretsNext $currentIdentity

    $task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
    if ($task.State -eq "Running") {
        $wasRunning = $true
        Stop-ScheduledTask -TaskName $TaskName
        Wait-TaskNotRunning $TaskName
        $taskStopped = $true
    }

    $swapStarted = $true
    Move-Item -LiteralPath $configNext -Destination $config -Force
    Move-Item -LiteralPath $secretsNext -Destination $secretsPath -Force

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskRunning $TaskName
        Start-Sleep -Seconds 2
        $stabilizedTask = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
        if ($stabilizedTask.State -ne "Running") {
            throw "O FINEMP Connector iniciou, mas não permaneceu em execução."
        }
    }

    Remove-Item -LiteralPath $configBackup -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $secretsBackup -Force -ErrorAction SilentlyContinue
    Write-Host "Nova fonte adicionada ao FINEMP Connector."
} catch {
    $rollbackConfirmed = -not $swapStarted

    if ($taskStopped) {
        try {
            Stop-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
            Wait-TaskNotRunning $TaskName
        } catch {
            $rollbackConfirmed = $false
        }
    }

    if ($swapStarted) {
        try {
            if (-not (Test-Path -LiteralPath $configBackup -PathType Leaf) -or
                -not (Test-Path -LiteralPath $secretsBackup -PathType Leaf)) {
                $rollbackConfirmed = $false
            } else {
                Copy-Item -LiteralPath $configBackup -Destination $config -Force
                Copy-Item -LiteralPath $secretsBackup -Destination $secretsPath -Force
                $rollbackConfirmed =
                    (Test-SameFile $configBackup $config) -and
                    (Test-SameFile $secretsBackup $secretsPath)
            }
        } catch {
            $rollbackConfirmed = $false
        }
    }

    if ($wasRunning) {
        try {
            Start-ScheduledTask -TaskName $TaskName -ErrorAction Stop
            Wait-TaskRunning $TaskName
        } catch {
            $rollbackConfirmed = $false
        }
    }

    Remove-Item -LiteralPath $configNext -Force -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $secretsNext -Force -ErrorAction SilentlyContinue

    if ($rollbackConfirmed) {
        Remove-Item -LiteralPath $configBackup -Force -ErrorAction SilentlyContinue
        Remove-Item -LiteralPath $secretsBackup -Force -ErrorAction SilentlyContinue
        exit 3
    }

    # Preserve *.previous for manual recovery when automatic rollback cannot be confirmed.
    exit 4
}
