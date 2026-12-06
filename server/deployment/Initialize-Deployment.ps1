$ErrorActionPreference = 'Stop'

$secretDirectory = Join-Path $PSScriptRoot 'secrets'
New-Item -ItemType Directory -Path $secretDirectory -Force | Out-Null

$secrets = @(
    'mysql_root_password',
    'schooldesk_migration_db_password',
    'schooldesk_app_db_password'
)
$existing = @($secrets | Where-Object { Test-Path -LiteralPath (Join-Path $secretDirectory $_) })
if ($existing.Count -gt 0 -and $existing.Count -lt $secrets.Count) {
    throw 'Some database secret files are missing. Restore the original protected secret files; do not generate replacements for an existing database.'
}

if ($existing.Count -eq 0) {
    $acl = Get-Acl -LiteralPath $secretDirectory
    $acl.SetAccessRuleProtection($true, $false)
    $inheritance = [System.Security.AccessControl.InheritanceFlags]::ContainerInherit -bor [System.Security.AccessControl.InheritanceFlags]::ObjectInherit
    $principals = @(
        [System.Security.Principal.WindowsIdentity]::GetCurrent().User,
        [System.Security.Principal.SecurityIdentifier]::new([System.Security.Principal.WellKnownSidType]::LocalSystemSid, $null),
        [System.Security.Principal.SecurityIdentifier]::new([System.Security.Principal.WellKnownSidType]::BuiltinAdministratorsSid, $null)
    )
    foreach ($principal in $principals) {
        $rule = [System.Security.AccessControl.FileSystemAccessRule]::new(
            $principal,
            [System.Security.AccessControl.FileSystemRights]::FullControl,
            $inheritance,
            [System.Security.AccessControl.PropagationFlags]::None,
            [System.Security.AccessControl.AccessControlType]::Allow
        )
        $acl.AddAccessRule($rule)
    }
    Set-Acl -LiteralPath $secretDirectory -AclObject $acl

    foreach ($name in $secrets) {
        $bytes = [byte[]]::new(32)
        [System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
        $value = [Convert]::ToHexString($bytes).ToLowerInvariant()
        Set-Content -LiteralPath (Join-Path $secretDirectory $name) -Value $value -NoNewline -Encoding ascii
        [Array]::Clear($bytes, 0, $bytes.Length)
        $value = $null
    }
}

$bootstrapFile = Join-Path $secretDirectory 'bootstrap.env'
if (-not (Test-Path -LiteralPath $bootstrapFile)) {
    @('SCHOOLDESK_ADMIN_USER=', 'SCHOOLDESK_ADMIN_NAME=', 'SCHOOLDESK_ADMIN_PASSWORD=') |
        Set-Content -LiteralPath $bootstrapFile -Encoding ascii
}

Write-Host 'Protected database secrets are ready. Keep the server\deployment\secrets folder private and include it in encrypted backups.'
