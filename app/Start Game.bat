@echo off
cd /d "%~dp0"
java --enable-native-access=ALL-UNNAMED -jar DungeonDelver.jar
if errorlevel 1 pause
