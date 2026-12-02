Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

$repoRoot = [System.IO.Path]::GetFullPath((Join-Path $PSScriptRoot "..\.."))
$paths = @(
    "scripts/windows/connector-windows-install.ps1",
    "scripts/windows/connector-manager-stage-secrets.ps1",
    "scripts/windows/connector-manager-stage-profile-secret.ps1",
    "scripts/windows/connector-manager-stage-profile-secrets.ps1",
    "scripts/windows/connector-windows-add-profile.ps1",
    "scripts/windows/connector-windows-update-profile-secret.ps1",
    "scripts/windows/connector-windows-run.ps1",
    "scripts/windows/connector-windows-control.ps1",
    "scripts/windows/connector-windows-update.ps1"
)

foreach ($relative in $paths) {
    $path = Join-Path $repoRoot $relative
    $tokens = $null
    $errors = $null
    [void][System.Management.Automation.Language.Parser]::ParseFile($path, [ref]$tokens, [ref]$errors)
    if ($errors.Count -gt 0) {
        throw ("PowerShell syntax error in " + $relative + ": " + $errors[0].Message)
    }
}

$installer = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-windows-install.ps1") -Raw
$managerSecretStager = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-manager-stage-secrets.ps1") -Raw
$profileSecretStager = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-manager-stage-profile-secret.ps1") -Raw
$profileSecretBundleStager = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-manager-stage-profile-secrets.ps1") -Raw
$profileAdder = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-windows-add-profile.ps1") -Raw
$credentialUpdater = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-windows-update-profile-secret.ps1") -Raw
$runner = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-windows-run.ps1") -Raw
$control = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-windows-control.ps1") -Raw
$updater = Get-Content -LiteralPath (Join-Path $repoRoot "scripts/windows/connector-windows-update.ps1") -Raw

$installerRequired = @(
    'New-ScheduledTaskTrigger -AtStartup',
    '-MultipleInstances IgnoreNew',
    '-RestartCount 5',
    '-AllowStartIfOnBatteries',
    '-DontStopIfGoingOnBatteries',
    'Export-Clixml',
    'WindowsIdentity]::GetCurrent()',
    'System.Diagnostics.ProcessStartInfo',
    'Formato não suportado no connector.properties. Use somente chave=valor nesta distribuição Windows.',
    '-ExecutionPolicy Bypass',
    'version "21',
    'Register-ScheduledTask',
    'Copy-Item -LiteralPath $jar -Destination $runtimeJarPath -Force',
    'Copy-Item -LiteralPath $config -Destination $runtimePropertiesPath -Force',
    'connectorJarPath = $runtimeJarPath',
    'connectorPropertiesPath = $runtimePropertiesPath',
    'Get-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue',
    'Protect-DirectoryForCurrentAccount $RuntimeRoot $currentIdentity',
    'Protect-FileForCurrentAccount $runnerPath $currentIdentity',
    '*S-1-5-32-544:(F)'
)
foreach ($needle in $installerRequired) {
    if (-not $installer.Contains($needle)) {
        throw "Installer contract missing: $needle"
    }
}


$distributionCheck = 'Distribuição incompleta: scripts de runtime Windows ausentes.'
$stopExistingTask = 'Get-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue'
if ($installer.IndexOf($distributionCheck, [System.StringComparison]::Ordinal) -lt 0) {
    throw "Installer contract missing distribution completeness check."
}
if ($installer.IndexOf($distributionCheck, [System.StringComparison]::Ordinal) -gt
    $installer.IndexOf($stopExistingTask, [System.StringComparison]::Ordinal)) {
    throw "Installer must validate the complete distribution before inspecting/stopping an installed task."
}

$validateConfig = '& $java -jar $jar --validate $config'
if ($installer.IndexOf($validateConfig, [System.StringComparison]::Ordinal) -lt 0 -or
    $installer.IndexOf($validateConfig, [System.StringComparison]::Ordinal) -gt
    $installer.IndexOf($stopExistingTask, [System.StringComparison]::Ordinal)) {
    throw "Installer must validate the new connector configuration before inspecting/stopping an installed task."
}

