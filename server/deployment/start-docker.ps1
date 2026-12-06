$ErrorActionPreference = 'Stop'

$docker = Get-Command docker -ErrorAction SilentlyContinue
if (-not $docker) { throw 'Docker Desktop is required. Install it with Linux container support, then run this script again.' }
& docker compose version | Out-Null
if ($LASTEXITCODE -ne 0) { throw 'Docker Compose is not available. Update Docker Desktop and try again.' }

& (Join-Path $PSScriptRoot 'Initialize-Deployment.ps1')

$secretDirectory = Join-Path $PSScriptRoot 'secrets'
$bootstrapFile = Join-Path $secretDirectory 'bootstrap.env'
$temporaryAdminUsername = (Read-Host 'First administrator username (only used if the database has no users; Enter for schooladmin)').Trim()
if ([string]::IsNullOrWhiteSpace($temporaryAdminUsername)) { $temporaryAdminUsername = 'schooladmin' }
if ($temporaryAdminUsername -notmatch '^[A-Za-z0-9._-]{1,80}$') {
    throw 'Use 1–80 letters, numbers, periods, dashes, or underscores for the administrator username.'
}
$bytes = [byte[]]::new(24)
[System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
$temporaryAdminPassword = [Convert]::ToHexString($bytes).ToLowerInvariant()
[Array]::Clear($bytes, 0, $bytes.Length)

Push-Location $PSScriptRoot
try {
    @(
        "SCHOOLDESK_ADMIN_USER=$temporaryAdminUsername",
        'SCHOOLDESK_ADMIN_NAME=School Administrator',
        "SCHOOLDESK_ADMIN_PASSWORD=$temporaryAdminPassword"
    ) | Set-Content -LiteralPath $bootstrapFile -Encoding ascii

    & docker compose -p schooldesk up -d db
    if ($LASTEXITCODE -ne 0) { throw 'The MySQL container could not start.' }

    $databaseReady = $false
    for ($attempt = 0; $attempt -lt 60; $attempt++) {
        $tableCountText = & docker compose -p schooldesk exec -T db /usr/local/bin/schooldesk-check-empty 2>$null
        $tableCount = 0
        if ($LASTEXITCODE -eq 0 -and [int]::TryParse(($tableCountText -join '').Trim(), [ref]$tableCount)) {
            $databaseReady = $true
            break
        }
        Start-Sleep -Seconds 2
    }
    if (-not $databaseReady) { throw 'MySQL did not become ready within two minutes. Review the database container logs.' }

    & docker compose -p schooldesk build schooldesk
    if ($LASTEXITCODE -ne 0) { throw 'The SchoolDesk container image could not be built.' }

    $bootstrapOutput = & docker compose -p schooldesk run --rm --no-deps schooldesk --spring.main.web-application-type=none 2>&1
    $bootstrapExitCode = $LASTEXITCODE
    $bootstrapOutput | ForEach-Object { Write-Host $_ }
    if ($bootstrapExitCode -ne 0) { throw 'Database startup or initial administrator setup failed. Correct the displayed issue and run this script again.' }
    if ($bootstrapOutput -match 'SchoolDesk administrator account created from environment settings') {
        Write-Host ''
        Write-Host "First administrator: $temporaryAdminUsername"
        Write-Host "One-time password (save this now; it will not be saved in the deployment files): $temporaryAdminPassword"
        Write-Host 'Change this password immediately after the first sign-in.'
    } else {
        Write-Host 'An administrator already exists in this database. The one-time password was not used; sign in with the existing account.'
    }

    @('SCHOOLDESK_ADMIN_USER=', 'SCHOOLDESK_ADMIN_NAME=', 'SCHOOLDESK_ADMIN_PASSWORD=') |
        Set-Content -LiteralPath $bootstrapFile -Encoding ascii

    & docker compose -p schooldesk up -d schooldesk
    if ($LASTEXITCODE -ne 0) { throw 'The SchoolDesk app could not start. Review the app container logs.' }
    Write-Host 'SchoolDesk is running on this computer at http://localhost:8080.'
    Write-Host 'The app port is bound to localhost only. Put it behind a trusted HTTPS reverse proxy before school network access.'
} finally {
    @('SCHOOLDESK_ADMIN_USER=', 'SCHOOLDESK_ADMIN_NAME=', 'SCHOOLDESK_ADMIN_PASSWORD=') |
        Set-Content -LiteralPath $bootstrapFile -Encoding ascii
    $temporaryAdminPassword = $null
    Pop-Location
}
