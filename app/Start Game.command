#!/bin/sh
cd "$(dirname "$0")"
java --enable-native-access=ALL-UNNAMED -jar DungeonDelver.jar