if ($installer -match '(?i)sc\.exe') {
    throw "Installer must not register java.exe directly with sc.exe."
}

if ($installer -match '(?i)PASSWORD\s*=\s*["''][^"'']+["'']') {
    throw "Installer appears to contain a hard-coded password."
}

$taskStart = 'Start-ScheduledTask -TaskName $TaskName'
$pendingWrite = 'Write-Utf8NoBom $installationPendingMarkerPath "version=1"'
$completionWrite = 'Write-Utf8NoBom $installationMarkerPath "version=1"'
if ($installer.IndexOf($pendingWrite, [System.StringComparison]::Ordinal) -lt 0 -or
    $installer.IndexOf($pendingWrite, [System.StringComparison]::Ordinal) -gt
    $installer.IndexOf($taskStart, [System.StringComparison]::Ordinal)) {
    throw "Installation pending marker must exist before the scheduled task starts."
}
if ($installer.IndexOf($completionWrite, [System.StringComparison]::Ordinal) -lt 0 -or
    $installer.IndexOf($completionWrite, [System.StringComparison]::Ordinal) -lt
    $installer.IndexOf($taskStart, [System.StringComparison]::Ordinal)) {
    throw "Installation completion marker must be written only after the scheduled task starts."
}

if (-not $installer.Contains('Import-Clixml -LiteralPath $stagedSecretsPath')) {
    throw "Installer must accept the Manager DPAPI bridge without command-line secret values."
}

$managerStagerRequired = @(
    'GetEnvironmentVariable($name, "Process")',
    'ConvertTo-SecureString $value -AsPlainText -Force',
    'Export-Clixml -LiteralPath $output -Force',
    'Protect-FileForCurrentAccount $output $currentIdentity'
)
foreach ($needle in $managerStagerRequired) {
    if (-not $managerSecretStager.Contains($needle)) {
        throw "Manager secret staging contract missing: $needle"
    }
}
if ($managerSecretStager -match '(?i)Write-Host.*\$value|Write-Output.*\$value') {
    throw "Manager secret staging must not print secret values."
}

$profileSecretStagerRequired = @(
    'GetEnvironmentVariable($SecretName, "Process")',
    'ConvertTo-SecureString $value -AsPlainText -Force',
    'Export-Clixml -LiteralPath $target -Force',
    'WindowsIdentity]::GetCurrent()',
    '*S-1-5-32-544:(F)'
)
foreach ($needle in $profileSecretStagerRequired) {
    if (-not $profileSecretStager.Contains($needle)) {
        throw "Profile secret staging contract missing: $needle"
    }
}
if ($profileSecretStager -match '(?i)Write-Host.*\$value|Write-Output.*\$value') {
    throw "Profile secret staging must not print secret values."
}
if ($profileSecretStager -match '(?i)param\([^)]*(token|password|credential)[^)]*\)') {
    throw "Profile secret staging must not receive the secret as a command-line parameter."
}

$profileSecretBundleStagerRequired = @(
    '$SecretNamesCsv',
    'GetEnvironmentVariable($name, "Process")',
    'ConvertTo-SecureString $value -AsPlainText -Force',
    'Export-Clixml -LiteralPath $target -Force',
    'WindowsIdentity]::GetCurrent()',
    '*S-1-5-32-544:(F)'
)
foreach ($needle in $profileSecretBundleStagerRequired) {
    if (-not $profileSecretBundleStager.Contains($needle)) {
        throw "Profile secret bundle staging contract missing: $needle"
    }
}
if ($profileSecretBundleStager -match '(?i)Write-Host.*\$value|Write-Output.*\$value') {
    throw "Profile secret bundle staging must not print secret values."
}
if ($profileSecretBundleStager -match '(?i)param\([^)]*(password|credential)[^)]*\)') {
    throw "Profile secret bundle staging must receive references only, never secret values."
}

