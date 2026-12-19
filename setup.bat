@echo off
setlocal
cd /d "%~dp0"

echo ============================================
echo   PeopleAnalytics Live - Setup (Python 3.11)
echo ============================================
echo.

set "PYTHON_CMD="
where py >nul 2>nul
if %errorlevel%==0 (
    py -3.11 -c "import sys" >nul 2>nul
    if %errorlevel%==0 set "PYTHON_CMD=py -3.11"
)
if "%PYTHON_CMD%"=="" (
    where python >nul 2>nul
    if %errorlevel%==0 set "PYTHON_CMD=python"
)

if "%PYTHON_CMD%"=="" (
    echo [ERROR] Python 3.11 not found. Please install Python 3.11 and try again.
    pause
    exit /b 1
)

echo Using Python: %PYTHON_CMD%
%PYTHON_CMD% --version
echo.

if not exist ".venv\Scripts\python.exe" (
    echo [1/4] Creating virtual environment .venv...
    %PYTHON_CMD% -m venv .venv
    if %errorlevel% neq 0 (
        echo [ERROR] Failed to create virtual environment.
        pause
        exit /b 1
    )
) else (
    echo [1/4] Virtual environment .venv already exists. Skipping creation.
)

echo.
echo [2/4] Upgrading pip...
.venv\Scripts\python.exe -m pip install --upgrade pip

echo.
echo [3/4] Installing dependencies from requirements.txt...
.venv\Scripts\python.exe -m pip install --prefer-binary -r requirements.txt
if %errorlevel% neq 0 (
    echo [ERROR] Failed to install dependencies.
    pause
    exit /b 1
)

echo.
echo [4/4] Ensuring GUI OpenCV (removing headless override if present)...
.venv\Scripts\python.exe -m pip uninstall -y opencv-contrib-python-headless opencv-python-headless
.venv\Scripts\python.exe -m pip install --no-deps --force-reinstall opencv-python==4.11.0.86
if %errorlevel% neq 0 (
    echo [ERROR] Failed to reinstall opencv-python.
    pause
    exit /b 1
)

echo.
echo ============================================
echo   Setup completed!
echo   Run run_camera.bat or run_dashboard.bat
echo ============================================
pause
