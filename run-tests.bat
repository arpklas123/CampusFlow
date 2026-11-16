@echo off
call "%~dp0apps\campusflow\run-tests.bat" %*
exit /b %errorlevel%