$profileAdderRequired = @(
    'System.Diagnostics.ProcessStartInfo',
    '$validationProbe.FileName = $java',
    '--validate "',
    'RedirectStandardOutput = $true',
    'RedirectStandardError = $true',
    '$validationProcess.ExitCode',
    '$ProbeSourceId',
    '--probe "',
    '$probeProcess.ExitCode',
    'Import-Clixml -LiteralPath $secretsPath',
    'Import-Clixml -LiteralPath $stagedSecret',
    'Copy-Item -LiteralPath $config -Destination $configBackup -Force',
    'Copy-Item -LiteralPath $secretsPath -Destination $secretsBackup -Force',
    'Move-Item -LiteralPath $configNext -Destination $config -Force',
    'Move-Item -LiteralPath $secretsNext -Destination $secretsPath -Force',
    'Copy-Item -LiteralPath $configBackup -Destination $config -Force',
    'Copy-Item -LiteralPath $secretsBackup -Destination $secretsPath -Force',
    'Clear-ProcessSecrets $secretNames',
    'Start-ScheduledTask -TaskName $TaskName',
    'Wait-TaskRunning $TaskName',
    'Test-SameFile $configBackup $config',
    'Test-SameFile $secretsBackup $secretsPath',
    '$rollbackConfirmed = -not $swapStarted',
    'exit 4'
)
foreach ($needle in $profileAdderRequired) {
    if (-not $profileAdder.Contains($needle)) {
        throw "Profile add contract missing: $needle"
    }
}
if ($profileAdder -match '(?i)FINEMP_CONNECTOR_[A-Z0-9_]+\s*=|password\s*=') {
    throw "Profile add script must not embed or transport connector secrets."
}
if ($profileAdder -match '&\s*\$java\s+-jar') {
    throw "Profile add validation must use ProcessStartInfo instead of direct native invocation."
}
if ($profileAdder -match '(?i)param\([^)]*(token|password|credential)[^)]*\)') {
    throw "Profile add script must receive only paths and non-secret runtime metadata."
}
if ($profileAdder -notmatch '(?s)if \(\$rollbackConfirmed\).*Remove-Item -LiteralPath \$configBackup') {
    throw "Profile add must delete backups only after rollback/success is confirmed."
}

$probeArgumentsWrite = '$probe.Arguments ='
$probeFlag = '--probe "'
$configBackupWrite = 'Copy-Item -LiteralPath $config -Destination $configBackup -Force'
$probeArgumentsIndex = $profileAdder.IndexOf($probeArgumentsWrite, [System.StringComparison]::Ordinal)
$probeFlagIndex = $profileAdder.IndexOf($probeFlag, [System.StringComparison]::Ordinal)
$configBackupIndex = $profileAdder.IndexOf($configBackupWrite, [System.StringComparison]::Ordinal)
if ($probeArgumentsIndex -lt 0 -or
    $probeFlagIndex -lt $probeArgumentsIndex -or
    $configBackupIndex -lt 0 -or
    $probeArgumentsIndex -gt $configBackupIndex) {
    throw "Dedicated Firebird probe must happen before any installed config/secrets backup or swap."
}

$credentialUpdaterRequired = @(
    '$ExpectedConfigSha256',
    'Get-FileHash -LiteralPath $config -Algorithm SHA256',
    'Import-Clixml -LiteralPath $secretsPath',
    'Import-Clixml -LiteralPath $stagedSecret',
    '$existingSecrets.ContainsKey($SecretName)',
    '$mergedSecrets[$SecretName] = $newSecrets[$SecretName]',
    'System.Diagnostics.ProcessStartInfo',
    'RedirectStandardOutput = $true',
    'RedirectStandardError = $true',
    'Copy-Item -LiteralPath $secretsPath -Destination $backup -Force',
    'Move-Item -LiteralPath $next -Destination $secretsPath -Force',
    'Test-SameFile $backup $secretsPath',
    'Clear-ProcessSecrets $secretNames',
    'Wait-TaskRunning $TaskName',
    'exit 4'
)
foreach ($needle in $credentialUpdaterRequired) {
    if (-not $credentialUpdater.Contains($needle)) {
        throw "Credential update contract missing: $needle"
    }
}
if ($credentialUpdater -match '&\s*\$java\s+-jar') {
    throw "Credential update validation must use ProcessStartInfo."
}
if ($credentialUpdater -match '(?i)param\([^)]*(token|password|credential)[^)]*\)') {
    throw "Credential update script must receive a staged path/reference, never the credential value."
}
if ($credentialUpdater -notmatch '(?s)if \(\$rollbackConfirmed\).*Remove-Item -LiteralPath \$backup') {
    throw "Credential update must preserve the backup when rollback cannot be confirmed."
}

