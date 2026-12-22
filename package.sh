#!/bin/sh
# Builds dist/DungeonDelver.jar on macOS or Linux: the game, the server and SQLite in one file.
set -e
cd "$(dirname "$0")"
rm -rf out/classes out/package && mkdir -p out/classes out/package dist
javac --release 17 -encoding UTF-8 -d out/classes -cp "lib/*" $(find src -name "*.java")
cp -R out/classes/. out/package/
(cd out/package && jar xf ../../lib/sqlite-jdbc-3.47.1.0.jar && rm -f META-INF/MANIFEST.MF)
printf "Main-Class: drpg.Main\nEnable-Native-Access: ALL-UNNAMED\n" > out/manifest.txt
jar cfm dist/DungeonDelver.jar out/manifest.txt -C out/package .
cp app/* dist/
chmod +x dist/*.command
echo "Package OK: dist/DungeonDelver.jar"
