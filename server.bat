@echo off
rem Starts the online server (leaderboard, lobby chat, shared dungeon, arena duels). Optional argument: port (default 5555).
cd /d "%~dp0"
if not exist out\classes\drpg\net\LeaderboardServer.class call "%~dp0build.bat" || exit /b 1
java --enable-native-access=ALL-UNNAMED -cp "out\classes;lib\*" drpg.net.LeaderboardServer %*
