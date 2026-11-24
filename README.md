# Isaac Repentance Android

An experimental Android host project targeting **The Binding of Isaac: Repentance+ 1.9.7.19.J511**.

## Target and architecture

The active reverse-engineering target is J511. The existing upstream browser recompiler is based on J460, so its generated code and address-specific host logic cannot simply be reused for J511. J511 needs its own executable analysis, lifted code, import/Win32 compatibility layer, boot layout, and validation.

The intended product is one Android APK containing the runtime. The project is not intended to require a separate runtime download after installation.

## Current engineering status

- Android launcher and runtime-host scaffolding exist.
- The Android host has a local HTTPS origin and archive byte-range serving support.
- J511-specific Ghidra export, PE/static-analysis, lift-input, boot-layout, and audit tools are in this repository.
- CI checks the J511 tooling and builds the Android debug APK.

**The game is not playable yet.** The J511 tools currently produce analysis and lift inputs; they do not yet produce a complete bootable game runtime. In particular, J511 import shims and ABI/purge measurements, J511-specific semantic lift patches, host integration, WebAssembly compilation, and real Android boot testing remain.

## J511 build guide

See [docs/J511_BUILD_PIPELINE.md](docs/J511_BUILD_PIPELINE.md) for the reproducible Ghidra export, static-analysis, and C-lift sequence, plus the remaining blockers.

## Milestones

1. Produce and validate a fresh J511 Ghidra export and static-analysis set from an authorized J511 executable.
2. Complete J511 import/ABI analysis and implement the required host shims.
3. Lift and compile the J511 game code into the browser-compatible runtime.
4. Integrate the runtime, game-data access, saves, touch controls, and mod support into the Android APK.
5. Test startup, menu, gameplay, audio, saves, and mods on a real Android device; then profile and optimize.

## Game files and licensing

This repository does not contain proprietary game executables, assets, Steam files, or generated game-derived outputs. Use only game files you are legally entitled to use. Do not upload proprietary game files to this repository or commit generated game-derived binaries.

Third-party runtime components must retain their license notices and comply with their redistribution terms.

## Build

Open the repository in Android Studio, or use the GitHub Actions workflow. A successful workflow run uploads an Android debug APK artifact. A successful APK build verifies the Android project only; it does **not** mean the game runtime is complete or playable.
