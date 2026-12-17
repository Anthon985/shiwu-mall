param(
    [Parameter(Mandatory)]
    [ValidateSet('Run', 'Backup', 'Install')]
    [string]$Action
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot
$windowsPowerShell = "$env:SystemRoot\System32\WindowsPowerShell\v1.0\powershell.exe"

if ($Action -eq 'Install') {
    $account = [Security.Principal.WindowsIdentity]::GetCurrent().Name
    $principal = New-ScheduledTaskPrincipal -UserId $account -LogonType S4U -RunLevel Limited
    $powerSettings = @{
        AllowStartIfOnBatteries = $true
        DontStopIfGoingOnBatteries = $true
        StartWhenAvailable = $true
        MultipleInstances = 'IgnoreNew'
    }
    $runSettings = New-ScheduledTaskSettingsSet @powerSettings -ExecutionTimeLimit ([TimeSpan]::Zero) -RestartCount 999 -RestartInterval (New-TimeSpan -Minutes 1)
    $backupSettings = New-ScheduledTaskSettingsSet @powerSettings -ExecutionTimeLimit (New-TimeSpan -Minutes 30) -RestartCount 3 -RestartInterval (New-TimeSpan -Minutes 5)
    $runTrigger = New-ScheduledTaskTrigger -AtStartup
    $backupTrigger = New-ScheduledTaskTrigger -Daily -At '03:00'
    $arguments = '-NoLogo -NoProfile -NonInteractive -ExecutionPolicy Bypass -File "{0}" -Action ' -f $PSCommandPath
    $runAction = New-ScheduledTaskAction -Execute $windowsPowerShell -Argument ($arguments + 'Run') -WorkingDirectory $PSScriptRoot
    $backupAction = New-ScheduledTaskAction -Execute $windowsPowerShell -Argument ($arguments + 'Backup') -WorkingDirectory $PSScriptRoot
    $runTask = @{
        TaskName = 'Shiwu-Public'
        Action = $runAction
        Trigger = $runTrigger
        Principal = $principal
        Settings = $runSettings
        Description = 'Start the Shiwu public origin at Windows boot.'
    }
    $backupTask = @{
        TaskName = 'Shiwu-Backup'
        Action = $backupAction
        Trigger = $backupTrigger
        Principal = $principal
        Settings = $backupSettings
        Description = 'Verify and retain daily snapshots of the Shiwu SQLite database.'
    }
    Register-ScheduledTask @runTask -Force | Out-Null
    Register-ScheduledTask @backupTask -Force | Out-Null
    Write-Output 'Registered Shiwu-Public and Shiwu-Backup.'
    return
}

$database = Join-Path $PSScriptRoot 'data/shiwu.db'
$logDirectory = Join-Path $PSScriptRoot 'data/logs'
New-Item -ItemType Directory -Path $logDirectory -Force | Out-Null
$logName = $Action.ToLowerInvariant()
$encoding = [Text.UTF8Encoding]::new($false)
[Console]::OutputEncoding = $encoding

function Write-OperationLog([string]$Message) {
    $now = Get-Date
    $logPath = Join-Path $logDirectory "$logName-$($now.ToString('yyyy-MM-dd')).log"
    [IO.File]::AppendAllText($logPath, "[$($now.ToString('HH:mm:ss'))] $Message$([Environment]::NewLine)", $encoding)
}

function Invoke-LoggedProcess([string]$Executable, [string[]]$Arguments) {
    # Native stderr is written to the same log as stdout. Use the exit code for success.
    $ErrorActionPreference = 'Continue'
    & $Executable @Arguments 2>&1 | ForEach-Object { Write-OperationLog $_.ToString() }
    if ($LASTEXITCODE -ne 0) { throw "$Executable exited with code $LASTEXITCODE. See data/logs." }
}

try {
    Write-OperationLog "Starting $Action"
    if (-not (Test-Path -LiteralPath $database -PathType Leaf)) { throw 'data/shiwu.db is missing.' }
    if ($Action -eq 'Run') {
        if (-not (Test-Path -LiteralPath 'data/shiwu-public.properties' -PathType Leaf)) {
            throw 'data/shiwu-public.properties is missing.'
        }
        Invoke-LoggedProcess $windowsPowerShell @('-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass',
            '-File', (Join-Path $PSScriptRoot 'start-server.ps1'), '-Public')
        throw 'The public server exited unexpectedly.'
    }

    $jdk = $env:JAVA_HOME
    if (-not $jdk) { throw 'Set JAVA_HOME to the JDK 17 installation.' }
    $backupDirectory = Join-Path $PSScriptRoot 'data/backups'
    New-Item -ItemType Directory -Path $backupDirectory -Force | Out-Null
    $stamp = Get-Date -Format 'yyyyMMdd-HHmmss-fff'
    $suffix = [Guid]::NewGuid().ToString('N').Substring(0, 8)
    $snapshot = Join-Path $backupDirectory "shiwu-$stamp-$suffix.db"
    Invoke-LoggedProcess "$jdk/bin/java.exe" @('-Dfile.encoding=UTF-8', '-classpath', 'server/lib/*',
        'server/src/DatabaseBackup.java', $database, $snapshot)
    Get-ChildItem -LiteralPath $backupDirectory -File -Filter 'shiwu-*.db' |
        Where-Object { $_.Name -cmatch '^shiwu-\d{8}-\d{6}-\d{3}-[0-9a-f]{8}\.db$' } |
        Sort-Object Name -Descending | Select-Object -Skip 30 |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName }

    $logCutoff = (Get-Date).Date.AddDays(-30)
    Get-ChildItem -LiteralPath $logDirectory -File -Filter '*.log' |
        Where-Object { $_.Name -cmatch '^(run|backup)-\d{4}-\d{2}-\d{2}\.log$' -and $_.LastWriteTime -lt $logCutoff } |
        ForEach-Object { Remove-Item -LiteralPath $_.FullName }
    Write-Output "Verified backup: $snapshot"
} catch {
    Write-OperationLog $_.Exception.Message
    throw
}
