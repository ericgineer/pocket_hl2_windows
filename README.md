# Pocket HL2 for Windows

Desktop version of the Pocket HL2 Android app for the Hermes Lite 2. It uses the same radio engine (`core/`), with a
window built for a mouse and keyboard. License: GPL-3.0-or-later (see COPYING).

User notes are in `README-APP.txt`, which is installed with the program.

## Source layout
- `src/app/pockethl2/core/` radio engine, shared with the Android app
- `src/app/pockethl2/desktop/` window, sound, networking
- `launcher/` the Windows program (C), its icon and manifest, and the installer script
- `tests/`, `tools/`

## Changes to the shared engine
All are written so they can be copied back into the Android app, where they have not been tested.
- `Engine.deepBuffers`: 60 ms transmit and 150 ms receive buffering for Wi-Fi, instead of 40 and 71 ms. The gateware's
  transmit FIFO holds 85 ms, so do not go much higher.
- Lost packets are counted one by one, and no longer slow the feed to the transmitter. Late packets are dropped.
- The end of an over waits for the transmit buffer that is actually in use.
- "Transmit is turned off in Setup" now reads "Transmit is turned off".

## Build
`tools/build.sh` makes `build/PocketHL2.jar` and needs only a JDK, 21 or newer. Run it with `java -jar build/PocketHL2.jar`;
add `--demo` for the simulated radio. `tools/package.sh` makes the Windows program and installer on Linux; see its header.
Version 1.0 bundles Eclipse Temurin 25.0.5.1, taken from the `jdk4py` package on PyPI.

## Tests
    javac -cp build/cls -d build/t tests/CoreTest.java tests/SeekTest.java tests/WifiTest.java tests/NetTest.java
    java -cp build/cls:build/t CoreTest      # signal processing, protocol, transmit safety
    java -cp build/cls:build/t WifiTest      # stalls and lost packets, as on busy Wi-Fi (Linux)
    java -cp build/cls:build/t app.pockethl2.desktop.NetTest   # shows what discovery finds
