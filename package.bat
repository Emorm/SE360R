@echo off
rem Builds dist\DungeonDelver.jar: one runnable file with the game, the server and SQLite inside.
setlocal
cd /d "%~dp0"

call "%~dp0build.bat" || exit /b 1

if exist out\package rmdir /s /q out\package
mkdir out\package
xcopy /e /q /y out\classes out\package\ >nul
pushd out\package
jar xf ..\..\lib\sqlite-jdbc-3.47.1.0.jar
if exist META-INF\MANIFEST.MF del META-INF\MANIFEST.MF
popd

> out\manifest.txt echo Main-Class: drpg.Main
>> out\manifest.txt echo Enable-Native-Access: ALL-UNNAMED

if not exist dist mkdir dist
jar cfm dist\DungeonDelver.jar out\manifest.txt -C out\package .
if errorlevel 1 (
    echo PACKAGE FAILED
    exit /b 1
)
copy /y app\* dist\ >nul
echo Package OK: dist\DungeonDelver.jar
