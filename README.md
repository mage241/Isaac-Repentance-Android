# Isaac Repentance Android — experimental WebAssembly launcher

An experimental Android launcher for running a locally-built **The Binding of Isaac: Repentance+** WebAssembly distribution using the user's own game files.

## Current milestone

- Kotlin Android launcher builds through GitHub Actions.
- The app can remember the user's original game folder and an optional mods folder.
- A runtime ZIP can be imported into app-private storage. The importer validates the shipped page modules, `dist.json`, file sizes, and the `instance/` data directory before installing it.
- The runtime is served locally under a secure HTTPS-style origin; game files are not uploaded to a remote server.
- The local file bridge supports HTTP byte-range responses for the upstream archive reader, streams base64 responses for synchronous filesystem reads, and logs WebView JavaScript/resource failures.
- The WebView file chooser supports ZIP imports used by the runtime's in-game mod manager and save import screens.
- The Android WebView probe checks WebAssembly JSPI, WebGL 2, WebAudio, Blob Workers, ZIP deflate decompression, IndexedDB, and secure-context support.
- The upstream runtime includes its own touch-control layer and in-game mod browser/import flow.

## Runtime status

**A successful Android game boot has not yet been verified on a physical device.** A successful APK build only proves that the Android application compiles; it does not prove that the target device's WebView supports every required browser feature or that the full game reaches a playable room.

The WebAssembly runtime source and build pipeline live in the companion repository:

- [the-browsing-of-isaac](https://github.com/mage241/the-browsing-of-isaac)

Build the distribution locally from a game copy you are legally entitled to use, then import the resulting runtime ZIP into this Android app. The importer expects the distribution layout produced by that repository's `scripts/recomp/assets/ship.py`, including `play.html`, the page modules, `boot.wasm`, `isaac.segs.bin`, `instance_index.json`, `dist.json`, and `instance/`.

The next validation step is to run the APK on Android, capture the WebView probe results, import a complete runtime ZIP, and test the first actual game boot. Performance tuning and REPENTOGON/mod compatibility must be verified on-device rather than assumed.

## Files and licensing

This repository does not contain proprietary game binaries, game assets, Steam files, or third-party runtime binaries. Use only a game copy you are legally entitled to use. Do not upload proprietary game files here.

Any future third-party runtime integration must preserve its own licence notices and redistribution requirements.

## Build

Open the repository in Android Studio, or use the GitHub Actions workflow. A successful workflow run uploads `app-debug.apk` as an artifact.
