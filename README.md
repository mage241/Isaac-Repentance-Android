# Repentance+ Android — Native / No-Runtime Track

This branch is the **native Android engine track**. It does not embed, download, launch, or require a WebAssembly/browser runtime, PC executable, or prebuilt runtime ZIP.

The app will be an independently implemented engine that reads game data selected by the user from their own legally obtained installation. This repository will contain original engine code and tooling, not copyrighted game assets or executable files.

## Goal
Build a faithful Android implementation incrementally: room rendering, player movement, tears, enemies, collisions, pickups, room transitions, progression, audio, save data, and a documented mod API. Existing PC mods and REPENTOGON are compatibility goals, not assumed to work automatically.

## Architecture
- native-engine/: portable C++ engine core, independent of Android UI.
- Android app layer (next milestone): Kotlin/Java activity, Android Storage Access Framework import, JNI bridge, lifecycle and touch input.
- Renderer (next milestone): native OpenGL ES 3 renderer with a software-testable simulation core.
- Content layer (next milestone): read-only parsers for user-selected XML/ANM2/STB and image/audio assets. No game assets are committed.
- Mod layer (later): Lua runtime, callbacks, entity/data registration and compatibility shims. REPENTOGON-specific APIs require separate implementation and testing.

## Current status
The native engine core is at its first foundation milestone. It is **not playable yet**. The first goal is to compile and test deterministic simulation primitives before adding Android rendering and content parsing.

## Build native core
    cmake -S native-engine -B build/native
    cmake --build build/native
    ctest --test-dir build/native --output-on-failure

## Rules for this track
- No browser, WebView, WASM runtime, or runtime ZIP.
- Never bundle game assets or proprietary executable code.
- Treat the user's imported game files as data; validate paths and file sizes.
- Keep simulation deterministic and testable outside Android.
- Do not claim PC mod compatibility until the corresponding API is implemented and tested.
