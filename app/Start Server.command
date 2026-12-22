#!/bin/sh
cd "$(dirname "$0")"
java --enable-native-access=ALL-UNNAMED -cp DungeonDelver.jar drpg.net.LeaderboardServer "$@"
