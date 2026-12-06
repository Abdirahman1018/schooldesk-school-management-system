[CmdletBinding()]
param([string]$BackupDirectory = (Join-Path $PSScriptRoot 'backups'))

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Encrypted backups require PowerShell 7 or later. Start this script with pwsh.' }
Import-Module (Join-Path $PSScriptRoot 'SchoolDeskMaintenance.psm1') -Force

$temporaryDirectory = $null
$encryptedPartial = $null
$connection = $null
$passphraseBytes = $null
try {
    $dumpProgram = Get-SchoolDeskMysqlProgram 'mysqldump.exe'
    $connection = Read-SchoolDeskConnection
    $passphraseBytes = Read-SchoolDeskBackupPassphrase -Confirm
    $temporaryDirectory = New-SchoolDeskPrivateTempDirectory
    $optionFile = New-SchoolDeskMysqlOptionFile -Connection $connection -Directory $temporaryDirectory
    [void][System.IO.Directory]::CreateDirectory([System.IO.Path]::GetFullPath($BackupDirectory))

    $timestamp = [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmssZ')
    $backupName = "SchoolDesk-$($connection.Database)-$timestamp.sdbk"
    $finalPath = Join-Path ([System.IO.Path]::GetFullPath($BackupDirectory)) $backupName
    $encryptedPartial = "$finalPath.partial"
    $plainDump = Join-Path $temporaryDirectory 'database.sql'
    [void](Invoke-SchoolDeskMysql -Program $dumpProgram -OptionFile $optionFile -Arguments @(
        '--single-transaction', '--quick', '--hex-blob', '--no-tablespaces', '--set-gtid-purged=OFF',
        "--result-file=$plainDump", $connection.Database))

    if (-not (Test-Path -LiteralPath $plainDump -PathType Leaf) -or (Get-Item -LiteralPath $plainDump).Length -eq 0) {
        throw 'mysqldump did not create a complete SQL backup.'
    }
    Protect-SchoolDeskSqlBackup -InputPath $plainDump -OutputPath $encryptedPartial -PassphraseBytes $passphraseBytes
    $passphraseBytes = $null
    Move-Item -LiteralPath $encryptedPartial -Destination $finalPath
    $encryptedPartial = $null
    $hash = Get-FileHash -LiteralPath $finalPath -Algorithm SHA256
    Write-Host "Encrypted database backup created: $finalPath"
    Write-Host "SHA-256: $($hash.Hash)"
    Write-Host 'Store the passphrase separately from this file. SchoolDesk cannot recover it.'
}
finally {
    if ($passphraseBytes) { [System.Array]::Clear($passphraseBytes, 0, $passphraseBytes.Length) }
    if ($connection -and $connection.Password) { $connection.Password.Dispose() }
    if ($encryptedPartial -and (Test-Path -LiteralPath $encryptedPartial)) { Remove-Item -LiteralPath $encryptedPartial -Force }
    if ($temporaryDirectory) { Remove-SchoolDeskPrivateTempDirectory $temporaryDirectory }
}
