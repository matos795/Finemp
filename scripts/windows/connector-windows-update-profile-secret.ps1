param(
    [Parameter(Mandatory = $true)]
    [string]$StagedSecretPath,

    [Parameter(Mandatory = $true)]
    [string]$SecretName,

    [Parameter(Mandatory = $true)]
    [string]$ExpectedConfigSha256,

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
    if ($LASTEXITCODE -ne 0) { throw "Não foi possível proteger o cofre local do Connector." }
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
    throw "O FINEMP Connector não voltou a executar após atualizar a credencial."
}

function Test-SameFile([string]$Expected, [string]$Actual) {
    if (-not (Test-Path -LiteralPath $Expected -PathType Leaf) -or
        -not (Test-Path -LiteralPath $Actual -PathType Leaf)) { return $false }
    $expectedHash = (Get-FileHash -LiteralPath $Expected -Algorithm SHA256).Hash
    $actualHash = (Get-FileHash -LiteralPath $Actual -Algorithm SHA256).Hash
    return [string]::Equals($expectedHash, $actualHash, [System.StringComparison]::OrdinalIgnoreCase)
}

if ([Environment]::OSVersion.Platform -ne [PlatformID]::Win32NT) {
    throw "A atualização automática de credenciais do FINEMP Connector exige Windows."
}
if ($SecretName -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$') { throw "Referência de secret inválida." }
if ($ExpectedConfigSha256 -notmatch '^[A-Fa-f0-9]{64}$') { throw "Fingerprint da configuração inválido." }

$stagedSecret = Resolve-FullPath $StagedSecretPath
$runtimeConfigPath = Join-Path $RuntimeRoot "connector-windows-runtime.json"
if (-not (Test-Path -LiteralPath $runtimeConfigPath -PathType Leaf)) { throw "Runtime do FINEMP Connector não encontrado." }

$runtime = Get-Content -LiteralPath $runtimeConfigPath -Raw -Encoding UTF8 | ConvertFrom-Json
if ([string]::IsNullOrWhiteSpace($runtime.javaExePath) -or
    [string]::IsNullOrWhiteSpace($runtime.connectorJarPath) -or
    [string]::IsNullOrWhiteSpace($runtime.connectorPropertiesPath) -or
    [string]::IsNullOrWhiteSpace($runtime.secretsPath)) { throw "Configuração local do runtime inválida." }

$java = Resolve-FullPath $runtime.javaExePath
$jar = Resolve-FullPath $runtime.connectorJarPath
$config = Resolve-FullPath $runtime.connectorPropertiesPath
$secretsPath = Resolve-FullPath $runtime.secretsPath

$actualConfigHash = (Get-FileHash -LiteralPath $config -Algorithm SHA256).Hash
if (-not [string]::Equals($actualConfigHash, $ExpectedConfigSha256, [System.StringComparison]::OrdinalIgnoreCase)) {
    throw "A configuração local mudou. Atualize o status no Manager e tente novamente."
}

$currentIdentity = [System.Security.Principal.WindowsIdentity]::GetCurrent().Name
if ([string]::IsNullOrWhiteSpace($currentIdentity)) { throw "Não foi possível identificar a conta Windows atual." }

$existingSecrets = Import-Clixml -LiteralPath $secretsPath
$newSecrets = Import-Clixml -LiteralPath $stagedSecret
if ($existingSecrets -isnot [System.Collections.IDictionary] -or
    $newSecrets -isnot [System.Collections.IDictionary] -or
    $newSecrets.Count -ne 1 -or
    -not $newSecrets.ContainsKey($SecretName) -or
    $newSecrets[$SecretName] -isnot [System.Security.SecureString] -or
    -not $existingSecrets.ContainsKey($SecretName)) {
    throw "Pacote local de credencial inválido."
}

$mergedSecrets = @{}
foreach ($name in @($existingSecrets.Keys)) {
    if ($name -notmatch '^FINEMP_CONNECTOR_[A-Z0-9_]{1,100}$' -or
        $existingSecrets[$name] -isnot [System.Security.SecureString]) { throw "Secrets locais do Connector inválidos." }
    $mergedSecrets[$name] = $existingSecrets[$name]
}
$mergedSecrets[$SecretName] = $newSecrets[$SecretName]

$secretNames = @($mergedSecrets.Keys)
try {
    foreach ($name in $secretNames) { Set-ProcessSecret $name $mergedSecrets[$name] }

    $probe = New-Object System.Diagnostics.ProcessStartInfo
    $probe.FileName = $java
    $probe.Arguments = '-jar "' + $jar + '" --validate "' + $config + '"'
    $probe.UseShellExecute = $false
    $probe.RedirectStandardOutput = $true
    $probe.RedirectStandardError = $true
    $probe.CreateNoWindow = $true
    $process = New-Object System.Diagnostics.Process
    $process.StartInfo = $probe
    [void]$process.Start()
    $validationStdout = $process.StandardOutput.ReadToEnd()
    $validationStderr = $process.StandardError.ReadToEnd()
    $process.WaitForExit()
    if ($process.ExitCode -ne 0) { throw "O Connector recusou a nova credencial." }
    $validationStdout = $null
    $validationStderr = $null
} finally {
    Clear-ProcessSecrets $secretNames
}

$backup = "$secretsPath.previous"
$next = "$secretsPath.next"
$wasRunning = $false
$taskStopped = $false
$swapStarted = $false

try {
    Copy-Item -LiteralPath $secretsPath -Destination $backup -Force
    $mergedSecrets | Export-Clixml -LiteralPath $next -Force
    Protect-FileForCurrentAccount $next $currentIdentity

    $task = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
    if ($task.State -eq "Running") {
        $wasRunning = $true
        Stop-ScheduledTask -TaskName $TaskName
        Wait-TaskNotRunning $TaskName
        $taskStopped = $true
    }

    $swapStarted = $true
    Move-Item -LiteralPath $next -Destination $secretsPath -Force

    if ($wasRunning) {
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskRunning $TaskName
        Start-Sleep -Seconds 2
        $stabilizedTask = Get-ScheduledTask -TaskName $TaskName -ErrorAction Stop
        if ($stabilizedTask.State -ne "Running") { throw "O FINEMP Connector não permaneceu em execução." }
    }

    Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
    Write-Host "Credencial local do FINEMP Connector atualizada."
} catch {
    $rollbackConfirmed = -not $swapStarted

    if ($taskStopped) {
        try {
            Stop-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
            Wait-TaskNotRunning $TaskName
        } catch { $rollbackConfirmed = $false }
    }

    if ($swapStarted) {
        try {
            if (-not (Test-Path -LiteralPath $backup -PathType Leaf)) {
                $rollbackConfirmed = $false
            } else {
                Copy-Item -LiteralPath $backup -Destination $secretsPath -Force
                $rollbackConfirmed = Test-SameFile $backup $secretsPath
            }
        } catch { $rollbackConfirmed = $false }
    }

    if ($wasRunning) {
        try {
            Start-ScheduledTask -TaskName $TaskName -ErrorAction Stop
            Wait-TaskRunning $TaskName
        } catch { $rollbackConfirmed = $false }
    }

    Remove-Item -LiteralPath $next -Force -ErrorAction SilentlyContinue
    if ($rollbackConfirmed) {
        Remove-Item -LiteralPath $backup -Force -ErrorAction SilentlyContinue
        exit 3
    }

    # Preserve *.previous for manual recovery when automatic rollback cannot be confirmed.
    exit 4
}
