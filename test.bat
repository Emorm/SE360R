@echo off
rem Builds the game, compiles the JUnit 5 tests and runs them.
setlocal EnableDelayedExpansion
cd /d "%~dp0"

call "%~dp0build.bat" || exit /b 1

if exist out\test-classes rmdir /s /q out\test-classes
mkdir out\test-classes 2>nul

if exist out\test-sources.txt del out\test-sources.txt
for /r test %%f in (*.java) do (
    set "file=%%f"
    echo "!file:\=/!">> out\test-sources.txt
)

javac --release 17 -encoding UTF-8 -d out\test-classes -cp "out\classes;lib\*" @out\test-sources.txt
if errorlevel 1 (
    echo TEST BUILD FAILED
    exit /b 1
)

java --enable-native-access=ALL-UNNAMED -jar lib\junit-platform-console-standalone-1.11.4.jar execute ^
    --class-path "out\classes;out\test-classes;lib\sqlite-jdbc-3.47.1.0.jar" ^
    --scan-class-path --disable-banner
