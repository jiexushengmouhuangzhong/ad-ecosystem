@echo off
setlocal
where pwsh.exe >nul 2>nul
if errorlevel 1 (
    powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\local.ps1" -Action up
) else (
    pwsh.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\local.ps1" -Action up
)
if errorlevel 1 (
    pause
    exit /b 1
)
start "" "http://127.0.0.1:8102/"
