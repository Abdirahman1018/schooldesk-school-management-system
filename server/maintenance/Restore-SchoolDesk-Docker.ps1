[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$BackupFile,
    [ValidateRange(1024, 65535)][int]$Port = 8081
)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Encrypted restore requires PowerShell 7 or later. Start this script with pwsh.' }
Import-Module (Join-Path $PSScriptRoot 'SchoolDeskMaintenance.psm1') -Force

$docker = Get-Command docker -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $docker) { throw 'Docker was not found. Install Docker Desktop with Linux container support.' }
$composeFile = Join-Path $PSScriptRoot '..\deployment\compose.yaml'
$backupPath = (Resolve-Path -LiteralPath $BackupFile -ErrorAction Stop).Path
$secretDirectory = Join-Path $PSScriptRoot '..\deployment\secrets'
$requiredSecrets = @('mysql_root_password', 'schooldesk_migration_db_password', 'schooldesk_app_db_password', 'bootstrap.env')
$missingSecrets = @($requiredSecrets | Where-Object { -not (Test-Path -LiteralPath (Join-Path $secretDirectory $_) -PathType Leaf) })
if ($missingSecrets.Count -gt 0) {
    throw 'Deployment secret files are missing. On a new host, run deployment\Initialize-Deployment.ps1 first; for an existing database, restore its original protected secret files.'
}

$portProbe = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback, $Port)
try { $portProbe.Start() }
catch { throw "Local port $Port is already in use. Choose a different -Port for the recovery copy." }
finally { $portProbe.Stop() }

$projectName = 'schooldesk-restore-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss') + '-' + [guid]::NewGuid().ToString('N').Substring(0, 8)
$temporaryDirectory = $null
$passphraseBytes = $null
$oldPort = $env:SCHOOLDESK_HTTP_PORT
$env:SCHOOLDESK_HTTP_PORT = [string]$Port
$recoveryDatabaseStarted = $false
$restoreSucceeded = $false
try {
    $temporaryDirectory = New-SchoolDeskPrivateTempDirectory
    $plainDump = Join-Path $temporaryDirectory 'verified-database.sql'
    $passphraseBytes = Read-SchoolDeskBackupPassphrase
    Unprotect-SchoolDeskSqlBackup -InputPath $backupPath -OutputPath $plainDump -PassphraseBytes $passphraseBytes
    $passphraseBytes = $null
    if (-not (Test-Path -LiteralPath $plainDump -PathType Leaf) -or (Get-Item -LiteralPath $plainDump).Length -eq 0) {
        throw 'The authenticated backup contains no SQL data.'
    }

    $build = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName $projectName -Arguments @('build', 'schooldesk')
    if ($build.Output) { Write-Host $build.Output.Trim() }
    $started = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName $projectName -Arguments @('up', '-d', 'db')
    $recoveryDatabaseStarted = $true
    if ($started.Output) { Write-Host $started.Output.Trim() }

    $databaseReady = $false
    $tableCount = -1
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        try {
            $readyResult = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName $projectName `
                -Arguments @('exec', '-T', 'db', '/usr/local/bin/schooldesk-check-empty')
            if ([int]::TryParse($readyResult.Output.Trim(), [ref]$tableCount)) {
                $databaseReady = $true
                break
            }
        } catch {
            Start-Sleep -Seconds 2
        }
    }
    if (-not $databaseReady) { throw 'MySQL in the recovery copy did not become ready within two minutes.' }
    if ($tableCount -ne 0) {
        throw 'Restore stopped because the new recovery database is not empty.'
    }

    $import = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName $projectName `
        -Arguments @('exec', '-T', 'db', '/usr/local/bin/schooldesk-import') -InputFile $plainDump
    if ($import.Diagnostic.Trim()) { Write-Host $import.Diagnostic.Trim() }
    Write-Host 'The encrypted backup was imported into a new, separate Docker database volume.'

    @('SCHOOLDESK_ADMIN_USER=', 'SCHOOLDESK_ADMIN_NAME=', 'SCHOOLDESK_ADMIN_PASSWORD=') |
        Set-Content -LiteralPath (Join-Path $secretDirectory 'bootstrap.env') -Encoding ascii
    $application = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName $projectName -Arguments @('up', '-d', 'schooldesk')
    if ($application.Output) { Write-Host $application.Output.Trim() }
    $restoreSucceeded = $true
    Write-Host "Recovery copy is running at http://localhost:$Port. The original SchoolDesk database was not changed."
    Write-Host "Recovery project name: $projectName"
    Write-Host 'Keep the old deployment running until you have checked the restored students, classes, attendance, and reports.'
}
catch {
    if ($recoveryDatabaseStarted -and -not $restoreSucceeded) {
        try {
            $null = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName $projectName `
                -Arguments @('down', '--volumes', '--remove-orphans')
            Write-Warning 'The incomplete recovery copy was removed. The encrypted backup and original deployment are unchanged.'
        } catch {
            Write-Warning "Could not remove the incomplete recovery copy. Its Docker project is named $projectName."
        }
    }
    throw
}
finally {
    if ($passphraseBytes) { [System.Array]::Clear($passphraseBytes, 0, $passphraseBytes.Length) }
    if ($temporaryDirectory) { Remove-SchoolDeskPrivateTempDirectory $temporaryDirectory }
    if ($null -eq $oldPort) { Remove-Item Env:SCHOOLDESK_HTTP_PORT -ErrorAction SilentlyContinue }
    else { $env:SCHOOLDESK_HTTP_PORT = $oldPort }
}