$runnerRequired = @(
    'Import-Clixml',
    'Get-Content -LiteralPath $RuntimeConfigPath -Raw -Encoding UTF8',
    'SetEnvironmentVariable($Name, $value, "Process")',
    '[switch]$ValidateOnly',
    '-jar $runtime.connectorJarPath --validate $runtime.connectorPropertiesPath',
    '-jar $runtime.connectorJarPath --run $runtime.connectorPropertiesPath',
    'Clear-ProcessSecrets',
    '[System.IO.File]::AppendAllText',
    '[System.Text.UTF8Encoding]::new($false)',
    'ForEach-Object { Add-Utf8LogLine $logPath ([string]$_) }',
    'Add-Utf8LogBoundary $logPath',
    'Add-Utf8LogBoundary $failedLogPath'
)
foreach ($needle in $runnerRequired) {
    if (-not $runner.Contains($needle)) {
        throw "Runner contract missing: $needle"
    }
}

if ($runner -match '(?i)FINEMP_CONNECTOR_[A-Z0-9_]+\s*=') {
    throw "Runner must not embed connector secret values."
}

if ($runner.Contains('*>> $logPath') -or $runner.Contains('Add-Content -LiteralPath $logPath')) {
    throw "Runner must not mix Windows PowerShell default/redirection encodings in runtime logs."
}

$validateOnly = '-jar $runtime.connectorJarPath --validate $runtime.connectorPropertiesPath'
$importSecrets = 'Import-Clixml'
if ($runner.IndexOf($validateOnly, [System.StringComparison]::Ordinal) -lt 0 -or
    $runner.IndexOf($importSecrets, [System.StringComparison]::Ordinal) -gt
    $runner.IndexOf($validateOnly, [System.StringComparison]::Ordinal)) {
    throw "ValidateOnly must reuse the installed DPAPI secret environment before Connector --validate."
}

$updaterRequired = @(
    '--validate $config',
    '$runnerSource = Join-Path $distributionRoot "connector-windows-run.ps1"',
    '$controlSource = Join-Path $distributionRoot "connector-windows-control.ps1"',
    'Distribuição incompleta: scripts de runtime Windows ausentes.',
    'Selecione o Connector JAR da mesma distribuição aberta no Connector Manager.',
    'Copy-Item -LiteralPath $currentJar -Destination $jarBackup -Force',
    'Copy-Item -LiteralPath $currentRunner -Destination $runnerBackup -Force',
    'Copy-Item -LiteralPath $currentControl -Destination $controlBackup -Force',
    'Copy-Item -LiteralPath $newJar -Destination $currentJar -Force',
    'Copy-Item -LiteralPath $runnerSource -Destination $currentRunner -Force',
    'Copy-Item -LiteralPath $controlSource -Destination $currentControl -Force',
    'Copy-Item -LiteralPath $jarBackup -Destination $currentJar -Force',
    'Copy-Item -LiteralPath $runnerBackup -Destination $currentRunner -Force',
    'Copy-Item -LiteralPath $controlBackup -Destination $currentControl -Force',
    'Start-ScheduledTask -TaskName $TaskName',
    'SHA-256 do Connector JAR não confere',
    'Import-Clixml -LiteralPath $secretsPath',
    'Set-ProcessSecret $name $secrets[$name]',
    'Clear-ProcessSecrets $secretNames',
    'System.Diagnostics.ProcessStartInfo',
    'RedirectStandardError = $true',
    '$versionOutput = $javaStdout + $javaStderr',
    'Test-SameFile $jarBackup $currentJar',
    'Test-SameFile $runnerBackup $currentRunner',
    'Test-SameFile $controlBackup $currentControl',
    '$swapStarted = $true',
    '$rollbackConfirmed = -not $swapStarted',
    'Backups locais foram preservados'
)
foreach ($needle in $updaterRequired) {
    if (-not $updater.Contains($needle)) {
        throw "Updater contract missing: $needle"
    }
}
if ($updater.Contains('$javaProbe = (& $java -version 2>&1 | Out-String)')) {
    throw "Updater Java probe must not invoke java -version through the PowerShell error stream."
}
if ($updater -match '(?i)FINEMP_CONNECTOR_[A-Z0-9_]+\s*=|password\s*=') {
    throw "Updater must not embed or transport connector secrets."
}

