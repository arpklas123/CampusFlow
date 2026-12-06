@echo off
setlocal
cd /d %~dp0
if not exist out mkdir out
dir /s /b src\*.java > sources.txt
javac -encoding UTF-8 -d out @sources.txt
if errorlevel 1 exit /b 1
set "CAMPUSFLOW_RUN_CP=out"
if defined MYSQL_JDBC_JAR set "CAMPUSFLOW_RUN_CP=out;%MYSQL_JDBC_JAR%"
java -cp "%CAMPUSFLOW_RUN_CP%" campusflow.Main %*
