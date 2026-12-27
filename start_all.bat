@echo off
title Automatic SKU Assigner - Launcher
echo ============================================================
echo   Automatic SKU Assigner (Standalone)
echo ============================================================
echo.

if exist "C:\maven\apache-maven-3.9.16\bin\mvn.cmd" (
    set "MAVEN_HOME=C:\maven\apache-maven-3.9.16"
    set "PATH=C:\maven\apache-maven-3.9.16\bin;%PATH%"
)

if not exist "%~dp0frontend\node_modules" (
    echo [Setup] Installing frontend dependencies...
    pushd "%~dp0frontend"
    call npm install
    popd
)

echo [1/2] Starting Automatic SKU Assigner Backend (http://localhost:8085)...
start "SKU Assigner Backend (8085)" cmd /k "cd /d "%~dp0backend" && mvn spring-boot:run"

echo [2/2] Starting Automatic SKU Assigner Frontend (http://localhost:5174)...
start "SKU Assigner Frontend (5174)" cmd /k "cd /d "%~dp0frontend" && npm run dev"

echo.
echo Waiting for backend (port 8085) to finish starting...
powershell -Command "for ($i=0; $i -lt 30; $i++) { try { $r = Invoke-WebRequest -Uri 'http://localhost:8085/api/sku-studio/folders/detect' -UseBasicParsing -TimeoutSec 2; if ($r.StatusCode -eq 200) { break } } catch {}; Start-Sleep -Seconds 1 }"

echo Opening Automatic SKU Assigner at http://localhost:5174
start http://localhost:5174
pause
