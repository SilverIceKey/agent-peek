@echo off
chcp 65001 >nul
if "%JAVA_HOME%"=="" if exist "D:\Project\github\hint\.tooling\java\jdk-17.0.20.1+1" set "JAVA_HOME=D:\Project\github\hint\.tooling\java\jdk-17.0.20.1+1"
if "%ANDROID_HOME%"=="" if exist "D:\Project\github\hint\.tooling\android-sdk" set "ANDROID_HOME=D:\Project\github\hint\.tooling\android-sdk"
if not "%JAVA_HOME%"=="" set "PATH=%JAVA_HOME%\bin;%PATH%"
cd /d "%~dp0android-app"
call gradlew.bat assembleDebug --no-daemon
if %ERRORLEVEL% EQU 0 (
    copy /Y "app\build\outputs\apk\debug\app-debug.apk" "..\AgentPeek-debug.apk" >nul
    echo [AgentPeek] Build OK: ..\AgentPeek-debug.apk
)
pause
