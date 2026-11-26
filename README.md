# Repentance+ Android — Native / No-Runtime Track

This branch is the **native Android engine track**. The launcher has no WebView game runtime, no WASM runtime ZIP import, and no PC executable launch path.

The app is an independently implemented engine that will read data selected by the user from their own legally obtained installation. This repository contains original engine code and tooling, not proprietary game executable code or bundled game assets.

## Classic Repentance asset compatibility

The native engine targets Repentance+ gameplay while accepting a user's classic
Repentance resources directory as the shared base artwork/data pack. Resource
discovery validates the actual game layout (`gfx` plus `rooms` or `xml`) rather
than trusting a folder name, so selecting a parent directory or a nested
unrelated `resources` folder does not silently load the wrong data.

Classic assets do not contain Repentance+ exclusive additions or later gameplay
changes. Those must be implemented or supplied separately; missing resources
must be reported rather than represented as supported content.

## Current implementation
- Portable C++20 simulation library in `native-engine/`.
- Android JNI shared library built with the NDK.
- Kotlin prototype room calls the C++ world for player movement and room-boundary collision.
- Android launcher selects and remembers a local game-data folder.
- Two-finger touch movement and shooting prototype; the current enemies, tears, HUD and room artwork are still prototype Kotlin code.
- CMake unit tests and GitHub Actions CI.

## Build
Native core on desktop:
```sh
cmake -S native-engine -B build/native
cmake --build build/native
ctest --test-dir build/native --output-on-failure
```

Android APK requires JDK 17, Android SDK 34, NDK 27.2.12479018 and CMake 3.22.1:
```sh
gradle assembleDebug
```

## Architecture / roadmap
1. **Engine core:** deterministic world, entities, physics, projectile and damage systems.
2. **Android integration:** JNI, native rendering, lifecycle, touch and audio.
3. **Resource pipeline:** safe read-only parsers for user-selected XML, ANM2, STB, graphics and audio.
4. **Gameplay:** room layouts, player stats, tears, enemies, bosses, items, synergies, doors, floors and progression.
5. **Persistence:** seeds, run state, unlocks and settings.
6. **Modding:** embedded Lua, documented callbacks, custom entities/items and a compatibility layer. Existing PC mods and REPENTOGON are goals, not guaranteed compatibility.

## Important limitations
The current test room is **not Repentance+ gameplay**. It is a small prototype proving that Android can call the native C++ simulation. The imported game-data folder is currently remembered but is not yet parsed by the engine. Mod selection is remembered but mods are not loaded yet.

Full PC mod support and REPENTOGON compatibility require substantial API reimplementation and testing. They must not be advertised as working until verified.

## Rules for this track
- No browser, WebView, WebAssembly runtime, or runtime ZIP.
- Never bundle proprietary game assets or executable code.
- Treat imported game files as data; validate paths, sizes and formats.
- Keep simulation deterministic and testable outside Android.
- Do not claim compatibility until the relevant format/API is implemented and tested.
