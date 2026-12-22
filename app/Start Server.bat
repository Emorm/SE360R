@echo off
cd /d "%~dp0"
java --enable-native-access=ALL-UNNAMED -cp DungeonDelver.jar drpg.net.LeaderboardServer %*
pause
