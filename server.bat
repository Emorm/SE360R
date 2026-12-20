@echo off
rem Starts the online server (leaderboard, lobby chat, shared dungeon, arena duels). Optional argument: port (default 5555).
rem Type help in this window for operator commands; stop shuts the server down cleanly.
cd /d "%~dp0"
if not exist out\classes\drpg\net\LeaderboardServer.class call "%~dp0build.bat" || exit /b 1
java --enable-native-access=ALL-UNNAMED -cp "out\classes;lib\*" drpg.net.LeaderboardServer %*
