# Building a private Repentance+ Android APK

The Android project does not provide the game or its assets. The actual WebAssembly runtime must first be built locally from a compatible game installation that the builder is entitled to use. Keep the executable, game archives, generated distribution, and personalized APK private. Never commit game-derived files or upload them to GitHub Actions.

## Runtime source and build requirements

The current technical lead is [The Browsing of Isaac](https://github.com/chiikabu/the-browsing-of-isaac). Follow its current [development/build guide](https://github.com/chiikabu/the-browsing-of-isaac/blob/main/docs/DEVELOPING.md) and verify the required game version and input format against that project's own documentation before starting. This Android repository cannot manufacture missing game files or turn an incompatible executable into the required input.

**Version blocker:** the upstream input-preparation script currently accepts only its exact Repentance+ **1.9.7.17.J460** executable (pristine Steamless-unpacked SHA-256: `b4743967f3d31050f7b4222e42ac6beae6a0b7850b1f1adaac07ef7b94d01ec8`; 9,176,064 bytes). It explicitly rejects other versions. The J511 executable currently present in the connected game folder is not a valid input. Do not rename it or try to force it through the J460 pipeline: that would invalidate the generated code and memory layout.

The upstream project documents a playable browser build with touch controls, Lua mods, saves, and a REPENTOGON-compatible Lua layer. The Android host still needs its own integration and real-device validation; upstream browser success is not proof that this Android APK already runs the game.

The documented toolchain includes Python 3.11+ with `pypcode==3.3.3`, Node.js 20+ and npm, Emscripten, Ghidra with Java, and a C++20 `clang++`. The export/lift is a substantial local build. Use the upstream project's legitimate input requirements; this project does not provide instructions for bypassing DRM or access controls.

The upstream shipping step produces `.scratch/game-dist`. Verify that directory with the upstream check command:

```sh
python scripts/recomp/assets/ship.py check .scratch/game-dist
```

A complete distribution contains these root entries:

- `play.html`, `play.mjs`, `boot_web.mjs`
- `boot.mjs`, `boot.wasm`, `isaac.segs.bin`
- `instance_index.json`, `dist.json`, and the `instance/` game-data directory

## Build a personalized APK with the runtime inside

The Android Gradle build now accepts a private local runtime directory. From the Android repository root, run:

```sh
gradle assembleDebug -PisaacRuntimeDir=/absolute/path/to/the-browsing-of-isaac/.scratch/game-dist
```

On Windows, use the equivalent absolute Windows path, for example:

```powershell
.\\gradlew.bat assembleDebug -PisaacRuntimeDir="C:\\path\\to\\the-browsing-of-isaac\\.scratch\\game-dist"
```

The build validates the required files and copies the distribution into generated Android assets under `game-runtime/`. The generated assets directory is under Gradle's `build/` folder and is ignored as build output; it is not committed to Git. The resulting APK is:

`app/build/outputs/apk/debug/app-debug.apk`

When this APK starts for the first time, it copies the bundled runtime into app-private storage. The runtime ZIP import button is hidden in this personalized build. A normal CI build without `-PisaacRuntimeDir` remains a launcher-only development build and does not contain game data.

Bundling makes the APK much larger. The final package must still fit Android's APK/install size limits and the device must have enough free storage for both the APK and its extracted private runtime. If it does not, use the ZIP-import development path rather than trying to split or upload proprietary game data through CI.

## Android compatibility and actual gameplay verification

The runtime depends on WebAssembly JSPI, WebGL 2, and WebAudio. Use **TEST ANDROID WEBVIEW** on the target phone to inspect feature availability. A feature-presence check is not proof that the full game will boot. After a successful local build and install, verify startup, title screen, a complete run, audio, saves, and touch controls on the actual device.

## Licensing and privacy

The upstream port's own code is GPL-3.0-or-later; consult its LICENSE and preserve required notices for any derivative. The game and its assets remain the property of their rights holders. This repository does not provide or redistribute them.