if ($updater -match '(?i)Copy-Item.*(?:connector\.properties|connector-secrets|logs)') {
    throw "Updater must preserve installed configuration, DPAPI secrets and logs."
}
if ($updater -notmatch '(?s)if \(\$rollbackConfirmed\).*Remove-Item -LiteralPath \$jarBackup') {
    throw "Updater must delete backups only after rollback is confirmed."
}
if (-not $updater.Contains('if ($wasRunning -and $rollbackConfirmed)')) {
    throw "Updater must restart a previously running task only after the full rollback is confirmed."
}
$jarSwap = $updater.IndexOf('Copy-Item -LiteralPath $newJar -Destination $currentJar -Force', [System.StringComparison]::Ordinal)
$runnerSwap = $updater.IndexOf('Copy-Item -LiteralPath $runnerSource -Destination $currentRunner -Force', [System.StringComparison]::Ordinal)
$controlSwap = $updater.IndexOf('Copy-Item -LiteralPath $controlSource -Destination $currentControl -Force', [System.StringComparison]::Ordinal)
$taskStop = $updater.IndexOf('Stop-ScheduledTask -TaskName $TaskName', [System.StringComparison]::Ordinal)
$taskStart = $updater.IndexOf('Start-ScheduledTask -TaskName $TaskName', [System.StringComparison]::Ordinal)
if ($taskStop -lt 0 -or $jarSwap -lt $taskStop -or $runnerSwap -lt $taskStop -or $controlSwap -lt $taskStop) {
    throw "Runtime JAR and scripts must be swapped only after the scheduled task stops."
}
if ($taskStart -lt $jarSwap -or $taskStart -lt $runnerSwap -or $taskStart -lt $controlSwap) {
    throw "Runtime must restart only after JAR and scripts are swapped together."
}

foreach ($action in @('"Start"', '"Stop"', '"Restart"', '"Status"', '"Uninstall"')) {
    if (-not $control.Contains($action)) {
        throw "Control contract missing action: $action"
    }
}

$controlSafetyRequired = @(
    'Get-ScheduledTask -ErrorAction Stop | Where-Object { $_.TaskName -eq $TaskName }',
    'State = "NotInstalled"',
    'if ($task.State -eq "Running")',
    'Stop-ScheduledTask -TaskName $TaskName',
    'Unregister-ScheduledTask -TaskName $TaskName -Confirm:$false',
    'Configuração, secrets DPAPI e logs locais foram preservados',
    'Wait-TaskStableRunning $TaskName',
    'Wait-TaskNotRunning $TaskName',
    'O FINEMP Connector iniciou, mas não permaneceu em execução.'
)
foreach ($needle in $controlSafetyRequired) {
    if (-not $control.Contains($needle)) {
        throw "Control safety contract missing: $needle"
    }
}
$stopIndex = $control.IndexOf('Stop-ScheduledTask -TaskName $TaskName', [System.StringComparison]::Ordinal)
$unregisterIndex = $control.IndexOf('Unregister-ScheduledTask -TaskName $TaskName -Confirm:$false', [System.StringComparison]::Ordinal)
if ($stopIndex -lt 0 -or $unregisterIndex -lt 0 -or $stopIndex -gt $unregisterIndex) {
    throw "Runtime uninstall must stop the scheduled task before unregistering it."
}
if ($control -match '(?i)Remove-Item.*(?:connector\.properties|connector-secrets|logs)') {
    throw "Runtime uninstall must preserve configuration, DPAPI secrets and logs."
}

Write-Host "Windows Connector runtime contract OK."
