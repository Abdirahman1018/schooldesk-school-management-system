Set-StrictMode -Version Latest

$script:BackupMagic = [System.Text.Encoding]::ASCII.GetBytes('SDBK0001')
$script:BackupHeaderLength = 32
$script:BackupTagLength = 16
$script:BackupChunkLength = 1048576
$script:BackupKdfIterations = 600000

function Get-SchoolDeskMysqlProgram {
    [CmdletBinding()]
    param([Parameter(Mandatory)][ValidateSet('mysql.exe', 'mysqldump.exe')][string]$Name)

    $command = Get-Command $Name -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if ($command) { return $command.Source }
    if ($env:MYSQL_BIN) {
        $candidate = Join-Path $env:MYSQL_BIN $Name
        if (Test-Path -LiteralPath $candidate -PathType Leaf) { return (Resolve-Path -LiteralPath $candidate).Path }
    }
    foreach ($root in @('C:\Program Files\MySQL', 'C:\Program Files (x86)\MySQL')) {
        if (-not (Test-Path -LiteralPath $root -PathType Container)) { continue }
        foreach ($serverFolder in (Get-ChildItem -LiteralPath $root -Directory -Filter 'MySQL Server *' -ErrorAction SilentlyContinue)) {
            $candidate = Join-Path $serverFolder.FullName "bin\$Name"
            if (Test-Path -LiteralPath $candidate -PathType Leaf) { return $candidate }
        }
    }
    throw "Could not find $Name. Add the MySQL Server bin folder to PATH or set MYSQL_BIN to that folder."
}

function Read-SchoolDeskConnection {
    [CmdletBinding()]
    param()
    $hostName = Read-Host 'MySQL host [localhost]'
    if ([string]::IsNullOrWhiteSpace($hostName)) { $hostName = 'localhost' }
    if ($hostName -match '[\r\n]') { throw 'The MySQL host must be one line.' }
    $portText = Read-Host 'MySQL port [3306]'
    if ([string]::IsNullOrWhiteSpace($portText)) { $portText = '3306' }
    $port = 0
    if (-not [int]::TryParse($portText, [ref]$port) -or $port -lt 1 -or $port -gt 65535) { throw 'Enter a MySQL port from 1 to 65535.' }
    $database = Read-Host 'SchoolDesk database name [schooldesk]'
    if ([string]::IsNullOrWhiteSpace($database)) { $database = 'schooldesk' }
    if ($database -notmatch '^[A-Za-z0-9_]{1,64}$') { throw 'Database names can use only letters, numbers, and underscores (up to 64 characters).' }
    $username = Read-Host 'MySQL username'
    if ([string]::IsNullOrWhiteSpace($username) -or $username -match '[\r\n]') { throw 'Enter a one-line MySQL username.' }
    $password = Read-Host 'MySQL password (input is hidden)' -AsSecureString
    if ($password.Length -eq 0) { throw 'A MySQL password is required.' }
    [pscustomobject]@{ Host = $hostName; Port = $port; Database = $database; Username = $username; Password = $password }
}

function New-SchoolDeskPrivateTempDirectory {
    [CmdletBinding()]
    param()
    $path = Join-Path ([System.IO.Path]::GetTempPath()) ('schooldesk-' + [guid]::NewGuid().ToString('N'))
    $identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().User
    $acl = [System.Security.AccessControl.DirectorySecurity]::new()
    $acl.SetAccessRuleProtection($true, $false)
    $acl.SetOwner($identity)
    $rule = [System.Security.AccessControl.FileSystemAccessRule]::new(
        $identity,
        [System.Security.AccessControl.FileSystemRights]::FullControl,
        ([System.Security.AccessControl.InheritanceFlags]::ContainerInherit -bor [System.Security.AccessControl.InheritanceFlags]::ObjectInherit),
        [System.Security.AccessControl.PropagationFlags]::None,
        [System.Security.AccessControl.AccessControlType]::Allow)
    $acl.AddAccessRule($rule)
    [void][System.IO.Directory]::CreateDirectory($path, $acl)
    return $path
}

function Remove-SchoolDeskPrivateTempDirectory {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$Path)
    $tempRoot = [System.IO.Path]::GetFullPath([System.IO.Path]::GetTempPath())
    $fullPath = [System.IO.Path]::GetFullPath($Path)
    if (-not $fullPath.StartsWith($tempRoot, [System.StringComparison]::OrdinalIgnoreCase) -or
        [System.IO.Path]::GetFileName($fullPath) -notmatch '^schooldesk-[0-9a-f]{32}$') {
        throw 'Refusing to remove a path that is not a SchoolDesk temporary directory.'
    }
    if (Test-Path -LiteralPath $fullPath) { Remove-Item -LiteralPath $fullPath -Recurse -Force }
}

