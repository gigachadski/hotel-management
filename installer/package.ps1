# =====================================================================
#  Створення інсталяційної версії вебзастосунку готелю.
#
#  Результат у теці dist/:
#    hotel-management-1.0.0.zip              — jar + скрипти запуску (потрібна Java 21+)
#    HotelManagement-1.0.0-windows.zip       — версія з вбудованим середовищем Java та HotelManagement.exe
#                                              (створюється, якщо доступний jpackage з JDK)
#
#  Використання:  powershell -ExecutionPolicy Bypass -File installer/package.ps1 [-NoBuild] [-SkipTests]
# =====================================================================
param([switch]$NoBuild, [switch]$SkipTests)
$ErrorActionPreference = 'Stop'
$version = '1.0.0'
$root = Split-Path $PSScriptRoot -Parent
$dist = Join-Path $root 'dist'
$jar = Join-Path $root 'backend/target/hotel-management.jar'
$utf8 = New-Object System.Text.UTF8Encoding($false)

if (-not $NoBuild) {
    $buildArgs = @{}
    if ($SkipTests) { $buildArgs['SkipTests'] = $true }
    & (Join-Path $root 'build.ps1') @buildArgs
}
if (-not (Test-Path $jar)) { throw "Не знайдено $jar. Спершу виконайте build.ps1" }

function New-Secret([int]$bytes) {
    $buffer = New-Object byte[] $bytes
    [System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($buffer)
    return [Convert]::ToBase64String($buffer).TrimEnd('=').Replace('+', '-').Replace('/', '_')
}

function Write-Text([string]$path, [string]$content, [switch]$Crlf) {
    $text = $content -replace "`r`n", "`n"
    if ($Crlf) { $text = $text -replace "`n", "`r`n" }
    [System.IO.File]::WriteAllText($path, $text, $utf8)
}

# Спільний вміст пакета: конфігурація з унікальними секретами, інструкція, скрипти
function Copy-PackageFiles([string]$target, [switch]$WithScripts) {
    New-Item -ItemType Directory -Force (Join-Path $target 'config') | Out-Null
    $config = Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'templates/application.yml')
    $config = $config.Replace('__JWT_SECRET__', (New-Secret 48)).Replace('__PAYMENT_SECRET__', (New-Secret 32))
    Write-Text (Join-Path $target 'config/application.yml') $config
    Write-Text (Join-Path $target 'README.txt') (Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'templates/README.txt')) -Crlf
    if ($WithScripts) {
        Write-Text (Join-Path $target 'start.bat') (Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'templates/start.bat')) -Crlf
        Write-Text (Join-Path $target 'start.sh') (Get-Content -Raw -Encoding UTF8 (Join-Path $PSScriptRoot 'templates/start.sh'))
    }
}

if (Test-Path $dist) { Remove-Item -Recurse -Force $dist }
New-Item -ItemType Directory -Force $dist | Out-Null

# ---------- 1. Переносний архів (потрібна встановлена Java 21+) ----------
$portable = Join-Path $dist "hotel-management-$version"
New-Item -ItemType Directory -Force $portable | Out-Null
Copy-Item $jar $portable
Copy-PackageFiles $portable -WithScripts
Compress-Archive -Path $portable -DestinationPath "$portable.zip" -Force
Write-Host "==> Створено $portable.zip" -ForegroundColor Green

# ---------- 2. Версія з вбудованою Java (jpackage) ----------
$jpackage = $null
if ($env:JAVA_HOME -and (Test-Path (Join-Path $env:JAVA_HOME 'bin/jpackage.exe'))) {
    $jpackage = Join-Path $env:JAVA_HOME 'bin/jpackage.exe'
} else {
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if ($javaCmd) {
        # java виводить налаштування у stderr, тому виклик іде через cmd (інакше PowerShell 5.1 вважає це помилкою)
        $javaHome = (cmd /c 'java -XshowSettings:properties -version 2>&1' | Select-String 'java.home' | ForEach-Object { ($_ -split '=', 2)[1].Trim() })
        if ($javaHome -and (Test-Path (Join-Path $javaHome 'bin/jpackage.exe'))) { $jpackage = Join-Path $javaHome 'bin/jpackage.exe' }
    }
}

if (-not $jpackage) {
    Write-Warning 'jpackage не знайдено (потрібен JDK 21+): версію з вбудованою Java пропущено.'
    exit 0
}

$jpInput = Join-Path $dist 'jpackage-input'
New-Item -ItemType Directory -Force $jpInput | Out-Null
Copy-Item $jar $jpInput
$common = @(
    '--name', 'HotelManagement',
    '--app-version', $version,
    '--vendor', 'KPI',
    '--description', 'Вебзастосунок підтримки діяльності роботи готелю',
    '--input', $jpInput,
    '--main-jar', 'hotel-management.jar',
    '--java-options', '-Dfile.encoding=UTF-8',
    '--java-options', '-Dnet.bytebuddy.experimental=true'
)

$imageDir = Join-Path $dist 'image'
& $jpackage --type app-image --dest $imageDir --win-console @common
if ($LASTEXITCODE -ne 0) { throw 'jpackage (app-image) завершився з помилкою' }
$appDir = Join-Path $imageDir 'HotelManagement'
Copy-PackageFiles $appDir
Compress-Archive -Path $appDir -DestinationPath (Join-Path $dist "HotelManagement-$version-windows.zip") -Force
Write-Host "==> Створено $dist\HotelManagement-$version-windows.zip (запуск: HotelManagement.exe)" -ForegroundColor Green

Remove-Item -Recurse -Force $jpInput
