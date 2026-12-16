@echo off
rem Build and run the headless self-test (90 checks).
rem The self-test changes demo data: run scripts\init-db.cmd again to reset it.
setlocal
cd /d "%~dp0.."

call mvn -q -DskipTests package
if errorlevel 1 exit /b 1

java -cp "target\classes;target\lib\*" com.course.selection.tools.SmokeTest
