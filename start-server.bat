@echo off
chcp 65001 >nul
set PYTHONUTF8=1
set PYTHONIOENCODING=utf-8
cd /d "%~dp0pc-server"
if not exist ".venv\Scripts\python.exe" (
    echo [AgentPeek] Creating Python venv and installing dependencies...
    python -m venv .venv
    .venv\Scripts\pip.exe install -r requirements.txt
)
.venv\Scripts\python.exe server.py
pause
