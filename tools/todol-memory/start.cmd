@echo off
setlocal
cd /d "%~dp0"
where node >nul 2>nul
if errorlevel 1 (
  echo Node.js 22.13 or newer is required.
  pause
  exit /b 1
)
powershell.exe -NoProfile -NonInteractive -Command "try { $s=Invoke-RestMethod -Uri 'http://127.0.0.1:4317/api/status' -TimeoutSec 1; if ($null -ne $s.total) { Start-Process 'http://127.0.0.1:4317'; exit 0 } } catch {} ; exit 1"
if not errorlevel 1 exit /b 0
start "" /b powershell.exe -NoProfile -NonInteractive -Command "for ($i=0;$i -lt 30;$i++) { try { $s=Invoke-RestMethod -Uri 'http://127.0.0.1:4317/api/status' -TimeoutSec 1; if ($null -ne $s.total) { Start-Process 'http://127.0.0.1:4317'; break } } catch { Start-Sleep -Milliseconds 350 } }"
node server.mjs
if errorlevel 1 pause
