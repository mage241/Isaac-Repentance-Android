# Android Port Plan — Native / No Runtime

## Product goal
Build an independently implemented Android engine for The Binding of Isaac: Repentance+ that reads the user's own legally obtained game data. The Android app must not launch the Windows executable, run a browser runtime, or require a generated runtime ZIP.

## Architecture
- **Native simulation:** portable C++20 world, entity, movement, projectile, collision and damage systems.
- **Android host:** Kotlin UI, Android Storage Access Framework, JNI bridge and lifecycle handling.
- **Renderer:** native OpenGL ES 3 renderer; the current room drawing remains a temporary Kotlin Canvas prototype.
- **Resources:** bounded, read-only access to the user's selected data folder. Parse XML definitions, ANM2 animation metadata, STB room data, spritesheets, sound effects and music without modifying source files.
- **Audio:** native Android audio backend with streamed music and short sound effects.
- **Modding:** embedded Lua VM, documented game callbacks and registration APIs; later compatibility shims for common Repentance+ mod APIs.
- **Persistence:** local save slots, settings, seeds, unlocks and safe backups.

## Required feature pillars
1. Correct resource discovery and format validation.
2. Faithful player, tears, enemies, collisions, pickups and room transitions.
3. Room and floor generation, bosses, items, synergies, characters and progression.
4. Native rendering, animation, sound and input.
5. Save data and settings.
6. Lua mod loading, mod ordering, error logs and custom content registration.
7. Device profiling and performance tuning.
8. Separately evaluated compatibility for REPENTOGON APIs that can be reproduced safely and technically.

## Milestones
- [x] A: Establish a portable C++ simulation library and CI tests.
- [x] B: Add JNI and call the C++ world from the Android prototype.
- [x] C: Remove the WebView/runtime ZIP path from the native branch.
- [x] D: Add a bounded read-only SAF scanner for game data structure.
- [ ] E: Parse and validate actual game XML/ANM2/STB files.
- [ ] F: Replace placeholder Canvas rendering with a native OpenGL ES renderer.
- [ ] G: Implement native projectile/enemy systems, rooms, items and progression.
- [ ] H: Add audio, saves and full Android lifecycle support.
- [ ] I: Add Lua mod runtime and a tested Repentance+ mod API compatibility layer.
- [ ] J: Evaluate REPENTOGON extensions individually; no blanket compatibility claim.
- [ ] K: Profile and optimise on physical Android devices.

## Current status
The native C++ library has a deterministic simulation core and basic projectile/damage logic. Android JNI currently drives player movement in a prototype room. The launcher can select a game-data folder and perform a bounded structural scan.

This is **not yet a playable Repentance+ port**: game resources are not parsed into the engine, rendering still uses placeholder prototype code, and the full game systems, audio, saves and mod loader remain to be implemented.

## Legal and technical boundaries
- Do not commit proprietary executables, generated game-derived binaries or copyrighted assets.
- Treat user-provided game files as local data and do not upload them.
- Reimplement engine behavior independently; do not claim exact format/API compatibility until tested.
- Full PC mod compatibility and REPENTOGON compatibility are separate goals and may be limited by platform-specific extensions.