function ConvertTo-SchoolDeskOptionValue {
    param([Parameter(Mandatory)][string]$Value)
    if ($Value -match '[\r\n]') { throw 'MySQL option values cannot contain line breaks.' }
    return '"' + $Value.Replace('\', '\\').Replace('"', '\"') + '"'
}

function ConvertFrom-SchoolDeskSecureString {
    param([Parameter(Mandatory)][System.Security.SecureString]$SecureString)
    $pointer = [System.Runtime.InteropServices.Marshal]::SecureStringToGlobalAllocUnicode($SecureString)
    $characters = [char[]]::new($SecureString.Length)
    try {
        [System.Runtime.InteropServices.Marshal]::Copy($pointer, $characters, 0, $characters.Length)
        return -join $characters
    }
    finally {
        [System.Array]::Clear($characters, 0, $characters.Length)
        [System.Runtime.InteropServices.Marshal]::ZeroFreeGlobalAllocUnicode($pointer)
    }
}

function New-SchoolDeskMysqlOptionFile {
    [CmdletBinding()]
    param([Parameter(Mandatory)]$Connection, [Parameter(Mandatory)][string]$Directory)
    $plainPassword = ConvertFrom-SchoolDeskSecureString $Connection.Password
    try {
        $lines = @(
            '[client]',
            'host=' + (ConvertTo-SchoolDeskOptionValue $Connection.Host),
            'port=' + $Connection.Port,
            'user=' + (ConvertTo-SchoolDeskOptionValue $Connection.Username),
            'password=' + (ConvertTo-SchoolDeskOptionValue $plainPassword),
            'default-character-set=utf8mb4'
        )
        $path = Join-Path $Directory 'mysql-client.cnf'
        [System.IO.File]::WriteAllText($path, ($lines -join "`n") + "`n", [System.Text.UTF8Encoding]::new($false))
        return $path
    }
    finally { $plainPassword = $null }
}

function Invoke-SchoolDeskMysql {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$Program,
        [Parameter(Mandatory)][string]$OptionFile,
        [Parameter(Mandatory)][string[]]$Arguments,
        [string]$InputFile
    )
    $startInfo = [System.Diagnostics.ProcessStartInfo]::new()
    $startInfo.FileName = $Program
    $startInfo.UseShellExecute = $false
    $startInfo.RedirectStandardInput = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    $startInfo.CreateNoWindow = $true
    $startInfo.ArgumentList.Add("--defaults-extra-file=$OptionFile")
    foreach ($argument in $Arguments) { $startInfo.ArgumentList.Add([string]$argument) }
    $process = [System.Diagnostics.Process]::new()
    $process.StartInfo = $startInfo
    $source = $null
    try {
        if (-not $process.Start()) { throw "Could not start $Program." }
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()
        if ($InputFile) {
            $source = [System.IO.File]::OpenRead($InputFile)
            $source.CopyTo($process.StandardInput.BaseStream)
        }
        $process.StandardInput.Close()
        $process.WaitForExit()
        $stdout = $stdoutTask.GetAwaiter().GetResult()
        $stderr = $stderrTask.GetAwaiter().GetResult()
        if ($process.ExitCode -ne 0) { throw "MySQL tool failed with exit code $($process.ExitCode). $stderr" }
        return [pscustomobject]@{ Output = $stdout; Diagnostic = $stderr }
    }
    finally {
        if ($source) { $source.Dispose() }
        $process.Dispose()
    }
}

