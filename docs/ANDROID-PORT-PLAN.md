# Android Port Plan — Repentance+

## Product goal

Build an independent Android app that runs the user's own copy of **The Binding of Isaac: Repentance+**. The app must not bundle proprietary game executables or assets. Performance and broad mod compatibility are core requirements.

## Technical direction to investigate

The strongest public lead found so far is **The Browsing of Isaac** (chiikabu/the-browsing-of-isaac). Its documentation describes a pipeline that recompiles the Windows Repentance+ executable to WebAssembly using Ghidra p-code, C, and Emscripten, with host shims for Win32, OpenGL, OpenAL, and the C runtime. It reports support for Lua 5.3.3 mods, imported ZIP/folder mods, saves, and a REPENTOGON-compatible Lua layer.

This is a research lead, not yet an adopted dependency. Before integrating anything, verify:
- The repository's current license and all third-party/submodule licenses.
- Which files are original host/tooling code versus generated or game-derived output.
- Whether the build can be run reproducibly from the user's own legally obtained Repentance+ executable.
- Whether Android System WebView supports the required WebAssembly JSPI, WebGL 2, and WebAudio features on target devices.
- Whether a local/offline Android app can serve the runtime assets without relying on a remote website or CDN.
- Whether the touch input, audio, save storage, mod storage, and file import paths can be adapted cleanly to Android.

Do not copy, distribute, or commit proprietary game code, executables, assets, Steam files, or generated game-derived binaries. Keep the user's game files local to their own build/runtime environment.

## Required feature pillars

1. **Game file import** — select the user's own Repentance+ installation and validate the expected version and required files.
2. **Game runtime** — launch the actual Repentance+ game code, not a mock screen or a Windows emulator placeholder.
3. **Android controls** — reliable touch controls, adjustable layout, pause/menu navigation, and optional controller support.
4. **Performance** — first establish a correct playable baseline; then profile CPU, GPU, memory, loading, and battery use on real devices.
5. **Mods** — support the game's Lua mod system where technically possible, import mods from ZIP/folder, enable/disable mods, preserve load order, and expose useful logs. Track compatibility separately for ordinary Repentance+ Lua mods and native/EXE extensions such as REPENTOGON.
6. **Saves and settings** — persistent local saves/options with safe import/export and backups.

## Milestones

- [ ] A: Audit the WebAssembly port's build pipeline, license boundaries, and Android browser-feature requirements.
- [ ] B: Prove a minimal WebAssembly/WebGL2/JSPI runtime in Android WebView on the target phone.
- [ ] C: Build the game runtime locally from the user's own Repentance+ files; keep proprietary outputs out of Git.
- [ ] D: Embed the runtime in the existing Android app and load it fully offline.
- [ ] E: Verify boot, title screen, a complete run, audio, save persistence, and touch controls.
- [ ] F: Verify Lua mod discovery, loading, errors/logging, and ZIP/folder import.
- [ ] G: Profile and optimise on real Android devices.
- [ ] H: Evaluate REPENTOGON compatibility separately; native EXE hooks cannot be assumed to work in WebAssembly.

## Current status

The Android launcher already exists and works for the user. The actual Repentance+ runtime is not yet integrated. No claim of gameplay or mod compatibility should be made until it has been tested on-device.
