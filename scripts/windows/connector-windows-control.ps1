param(
    [Parameter(Mandatory = $true)]
    [ValidateSet("Start", "Stop", "Restart", "Status", "Uninstall")]
    [string]$Action,

    [string]$TaskName = "FINEMP Connector"
)

$ErrorActionPreference = "Stop"
Set-StrictMode -Version Latest

switch ($Action) {
    "Start" {
        Start-ScheduledTask -TaskName $TaskName
        Write-Host "FINEMP Connector iniciado."
    }
    "Stop" {
        Stop-ScheduledTask -TaskName $TaskName
        Write-Host "FINEMP Connector interrompido."
    }
    "Restart" {
        Stop-ScheduledTask -TaskName $TaskName -ErrorAction SilentlyContinue
        Start-Sleep -Seconds 2
        Start-ScheduledTask -TaskName $TaskName
        Write-Host "FINEMP Connector reiniciado."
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
