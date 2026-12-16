@echo off
rem Build and start the Swing desktop app.
rem Usage: scripts\run.cmd   (set db.port in db.local.properties if MySQL is not on 3306)
setlocal
cd /d "%~dp0.."

call mvn -q -DskipTests package
if errorlevel 1 exit /b 1

java -cp "target\classes;target\lib\*" com.course.selection.App
