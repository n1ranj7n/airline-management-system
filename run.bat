@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"
if not exist out mkdir out
if exist sources.txt del sources.txt
for /r src %%f in (*.java) do (
  set "p=%%f"
  echo "!p:\=/!">> sources.txt
)
javac -encoding UTF-8 -d out @sources.txt
if errorlevel 1 (
  echo.
  echo Compile failed. Send a screenshot of the messages above.
  pause
  exit /b 1
)
java -cp out alms.Main %*
if errorlevel 1 pause