function Invoke-SchoolDeskDocker {
    [CmdletBinding()]
    param(
        [Parameter(Mandatory)][string]$ComposeFile,
        [Parameter(Mandatory)][ValidatePattern('^[a-z0-9][a-z0-9_-]{0,62}$')][string]$ProjectName,
        [Parameter(Mandatory)][string[]]$Arguments,
        [string]$InputFile,
        [string]$OutputFile
    )
    if ($InputFile -and $OutputFile) { throw 'Docker stream input and output files cannot be used together.' }
    $docker = Get-Command docker -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
    if (-not $docker) { throw 'Docker was not found. Install Docker Desktop with Linux container support.' }
    $composePath = (Resolve-Path -LiteralPath $ComposeFile -ErrorAction Stop).Path
    $startInfo = [System.Diagnostics.ProcessStartInfo]::new()
    $startInfo.FileName = $docker.Source
    $startInfo.WorkingDirectory = [System.IO.Path]::GetDirectoryName($composePath)
    $startInfo.UseShellExecute = $false
    $startInfo.CreateNoWindow = $true
    $startInfo.RedirectStandardInput = $true
    $startInfo.RedirectStandardOutput = $true
    $startInfo.RedirectStandardError = $true
    foreach ($argument in @('compose', '-f', $composePath, '-p', $ProjectName) + $Arguments) {
        $startInfo.ArgumentList.Add([string]$argument)
    }

    $process = [System.Diagnostics.Process]::new()
    $process.StartInfo = $startInfo
    $source = $null
    $destination = $null
    try {
        if (-not $process.Start()) { throw 'Could not start Docker Compose.' }
        $stderrTask = $process.StandardError.ReadToEndAsync()
        $stdoutTask = $null
        if ($OutputFile) {
            $destination = [System.IO.FileStream]::new(
                $OutputFile, [System.IO.FileMode]::CreateNew, [System.IO.FileAccess]::Write, [System.IO.FileShare]::None)
            $process.StandardOutput.BaseStream.CopyTo($destination)
            $destination.Flush($true)
            $destination.Dispose()
            $destination = $null
        } else {
            $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        }
        if ($InputFile) {
            $source = [System.IO.File]::OpenRead($InputFile)
            $source.CopyTo($process.StandardInput.BaseStream)
        }
        $process.StandardInput.Close()
        $process.WaitForExit()
        $stdout = if ($stdoutTask) { $stdoutTask.GetAwaiter().GetResult() } else { '' }
        $stderr = $stderrTask.GetAwaiter().GetResult()
        if ($process.ExitCode -ne 0) {
            throw "Docker Compose failed with exit code $($process.ExitCode). $($stderr.Trim())"
        }
        return [pscustomobject]@{ Output = $stdout; Diagnostic = $stderr }
    }
    catch {
        if ($process -and -not $process.HasExited) {
            try {
                $process.Kill($true)
                $process.WaitForExit()
            } catch { }
        }
        throw
    }
    finally {
        if ($source) { $source.Dispose() }
        if ($destination) { $destination.Dispose() }
        if ($process) { $process.Dispose() }
    }
}

function Get-SchoolDeskSecureBytes {
    param([Parameter(Mandatory)][System.Security.SecureString]$SecureString)
    $pointer = [System.Runtime.InteropServices.Marshal]::SecureStringToGlobalAllocUnicode($SecureString)
    $characters = [char[]]::new($SecureString.Length)
    try {
        [System.Runtime.InteropServices.Marshal]::Copy($pointer, $characters, 0, $characters.Length)
        return ,([System.Text.Encoding]::UTF8.GetBytes($characters))
    }
    finally {
        [System.Array]::Clear($characters, 0, $characters.Length)
        [System.Runtime.InteropServices.Marshal]::ZeroFreeGlobalAllocUnicode($pointer)
    }
}

function Read-SchoolDeskBackupPassphrase {
    [CmdletBinding()]
    param([switch]$Confirm)
    $secret = Read-Host 'Backup encryption passphrase (input is hidden; use at least 16 characters)' -AsSecureString
    if ($secret.Length -lt 16) { throw 'Use a backup passphrase with at least 16 characters.' }
    $secretBytes = Get-SchoolDeskSecureBytes $secret
    if ($Confirm) {
        $confirmation = Read-Host 'Type the passphrase again' -AsSecureString
        $confirmationBytes = Get-SchoolDeskSecureBytes $confirmation
        try {
            if (-not [System.Security.Cryptography.CryptographicOperations]::FixedTimeEquals($secretBytes, $confirmationBytes)) {
                [System.Array]::Clear($secretBytes, 0, $secretBytes.Length)
                throw 'The passphrases did not match.'
            }
        }
        finally { [System.Array]::Clear($confirmationBytes, 0, $confirmationBytes.Length) }
    }
    return ,$secretBytes
}

function Read-SchoolDeskExactly {
    param([Parameter(Mandatory)][System.IO.Stream]$Stream, [Parameter(Mandatory)][byte[]]$Buffer, [Parameter(Mandatory)][int]$Count)
    $offset = 0
    while ($offset -lt $Count) {
        $read = $Stream.Read($Buffer, $offset, $Count - $offset)
        if ($read -eq 0) { throw 'The encrypted backup is truncated or incomplete.' }
        $offset += $read
    }
}

