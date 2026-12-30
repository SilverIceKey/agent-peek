@echo off
chcp 65001 >nul
set "ROOT=%~dp0"
set "PYW=%ROOT%pc-server\.venv\Scripts\pythonw.exe"
set "SRV=%ROOT%pc-server\server.py"
if not exist "%PYW%" (
    echo [AgentPeek] .venv not found. Please run start-server.bat once first.
    pause
    exit /b 1
)
powershell -NoProfile -ExecutionPolicy Bypass -Command "$ws = New-Object -ComObject WScript.Shell; $s = $ws.CreateShortcut([Environment]::GetFolderPath('Startup') + '\AgentPeek.lnk'); $s.TargetPath = '%PYW%'; $s.Arguments = '\"%SRV%\"'; $s.WorkingDirectory = '%ROOT%pc-server'; $s.Description = 'AgentPeek PC Server'; $s.Save()"
echo [AgentPeek] Auto-start enabled in Windows Startup folder.
start "" /D "%ROOT%pc-server" "%PYW%" "%SRV%"
echo [AgentPeek] Background server started (no console window, logs in pc-server\server.log).
pause
