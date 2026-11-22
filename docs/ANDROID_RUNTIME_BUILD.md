# Building a local Repentance+ runtime for Android

The Android app does **not** contain the game. Build the runtime from your own PC copy, then import the resulting ZIP into the app. Keep the game executable, archives, generated runtime and ZIP private; do not commit or upload them to this repository.

## What the Android app expects

The launcher imports a ZIP whose root contains the upstream shipping distribution, including:

- `play.html`, `play.mjs`, `boot_web.mjs`
- `boot.mjs`, `boot.wasm`, `isaac.segs.bin`
- `instance_index.json` and the `instance/` game-data folder
- `dist.json`

The app stores the imported files in its private storage and serves them locally to Android WebView. The WebView host supports the upstream runtime's base64 synchronous reads and byte-window archive reads.

## PC build requirements

Use the upstream project's own instructions as the source of truth:
[The Browsing of Isaac — Developing](https://github.com/chiikabu/the-browsing-of-isaac/blob/main/docs/DEVELOPING.md).

The documented toolchain includes:

- Your own Repentance+ installation and the exact supported Steamless-unpacked executable described by the upstream project.
- Python 3.11+ with `pypcode==3.3.3`.
- Node.js 20+ and npm.
- Emscripten 6.0.5+.
- Ghidra and its Java runtime (the documented export was made with Ghidra 12.1.4 / Java 21).
- A C++20 `clang++`.

The lift/export is a substantial local build. Generated game data stays on the PC; it is not built by Android CI.

## Build output and Android import

Follow the upstream "Build and run" sequence. Its shipping step creates `.scratch/game-dist` and verifies it with:

```sh
python scripts/recomp/assets/ship.py check .scratch/game-dist
```

Create a ZIP of the **contents** of `.scratch/game-dist` so `play.html` is at the ZIP root. Do not include the outer `game-dist` directory as an extra folder. Copy that ZIP to the Android device, open Isaac Android, choose **IMPORT BUILT GAME RUNTIME (.ZIP)**, select it, then tap **PLAY REPENTANCE+**.

The Android app currently checks the runtime's required entry files before enabling Play. A successful import only confirms that the package is structurally present; actual startup still needs device testing.

## Android compatibility

The upstream page requires WebAssembly JSPI, WebGL 2 and WebAudio. Use **TEST ANDROID WEBVIEW** in the app to inspect the device's browser support. If JSPI is missing, the runtime cannot boot in that WebView yet.

## Licensing and privacy

The upstream port's own code is GPL-3.0-or-later; consult its LICENSE before redistributing any derivative. The game itself and its assets remain the property of their respective rights holders. This project does not provide or redistribute them.
