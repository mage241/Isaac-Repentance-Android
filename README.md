# Isaac Repentance Android

An experimental Android host for a locally built WebAssembly version of **The Binding of Isaac: Repentance+**. The goal is to run a compatible personal game build offline on Android; this repository does not distribute the game.

## Current status

- Android launcher and local WebView runtime host are implemented.
- Runtime ZIP import remains available for development builds.
- A local Gradle option can bundle a private runtime distribution directly into a personalized APK, so that build does not need a separate runtime ZIP import.
- The actual game runtime has **not** yet been built and verified on an Android device. Do not treat a successful APK build or runtime package validation as proof that gameplay works.
- Mod support and performance optimization are later milestones, after a real game boot is verified.

## Technical direction

The current runtime lead is [The Browsing of Isaac](https://github.com/chiikabu/the-browsing-of-isaac). It recompiles game code to WebAssembly. Its own build documentation defines the exact compatible game input, version, and toolchain. This project does not bypass DRM or supply missing game files.

## Build

A normal GitHub Actions build creates the launcher-only development APK.

To create a personal APK containing a locally generated runtime, first build and verify the upstream distribution, then run from this repository root:

```sh
gradle assembleDebug -PisaacRuntimeDir=/absolute/path/to/game-dist
```

The resulting APK is at `app/build/outputs/apk/debug/app-debug.apk`. The runtime directory is a private local build input and must not be committed or sent to CI. See [the runtime build guide](docs/ANDROID_RUNTIME_BUILD.md).

## Files and licensing

Use only game files you are entitled to use. Do not commit or upload proprietary game executables, assets, or generated game-derived runtime files. Follow the upstream project's GPL-3.0-or-later license and all applicable third-party notices.
