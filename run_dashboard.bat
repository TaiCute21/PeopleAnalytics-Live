@echo off
cd /d "%~dp0"

if not exist ".venv\Scripts\python.exe" (
    echo [ERROR] .venv not found. Please run setup.bat first.
    pause
    exit /b 1
)

.venv\Scripts\python.exe run_dashboard.py
if %errorlevel% neq 0 (
    echo.
    echo [ERROR] Dashboard exited with error code %errorlevel%.
    pause
)
