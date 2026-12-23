#!/bin/sh
# Builds the Windows program folder and installer on Linux. Needs a JDK 21+, mingw-w64, nsis, and
#   RUNTIME  a Windows x64 Java runtime folder, 21 or newer, that includes java.desktop
set -e
cd "$(dirname "$0")/.."
tools/build.sh
A=build/PocketHL2; rm -rf $A; mkdir -p $A
mkdir -p build/tools; javac -cp build/cls -d build/tools tools/Icon.java; java -Djava.awt.headless=true -cp build/cls:build/tools app.pockethl2.desktop.Icon launcher/app.ico
(cd launcher && x86_64-w64-mingw32-windres app.rc -O coff -o ../build/app.res)
x86_64-w64-mingw32-gcc -O2 -Wall -Wno-unused-parameter -mwindows -static -I "$RUNTIME/include" -I "$RUNTIME/include/win32" -o $A/PocketHL2.exe launcher/launcher.c build/app.res -lwinmm 2>&1 || exit 1
x86_64-w64-mingw32-strip $A/PocketHL2.exe
cp -r "$RUNTIME" $A/runtime; rm -rf $A/runtime/include; find $A/runtime \( -name '*.lib' -o -name '*.exe' -o -name '*.pdb' \) -delete
cp build/PocketHL2.jar $A/; sed 's/$/\r/' README-APP.txt > $A/README.txt; sed 's/$/\r/' COPYING > $A/COPYING.txt
makensis -V2 -DAPP=../$A -DOUT=../build/PocketHL2-Setup-1.0.1.exe launcher/installer.nsi
