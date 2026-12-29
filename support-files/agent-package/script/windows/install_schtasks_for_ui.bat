@echo off
cd /d "%~dp0"
devopsAgent.exe install task
exit /b %errorlevel%
