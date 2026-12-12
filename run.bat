@echo off
rem Builds (if needed) and starts the game client.
cd /d "%~dp0"
if not exist out\classes\drpg\Main.class call "%~dp0build.bat" || exit /b 1
java --enable-native-access=ALL-UNNAMED -cp "out\classes;lib\*" drpg.Main
