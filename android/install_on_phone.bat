@echo off
title MoneyMind - Build & Install on Connected Phone
echo ================================================================
echo   MoneyMind: Compiling APK and Installing to Connected Phone
echo ================================================================
echo.

set JAVA_HOME=C:\Android Studio\jbr
set ANDROID_HOME=C:\Users\User\AppData\Local\Android\Sdk
set ADB=C:\Users\User\AppData\Local\Android\Sdk\platform-tools\adb.exe

echo [1/3] Checking connected device...
"%ADB%" devices
echo.

echo [2/3] Building Debug APK with Gradle...
call gradlew.bat assembleDebug
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [ERROR] Gradle build failed. Please check the error messages above.
    pause
    exit /b %ERRORLEVEL%
)

echo.
echo [3/3] Installing APK onto your phone...
"%ADB%" install -r -d app\build\outputs\apk\debug\app-debug.apk
if %ERRORLEVEL% NEQ 0 (
    echo.
    echo [NOTE] If install failed, ensure "Install via USB" is enabled in Developer Options on your phone.
    pause
    exit /b %ERRORLEVEL%
)

echo.
echo [Configuring USB connection for AI Advisor...]
"%ADB%" reverse tcp:8000 tcp:8000

echo.
echo [SUCCESS] Launching MoneyMind on your phone...
"%ADB%" shell am start -n com.moneymind.app/.MainActivity

echo.
echo ================================================================
echo   App installed and launched successfully on your phone!
echo ================================================================
pause
