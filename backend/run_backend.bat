@echo off
title MoneyMind AI Backend Server
echo ========================================================
echo Starting MoneyMind AI Microservice (FastAPI + ML + Firebase)
echo ========================================================
cd /d "%~dp0"
set ADB=C:\Users\User\AppData\Local\Android\Sdk\platform-tools\adb.exe
if exist "%ADB%" (
    "%ADB%" start-server >nul 2>&1
    "%ADB%" reverse tcp:8000 tcp:8000 >nul 2>&1
)
python -m uvicorn main:app --host 127.0.0.1 --port 8000 --reload
pause
