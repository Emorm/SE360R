Dungeon Delver - SE 360 project by Ege Gundogdu and Emir Aydin

Requirement: Java 17 or newer (https://adoptium.net). Check with: java -version

Play
  Windows: double-click "Start Game.bat"
  macOS:   double-click "Start Game.command"
           (first time: right-click > Open, because the file is not signed)
  Any OS:  java -jar DungeonDelver.jar

Online play (chat, shared dungeon, duels)
  One computer starts the server: "Start Server.bat" or "Start Server.command" (port 5555).
  Every player opens Online Lobby in the game and connects to that computer's address
  (localhost on the same computer).

Files the game creates next to DungeonDelver.jar
  drpg.db        SQLite database: saves, high scores and the full history of every move
  chronicle.txt  one line for every hero who died
  server.db      the server's database (only on the computer running the server)

Keys: W/S move, A/D turn, Q/E strafe, F descend stairs, I inventory, 1-4 in combat.
