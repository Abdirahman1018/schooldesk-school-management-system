[CmdletBinding()]
param([Parameter(Mandatory)][string]$BackupFile)

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Encrypted restore requires PowerShell 7 or later. Start this script with pwsh.' }
Import-Module (Join-Path $PSScriptRoot 'SchoolDeskMaintenance.psm1') -Force

$temporaryDirectory = $null
$connection = $null
$passphraseBytes = $null
$restoreStarted = $false
try {
    $mysqlProgram = Get-SchoolDeskMysqlProgram 'mysql.exe'
    $backupPath = (Resolve-Path -LiteralPath $BackupFile -ErrorAction Stop).Path
    $connection = Read-SchoolDeskConnection
    Write-Host "The target database must already exist and contain no tables or views: $($connection.Database)"
    $confirmation = Read-Host "Type $($connection.Database) to confirm this empty restore target"
    if ($confirmation -cne $connection.Database) { throw 'Restore cancelled because the database name did not match.' }
    $passphraseBytes = Read-SchoolDeskBackupPassphrase
    $temporaryDirectory = New-SchoolDeskPrivateTempDirectory
    $optionFile = New-SchoolDeskMysqlOptionFile -Connection $connection -Directory $temporaryDirectory
    $plainDump = Join-Path $temporaryDirectory 'verified-database.sql'

    Unprotect-SchoolDeskSqlBackup -InputPath $backupPath -OutputPath $plainDump -PassphraseBytes $passphraseBytes
    $passphraseBytes = $null
    $query = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = '$($connection.Database)'"
    $tableCountResult = Invoke-SchoolDeskMysql -Program $mysqlProgram -OptionFile $optionFile -Arguments @(
        '--batch', '--skip-column-names', "--execute=$query")
    $tableCountText = $tableCountResult.Output.Trim()
    $tableCount = 0
    if (-not [int]::TryParse($tableCountText, [ref]$tableCount) -or $tableCount -ne 0) {
        throw 'Restore stopped: the target database is not empty or its table count could not be verified.'
    }

    $restoreStarted = $true
    [void](Invoke-SchoolDeskMysql -Program $mysqlProgram -OptionFile $optionFile -Arguments @(
        '--binary-mode=1', "--database=$($connection.Database)") -InputFile $plainDump)
    Write-Host "Restore completed into the empty database '$($connection.Database)'."
    Write-Host 'Start SchoolDesk only after the restore completed successfully.'
}
catch {
    if ($restoreStarted) {
        Write-Warning 'The SQL import may have stopped partway through. Keep the app stopped and inspect the target database before trying again.'
    }
    throw
}
finally {
    if ($passphraseBytes) { [System.Array]::Clear($passphraseBytes, 0, $passphraseBytes.Length) }
    if ($connection -and $connection.Password) { $connection.Password.Dispose() }
    if ($temporaryDirectory) { Remove-SchoolDeskPrivateTempDirectory $temporaryDirectory }
}
