#!/bin/sh
# Builds build/PocketHL2.jar. Needs a JDK, 21 or newer.
set -e
cd "$(dirname "$0")/.."
rm -rf build/cls; mkdir -p build/cls
javac --release 21 -Xlint:all,-serial,-this-escape -d build/cls $(find src -name '*.java')
cp -r res/fonts COPYING build/cls/
printf 'Main-Class: app.pockethl2.desktop.Main\n' > build/manifest.txt
jar cfm build/PocketHL2.jar build/manifest.txt -C build/cls .
