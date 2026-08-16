@echo off
cd /d %~dp0
if exist out rmdir /s /q out
dir /s /b src\*.java > sources.txt
javac -encoding UTF-8 -d out @sources.txt
if errorlevel 1 exit /b 1
java -cp out campusflow.test.TestRunner
