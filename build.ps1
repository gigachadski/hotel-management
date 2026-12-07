# =====================================================================
#  Збірка вебзастосунку: клієнтська частина (React) + серверна (Spring Boot)
#  Результат: backend/target/hotel-management.jar (містить зібраний фронтенд)
#  Використання:  powershell -ExecutionPolicy Bypass -File build.ps1 [-SkipTests]
# =====================================================================
param([switch]$SkipTests)
$ErrorActionPreference = 'Stop'
$root = $PSScriptRoot

Write-Host '==> Збірка клієнтської частини (npm)' -ForegroundColor Cyan
Push-Location "$root/frontend"
try {
    # npm ci — чисте встановлення за package-lock.json (лише якщо залежності ще не встановлено)
    if ((Test-Path 'package-lock.json') -and -not (Test-Path 'node_modules')) { npm ci --no-audit --no-fund } else { npm install --no-audit --no-fund }
    if ($LASTEXITCODE -ne 0) { throw 'npm install завершився з помилкою' }
    npm run build
    if ($LASTEXITCODE -ne 0) { throw 'npm run build завершився з помилкою' }
} finally { Pop-Location }

Write-Host '==> Збірка серверної частини (Maven)' -ForegroundColor Cyan
Push-Location "$root/backend"
try {
    $mvnArgs = @('-B', 'clean', 'package')
    if ($SkipTests) { $mvnArgs += '-DskipTests' }
    & ./mvnw.cmd @mvnArgs
    if ($LASTEXITCODE -ne 0) { throw 'Maven завершився з помилкою' }
} finally { Pop-Location }

Write-Host "==> Готово: $root\backend\target\hotel-management.jar" -ForegroundColor Green
