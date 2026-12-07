@echo off
chcp 65001 >nul
rem ===================================================================
rem  Запуск вебзастосунку підтримки діяльності готелю (Windows)
rem ===================================================================
cd /d "%~dp0"
where java >nul 2>nul
if errorlevel 1 (
  echo Не знайдено Java. Встановіть Java 21 або новішу ^(https://adoptium.net^) та запустіть файл повторно.
  pause
  exit /b 1
)
echo Запуск вебзастосунку готелю...
echo Після запуску відкрийте у браузері: http://localhost:8080
echo Для зупинки закрийте це вікно або натисніть Ctrl+C.
start "" /b cmd /c "timeout /t 30 >nul && start http://localhost:8080"
java -Dfile.encoding=UTF-8 -jar hotel-management.jar
pause