function Get-SchoolDeskCounterBytes {
    param([Parameter(Mandatory)][long]$Counter)
    $bytes = [System.BitConverter]::GetBytes([uint64]$Counter)
    if ([System.BitConverter]::IsLittleEndian) { [System.Array]::Reverse($bytes) }
    return ,$bytes
}

function Get-SchoolDeskNonce {
    param([Parameter(Mandatory)][byte[]]$Prefix, [Parameter(Mandatory)][long]$Counter)
    $nonce = [byte[]]::new(12)
    [System.Array]::Copy($Prefix, 0, $nonce, 0, 4)
    $counterBytes = Get-SchoolDeskCounterBytes $Counter
    [System.Array]::Copy($counterBytes, 0, $nonce, 4, 8)
    return ,$nonce
}

function Get-SchoolDeskAad {
    param([Parameter(Mandatory)][byte[]]$Header, [Parameter(Mandatory)][long]$Counter, [Parameter(Mandatory)][byte[]]$LengthBytes)
    $aad = [byte[]]::new(44)
    [System.Array]::Copy($Header, 0, $aad, 0, 32)
    $counterBytes = Get-SchoolDeskCounterBytes $Counter
    [System.Array]::Copy($counterBytes, 0, $aad, 32, 8)
    [System.Array]::Copy($LengthBytes, 0, $aad, 40, 4)
    return ,$aad
}

function Protect-SchoolDeskSqlBackup {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$InputPath, [Parameter(Mandatory)][string]$OutputPath, [Parameter(Mandatory)][byte[]]$PassphraseBytes)
    $salt = [byte[]]::new(16)
    $noncePrefix = [byte[]]::new(4)
    [System.Security.Cryptography.RandomNumberGenerator]::Fill($salt)
    [System.Security.Cryptography.RandomNumberGenerator]::Fill($noncePrefix)
    $header = [byte[]]::new($script:BackupHeaderLength)
    [System.Array]::Copy($script:BackupMagic, 0, $header, 0, 8)
    [System.Array]::Copy($salt, 0, $header, 8, 16)
    [System.Array]::Copy($noncePrefix, 0, $header, 24, 4)
    $iterationBytes = [System.BitConverter]::GetBytes([int]$script:BackupKdfIterations)
    [System.Array]::Copy($iterationBytes, 0, $header, 28, 4)
    $source = $null; $destination = $null; $deriver = $null; $aes = $null; $key = $null
    try {
        $deriver = [System.Security.Cryptography.Rfc2898DeriveBytes]::new(
            $PassphraseBytes, $salt, $script:BackupKdfIterations, [System.Security.Cryptography.HashAlgorithmName]::SHA256)
        [byte[]]$key = $deriver.GetBytes(32)
        $aes = [System.Security.Cryptography.AesGcm]::new($key, $script:BackupTagLength)
        $source = [System.IO.File]::OpenRead($InputPath)
        if ($source.Length -eq 0) { throw 'The SQL backup is empty; refusing to encrypt it.' }
        $destination = [System.IO.File]::Create($OutputPath)
        $destination.Write($header, 0, $header.Length)
        $buffer = [byte[]]::new($script:BackupChunkLength)
        $counter = [long]0
        while (($read = $source.Read($buffer, 0, $buffer.Length)) -gt 0) {
            $plain = [byte[]]::new($read)
            [System.Array]::Copy($buffer, 0, $plain, 0, $read)
            $cipher = [byte[]]::new($read)
            $tag = [byte[]]::new($script:BackupTagLength)
            $lengthBytes = [System.BitConverter]::GetBytes([int]$read)
            $nonce = Get-SchoolDeskNonce $noncePrefix $counter
            $aad = Get-SchoolDeskAad $header $counter $lengthBytes
            $aes.Encrypt($nonce, $plain, $cipher, $tag, $aad)
            $destination.Write($lengthBytes, 0, 4)
            $destination.Write($cipher, 0, $cipher.Length)
            $destination.Write($tag, 0, $tag.Length)
            [System.Array]::Clear($plain, 0, $plain.Length)
            $counter++
        }
        $empty = [byte[]]::new(0)
        $endLength = [System.BitConverter]::GetBytes([int]0)
        $endTag = [byte[]]::new($script:BackupTagLength)
        $endNonce = Get-SchoolDeskNonce $noncePrefix $counter
        $endAad = Get-SchoolDeskAad $header $counter $endLength
        $aes.Encrypt($endNonce, $empty, $empty, $endTag, $endAad)
        $destination.Write($endLength, 0, 4)
        $destination.Write($endTag, 0, $endTag.Length)
        $destination.Flush($true)
    }
    finally {
        if ($source) { $source.Dispose() }; if ($destination) { $destination.Dispose() }
        if ($aes) { $aes.Dispose() }; if ($deriver) { $deriver.Dispose() }
        if ($key) { [System.Array]::Clear($key, 0, $key.Length) }
        [System.Array]::Clear($PassphraseBytes, 0, $PassphraseBytes.Length)
    }
}

