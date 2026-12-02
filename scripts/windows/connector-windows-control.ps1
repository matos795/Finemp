param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("Start", "Stop", "Restart", "Status", "Uninstall")]
    [string]$Action,

    [string]$TaskName = "FINEMP Connector"
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

function Get-ConnectorTask([string]$Name) {
    return @(Get-ScheduledTask -ErrorAction Stop |
        Where-Object { $_.TaskName -eq $Name }) | Select-Object -First 1
}

function Wait-TaskNotRunning([string]$Name) {
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        Start-Sleep -Milliseconds 500
        $task = Get-ConnectorTask $Name
        if ($null -eq $task -or $task.State -ne "Running") { return }
    }
    throw "O FINEMP Connector não encerrou com segurança."
}

function Wait-TaskStableRunning([string]$Name) {
    $running = $false
    for ($attempt = 0; $attempt -lt 30; $attempt++) {
        Start-Sleep -Milliseconds 500
        $task = Get-ConnectorTask $Name
        if ($null -ne $task -and $task.State -eq "Running") {
            $running = $true
            break
        }
    }
    if (-not $running) {
        throw "O FINEMP Connector não entrou em execução."
    }

    Start-Sleep -Seconds 2
    $stable = Get-ConnectorTask $Name
    if ($null -eq $stable -or $stable.State -ne "Running") {
        throw "O FINEMP Connector iniciou, mas não permaneceu em execução."
    }
}

switch ($Action) {
    "Start" {
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskStableRunning $TaskName
        Write-Host "FINEMP Connector iniciado e estável."
    }
    "Stop" {
        Stop-ScheduledTask -TaskName $TaskName
        Write-Host "FINEMP Connector interrompido."
    }
    "Restart" {
        Stop-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
        Wait-TaskNotRunning $TaskName
        Start-ScheduledTask -TaskName $TaskName
        Wait-TaskStableRunning $TaskName
        Write-Host "FINEMP Connector reiniciado e estável."
    }
    "Status" {
        $task = @(Get-ScheduledTask -ErrorAction Stop | Where-Object { $_.TaskName -eq $TaskName }) | Select-Object -First 1
        if ($null -eq $task) {
            [pscustomobject]@{
                TaskName = $TaskName
                State = "NotInstalled"
                LastRunTime = $null
                LastTaskResult = $null
                NextRunTime = $null
            } | Format-List
            break
        }

        $info = Get-ScheduledTaskInfo -TaskName $TaskName
        [pscustomobject]@{
            TaskName = $TaskName
            State = $task.State
            LastRunTime = $info.LastRunTime
            LastTaskResult = $info.LastTaskResult
            NextRunTime = $info.NextRunTime
        } | Format-List
    }
    "Uninstall" {
        $task = @(Get-ScheduledTask -ErrorAction Stop | Where-Object { $_.TaskName -eq $TaskName }) | Select-Object -First 1
        if ($null -ne $task) {
            if ($task.State -eq "Running") {
                Stop-ScheduledTask -TaskName $TaskName
                for ($attempt = 0; $attempt -lt 30; $attempt++) {
                    Start-Sleep -Milliseconds 500
                    $task = @(Get-ScheduledTask -ErrorAction Stop | Where-Object { $_.TaskName -eq $TaskName }) | Select-Object -First 1
                    if ($null -eq $task -or $task.State -ne "Running") { break }
                }
                if ($null -ne $task -and $task.State -eq "Running") {
                    throw "O runtime atual do FINEMP Connector não encerrou com segurança."
                }
            }
            Unregister-ScheduledTask -TaskName $TaskName -Confirm:$false
        }
        Write-Host "Task removida. Configuração, secrets DPAPI e logs locais foram preservados para rollback/auditoria."
    }
}
