@echo off
chcp 65001 >nul
powershell -NoProfile -ExecutionPolicy Bypass -Command "$lnk = [Environment]::GetFolderPath('Startup') + '\AgentPeek.lnk'; if (Test-Path $lnk) { Remove-Item $lnk -Force; Write-Host '[AgentPeek] Removed Startup shortcut.' } else { Write-Host '[AgentPeek] Startup shortcut not found.' }; Get-NetTCPConnection -LocalPort 19875 -State Listen -ErrorAction SilentlyContinue | ForEach-Object { Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue; Write-Host ('[AgentPeek] Stopped server PID ' + $_.OwningProcess) }"
pause
