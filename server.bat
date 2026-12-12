@echo off
rem Starts the online leaderboard / lobby chat server. Optional argument: port (default 5555).
cd /d "%~dp0"
if not exist out\classes\drpg\net\LeaderboardServer.class call "%~dp0build.bat" || exit /b 1
java -cp out\classes drpg.net.LeaderboardServer %*
