param(
    [ValidateRange(1024, 65535)]
    [int] $Port = 8080
)

$ErrorActionPreference = 'Stop'

$portListener = Get-NetTCPConnection -LocalPort $Port -State Listen -ErrorAction SilentlyContinue | Select-Object -First 1
if ($portListener) {
    Write-Host "Port $Port is already in use. Open http://localhost:$Port in your browser first." -ForegroundColor Yellow
    Write-Host "If that is not SchoolDesk, choose another port, for example: .\start-local.ps1 -Port 8081"
    return
}

function ConvertFrom-SecureInput([securestring] $Value) {
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Value)
    try { [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer) }
    finally { [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer) }
}

$mavenCommand = Get-Command mvn -ErrorAction SilentlyContinue
if ($mavenCommand) {
    $maven = $mavenCommand.Source
} else {
    $defaultMaven = 'C:\Program Files\Apache NetBeans\java\maven\bin\mvn.cmd'
    if (-not (Test-Path -LiteralPath $defaultMaven)) {
        throw 'Maven was not found. Install Maven or Apache NetBeans, then try again.'
    }
    $maven = $defaultMaven
}

$env:SCHOOLDESK_DB_URL = Read-Host 'MySQL URL [jdbc:mysql://localhost:3306/schooldesk?serverTimezone=UTC]'
if ([string]::IsNullOrWhiteSpace($env:SCHOOLDESK_DB_URL)) { $env:SCHOOLDESK_DB_URL = 'jdbc:mysql://localhost:3306/schooldesk?serverTimezone=UTC' }
$env:SCHOOLDESK_DB_USER = Read-Host 'MySQL username [schooldesk_app]'
if ([string]::IsNullOrWhiteSpace($env:SCHOOLDESK_DB_USER)) { $env:SCHOOLDESK_DB_USER = 'schooldesk_app' }
do {
    $secureDatabasePassword = Read-Host 'MySQL password (typing is hidden)' -AsSecureString
    if ($secureDatabasePassword.Length -eq 0) {
        Write-Host 'No password was entered. Type the MySQL schooldesk_app password even though it will not appear, then press Enter.' -ForegroundColor Yellow
    }
} while ($secureDatabasePassword.Length -eq 0)
$env:SCHOOLDESK_DB_PASSWORD = ConvertFrom-SecureInput $secureDatabasePassword
$env:SCHOOLDESK_SCHOOL_NAME = Read-Host 'School name [Sample School]'
if ([string]::IsNullOrWhiteSpace($env:SCHOOLDESK_SCHOOL_NAME)) { $env:SCHOOLDESK_SCHOOL_NAME = 'Sample School' }
$env:SCHOOLDESK_ADMIN_USER = Read-Host 'First administrator username (leave blank if already set up)'
$env:SCHOOLDESK_ADMIN_NAME = Read-Host 'Administrator display name [School Administrator]'
if ([string]::IsNullOrWhiteSpace($env:SCHOOLDESK_ADMIN_NAME)) { $env:SCHOOLDESK_ADMIN_NAME = 'School Administrator' }
$env:SCHOOLDESK_ADMIN_PASSWORD = ConvertFrom-SecureInput (Read-Host 'First administrator password (14+ characters; leave blank if already set up)' -AsSecureString)
$env:SCHOOLDESK_COOKIE_SECURE = 'false'
$env:SCHOOLDESK_CURRENCY = 'GBP'
$env:SCHOOLDESK_PORT = [string]$Port

try {
    $localRepository = Join-Path $PSScriptRoot '.m2\repository'
    $startupLog = Join-Path $env:TEMP ("schooldesk-startup-{0}.log" -f (Get-Date -Format 'yyyyMMdd-HHmmss'))
    Write-Host "Startup output is also being saved to: $startupLog"
    & $maven "-Dmaven.repo.local=$localRepository" spring-boot:run 2>&1 | Tee-Object -FilePath $startupLog
    $mavenExitCode = $LASTEXITCODE
    if ($mavenExitCode -ne 0) {
        throw "SchoolDesk stopped with Maven exit code $mavenExitCode. Startup details were saved to $startupLog."
    }
} finally {
    Remove-Item Env:SCHOOLDESK_DB_URL -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_DB_USER -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_DB_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_SCHOOL_NAME -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_ADMIN_USER -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_ADMIN_NAME -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_ADMIN_PASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_COOKIE_SECURE -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_CURRENCY -ErrorAction SilentlyContinue
    Remove-Item Env:SCHOOLDESK_PORT -ErrorAction SilentlyContinue
}