function Unprotect-SchoolDeskSqlBackup {
    [CmdletBinding()]
    param([Parameter(Mandatory)][string]$InputPath, [Parameter(Mandatory)][string]$OutputPath, [Parameter(Mandatory)][byte[]]$PassphraseBytes)
    $source = $null; $destination = $null; $deriver = $null; $aes = $null; $key = $null
    try {
        $source = [System.IO.File]::OpenRead($InputPath)
        $header = [byte[]]::new($script:BackupHeaderLength)
        Read-SchoolDeskExactly $source $header $header.Length
        $actualMagic = [System.Convert]::ToHexString($header, 0, 8)
        $expectedMagic = [System.Convert]::ToHexString($script:BackupMagic)
        if ($actualMagic -ne $expectedMagic) { throw 'This is not a supported SchoolDesk encrypted backup.' }
        $salt = [byte[]]::new(16); $noncePrefix = [byte[]]::new(4)
        [System.Array]::Copy($header, 8, $salt, 0, 16)
        [System.Array]::Copy($header, 24, $noncePrefix, 0, 4)
        $iterations = [System.BitConverter]::ToInt32($header, 28)
        if ($iterations -lt 100000 -or $iterations -gt 2000000) { throw 'The backup uses an unsupported encryption setting.' }
        $deriver = [System.Security.Cryptography.Rfc2898DeriveBytes]::new(
            $PassphraseBytes, $salt, $iterations, [System.Security.Cryptography.HashAlgorithmName]::SHA256)
        [byte[]]$key = $deriver.GetBytes(32)
        $aes = [System.Security.Cryptography.AesGcm]::new($key, $script:BackupTagLength)
        $destination = [System.IO.File]::Create($OutputPath)
        $counter = [long]0; $finished = $false
        while (-not $finished) {
            $lengthBytes = [byte[]]::new(4)
            $first = $source.ReadByte()
            if ($first -lt 0) { throw 'The backup has no authenticated end marker.' }
            $lengthBytes[0] = [byte]$first
            $remainingLength = [byte[]]::new(3)
            Read-SchoolDeskExactly $source $remainingLength 3
            [System.Array]::Copy($remainingLength, 0, $lengthBytes, 1, 3)
            $length = [System.BitConverter]::ToInt32($lengthBytes, 0)
            if ($length -lt 0 -or $length -gt $script:BackupChunkLength) { throw 'The backup contains an invalid data block.' }
            $cipher = [byte[]]::new($length)
            if ($length -gt 0) { Read-SchoolDeskExactly $source $cipher $length }
            $tag = [byte[]]::new($script:BackupTagLength)
            Read-SchoolDeskExactly $source $tag $tag.Length
            $plain = [byte[]]::new($length)
            $nonce = Get-SchoolDeskNonce $noncePrefix $counter
            $aad = Get-SchoolDeskAad $header $counter $lengthBytes
            $aes.Decrypt($nonce, $cipher, $tag, $plain, $aad)
            if ($length -eq 0) {
                if ($source.ReadByte() -ne -1) { throw 'The backup has data after its authenticated end marker.' }
                $finished = $true
            }
            else {
                $destination.Write($plain, 0, $plain.Length)
                [System.Array]::Clear($plain, 0, $plain.Length)
                $counter++
            }
        }
        $destination.Flush($true)
    }
    finally {
        if ($source) { $source.Dispose() }; if ($destination) { $destination.Dispose() }
        if ($aes) { $aes.Dispose() }; if ($deriver) { $deriver.Dispose() }
        if ($key) { [System.Array]::Clear($key, 0, $key.Length) }
        [System.Array]::Clear($PassphraseBytes, 0, $PassphraseBytes.Length)
    }
}

Export-ModuleMember -Function Get-SchoolDeskMysqlProgram, Read-SchoolDeskConnection, New-SchoolDeskPrivateTempDirectory, Remove-SchoolDeskPrivateTempDirectory, New-SchoolDeskMysqlOptionFile, Invoke-SchoolDeskMysql, Invoke-SchoolDeskDocker, Read-SchoolDeskBackupPassphrase, Protect-SchoolDeskSqlBackup, Unprotect-SchoolDeskSqlBackup
