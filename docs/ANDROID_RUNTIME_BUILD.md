# Building a private Repentance+ Android APK

The Android project does not provide the game or its assets. The actual WebAssembly runtime must first be built locally from a compatible game installation that the builder is entitled to use. Keep the executable, game archives, generated distribution, and personalized APK private. Never commit game-derived files or upload them to GitHub Actions.

## Current target: Repentance+ 1.9.7.19.J511

**The project has switched to J511.** The J460-only upstream preparation/build pipeline is not compatible with J511, so do not rename the J511 executable, patch its version marker, or feed it to the J460 pipeline.

The existing J511 work is in [PR #8](https://github.com/mage241/Isaac-Repentance-Android/pull/8). It adds a repeatable Ghidra export runner, fresh static-analysis/index generation, import-callsite evidence reports, conservative import-shim skeleton generation, and a fresh P-code-to-C lifting runner. CI checks for these tools have passed. These are analysis/lifting foundations only: **they do not yet produce a playable runtime or a compiled WASM build**.

The two previously fingerprinted J511 executable candidates are distinct files. The J511 tools validate exact file fingerprints and PE geometry; use the matching, legitimately obtained executable from the user's own authorized game files. Do not substitute a different EXE or alter it to pass validation.

### J511 investigation stages

From the Android project root, with the upstream [The Browsing of Isaac](https://github.com/chiikabu/the-browsing-of-isaac) repository and its documented toolchain available locally:

1. Export J511 functions and P-code:
   ```sh
   python tools/run_j511_ghidra_export.py --upstream /path/to/the-browsing-of-isaac --input /path/to/isaac-ng.exe --ghidra-home /path/to/ghidra
   ```
2. Generate a fresh J511 PE/function/import analysis:
   ```sh
   python tools/run_j511_static_analysis.py --upstream /path/to/the-browsing-of-isaac --input /path/to/isaac-ng.exe --out /path/to/j511-analysis --functions /path/to/j511-export/functions.jsonl
   ```
3. Generate a fresh J511 lifted-C tree:
   ```sh
   python tools/run_j511_lift.py --upstream /path/to/the-browsing-of-isaac --input /path/to/isaac-ng.exe --export-dir /path/to/j511-export --analysis-dir /path/to/j511-analysis --out /path/to/j511-lift
   ```

The J511 lift currently emits C and conservative trap-only import stubs. The remaining major work includes measuring and implementing the required import ABIs/shims, validating J460-derived host hooks and semantic patches against J511 (never assuming address overlap means equivalence), integrating the boot modules, compiling/linking the runtime, and testing it. Only after those stages can the generated distribution be bundled into Android.

## Runtime source and build requirements

Follow the upstream project's current [development/build guide](https://github.com/chiikabu/the-browsing-of-isaac/blob/main/docs/DEVELOPING.md) for dependencies and build conventions. The upstream project documents a playable browser build for its supported baseline, with touch controls, Lua mods, saves, and a REPENTOGON-compatible Lua layer. That does **not** mean its current J460 build can run J511 unchanged, nor does upstream browser success prove this Android APK already runs the game.

Use legitimate game files that you are authorized to use. This project does not provide instructions for bypassing DRM or access controls, and it does not redistribute the game or its assets.

The documented toolchain includes Python 3.11+ with `pypcode==3.3.3`, Node.js 20+ and npm, Emscripten, Ghidra with Java, and a C++20 `clang++`. The J511 export/lift is a substantial local build.

## Bundle a completed runtime into one APK

Once a J511-compatible upstream distribution has actually been produced, the Android Gradle build accepts a private local runtime directory. From the Android repository root:

```sh
gradle assembleDebug -PisaacRuntimeDir=/absolute/path/to/game-dist
```

On Windows, use the equivalent absolute Windows path, for example:

```powershell
.\\gradlew.bat assembleDebug -PisaacRuntimeDir="C:\\path\\to\\game-dist"
```

The build validates the required files and copies the distribution into generated Android assets under `game-runtime/`. The generated assets directory is under Gradle's `build/` folder and is ignored as build output; it is not committed to Git. The resulting APK is:

`app/build/outputs/apk/debug/app-debug.apk`

When this APK starts for the first time, it copies the bundled runtime into app-private storage. A normal CI build without `-PisaacRuntimeDir` remains a launcher-only development build and does not contain game data.

Bundling makes the APK much larger. The final package must still fit Android's APK/install size limits and the device must have enough free storage for both the APK and its extracted private runtime. Do not upload proprietary game files or generated game-derived outputs to GitHub Actions.

## Android compatibility and actual gameplay verification

The runtime host depends on WebAssembly JSPI, WebGL 2, and WebAudio. The Android host has a working CI build and now supports streamed HTTP byte-range reads needed by the upstream reader. That is only host groundwork: a feature-presence check is not proof that the full game will boot. After a J511-compatible runtime exists and is bundled locally, verify startup, title screen, a complete run, audio, saves, Lua mods, and touch controls on the actual device.

## Licensing and privacy

The upstream port's own code is GPL-3.0-or-later; consult its LICENSE and preserve required notices for any derivative. The game and its assets remain the property of their rights holders. This repository does not provide or redistribute them.
