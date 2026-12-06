[CmdletBinding()]
param([string]$BackupDirectory = (Join-Path $PSScriptRoot 'backups'))

$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
if ($PSVersionTable.PSVersion.Major -lt 7) { throw 'Encrypted backups require PowerShell 7 or later. Start this script with pwsh.' }
Import-Module (Join-Path $PSScriptRoot 'SchoolDeskMaintenance.psm1') -Force

$composeFile = Join-Path $PSScriptRoot '..\deployment\compose.yaml'
$temporaryDirectory = $null
$encryptedPartial = $null
$passphraseBytes = $null
try {
    $passphraseBytes = Read-SchoolDeskBackupPassphrase -Confirm
    $temporaryDirectory = New-SchoolDeskPrivateTempDirectory
    [void][System.IO.Directory]::CreateDirectory([System.IO.Path]::GetFullPath($BackupDirectory))

    $timestamp = [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmssfffZ')
    $backupName = "SchoolDesk-schooldesk-$timestamp.sdbk"
    $finalPath = Join-Path ([System.IO.Path]::GetFullPath($BackupDirectory)) $backupName
    $encryptedPartial = "$finalPath.partial"
    $plainDump = Join-Path $temporaryDirectory 'database.sql'
    $dump = Invoke-SchoolDeskDocker -ComposeFile $composeFile -ProjectName 'schooldesk' `
        -Arguments @('exec', '-T', 'db', '/usr/local/bin/schooldesk-dump') -OutputFile $plainDump

    if (-not (Test-Path -LiteralPath $plainDump -PathType Leaf) -or (Get-Item -LiteralPath $plainDump).Length -eq 0) {
        throw 'The Docker MySQL service did not produce a complete SQL backup.'
    }
    Protect-SchoolDeskSqlBackup -InputPath $plainDump -OutputPath $encryptedPartial -PassphraseBytes $passphraseBytes
    $passphraseBytes = $null
    Move-Item -LiteralPath $encryptedPartial -Destination $finalPath
    $encryptedPartial = $null
    $hash = Get-FileHash -LiteralPath $finalPath -Algorithm SHA256
    Write-Host "Encrypted Docker database backup created: $finalPath"
    Write-Host "SHA-256: $($hash.Hash)"
    Write-Host 'Store the passphrase and deployment secret files separately from this backup.'
}
finally {
    if ($passphraseBytes) { [System.Array]::Clear($passphraseBytes, 0, $passphraseBytes.Length) }
    if ($encryptedPartial -and (Test-Path -LiteralPath $encryptedPartial)) { Remove-Item -LiteralPath $encryptedPartial -Force }
    if ($temporaryDirectory) { Remove-SchoolDeskPrivateTempDirectory $temporaryDirectory }
}
