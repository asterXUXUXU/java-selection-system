@echo off
rem ============================================================
rem One-click local setup: import demo database + create app user
rem Usage: scripts\init-db.cmd [port]   (default 3306)
rem Requires: mysql client in PATH, MySQL service running
rem ============================================================
setlocal
set "PORT=%~1"
if "%PORT%"=="" set "PORT=3306"
cd /d "%~dp0.."

echo [1/2] Import demo database course_selection_dev on port %PORT% ...
call mysql -h 127.0.0.1 -P %PORT% -u root -p --default-character-set=utf8mb4 < "sql\10-dev-database.sql"
if errorlevel 1 goto fail

echo [2/2] Create local app user java_app ...
call mysql -h 127.0.0.1 -P %PORT% -u root -p --default-character-set=utf8mb4 < "sql\12-create-app-user.sql"
if errorlevel 1 goto fail

echo.
echo Done. Next: copy db.local.properties.example and run scripts\run.cmd
exit /b 0

:fail
echo.
echo Failed. Check that MySQL is running and the port is correct.
exit /b 1
