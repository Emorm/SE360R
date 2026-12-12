@echo off
rem Compiles the game into out\classes. Needs a JDK 17 or newer on the PATH.
setlocal EnableDelayedExpansion
cd /d "%~dp0"

if exist out\classes rmdir /s /q out\classes
mkdir out\classes 2>nul

if exist out\sources.txt del out\sources.txt
for /r src %%f in (*.java) do (
    set "file=%%f"
    echo "!file:\=/!">> out\sources.txt
)

javac --release 17 -encoding UTF-8 -d out\classes -cp "lib\*" @out\sources.txt
if errorlevel 1 (
    echo BUILD FAILED
    exit /b 1
)
echo Build OK: out\classes
