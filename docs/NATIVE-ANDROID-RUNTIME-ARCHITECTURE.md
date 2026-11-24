# Native Android Runtime — Architecture Foundation

## Goal

Run the user's own legally obtained copy of The Binding of Isaac: Repentance+ on Android. The Android app must execute the original game logic; a visual remake or mock launcher is not an acceptable substitute.

This document starts a native-runtime investigation. It is not a claim that a working engine exists.

## Current baseline

The current Android app is a Kotlin launcher plus a WebView host for a separately built WebAssembly distribution. It can import and serve that distribution locally, but it does not execute the Windows game executable itself.

The audited Repentance+ J511 executables supplied for analysis are 32-bit x86 PE files (IMAGE_FILE_MACHINE_I386). Android phones generally run ARM64, so directly loading the EXE as an Android library is not possible. A CPU/OS compatibility strategy or a substantial reimplementation is required.

## Backend research — current findings

The initial idea of selecting a generic x86 emulator is not sufficient. The execution backend must handle **32-bit Windows PE**, not merely x86 Linux ELF.

- **FEX:** Its own FAQ says the full FEX Linux userspace is not an Android target because Android's syscall, filesystem, and GPU interfaces differ. FEXCore may be buildable as a library, but that alone does not provide a Windows process environment. Source: https://wiki.fex-emu.com/index.php/FAQ
- **Box86:** Box86 is an x86 **Linux userspace** emulator, not a PE loader or Win32 implementation. Its documentation describes a 32-bit ARM host userspace requirement and says a 64-bit ARM setup needs a 32-bit subsystem. Wine-i386 is a separate component. This is a possible research lead, not a plug-in Android solution. Sources: https://github.com/ptitSeb/box86 and https://github.com/ptitSeb/box86/blob/master/docs/X86WINE.md
- **Winlator:** Winlator demonstrates an Android packaging architecture built around Wine plus Box86/Box64 and graphics translation. Its README does not prove that this particular 32-bit J511 game, its graphics API, or its dependencies will work on our target phone. Source: https://github.com/brunodev85/winlator

### Current decision

Do not embed FEX as if it were Android-ready. Do not assume Box86 alone can execute the Windows EXE. The leading avenue to investigate is a minimal Android-hosted Wine/Box86-compatible stack for 32-bit Windows, with careful verification of the target device's supported ABIs and graphics path. If that proves impractical, compare a dedicated PE/x86 execution backend with a larger compatibility layer.

A "custom runtime" can still be our own Android application, lifecycle, storage, game integration, diagnostics, and platform glue while relying on correctly licensed third-party CPU/Windows compatibility components. Rewriting an entire x86 CPU and Win32 from zero is not the default plan.

## Non-negotiable requirements

- Execute original Repentance+ game logic, not a substitute game.
- Use game files supplied by the player from a copy they are entitled to use.
- Keep executables, proprietary archives, generated game-derived code, and runtime game assets out of this repository.
- Keep the Android launcher and its existing file-selection/storage work where useful.
- Do not claim compatibility until a real J511 build boots and is tested on the target phone.
- Treat ordinary Lua mods and native/EXE extensions as separate compatibility targets.

## Runtime layers

The native runtime is divided into independently testable layers:

1. **Executable and ABI layer**
   - Parse and validate the J511 PE image and its sections/import table.
   - Establish the exact x86 instruction-set, calling-convention, exception, thread, and memory requirements used by the executable.
   - Select a compatible x86 execution backend only after a device-side proof.
   - Never assume that an ARM64 Android process can load a 32-bit Windows PE directly.

2. **Windows API compatibility layer**
   - Implement only the Win32 APIs actually required by the game, behind explicit interfaces.
   - Track every imported function as implemented, stubbed, or unsupported.
   - A stub must fail visibly when called; it must not silently pretend success.

3. **Game platform layer**
   - Window/surface lifecycle and graphics context.
   - Audio device and mixing.
   - Keyboard, touch, and controller input.
   - File paths, save data, configuration, timing, threads, and synchronization.

4. **Game integration layer**
   - Load the player's game archives and loose files using the game's expected layout.
   - Preserve the game's own Lua/mod loading behavior where possible.
   - Keep native extensions such as REPENTOGON out of the initial compatibility promise until separately investigated.

5. **Android application layer**
   - Kotlin owns permissions, Storage Access Framework access, lifecycle, install validation, and user-facing diagnostics.
   - Native C/C++ owns the low-level runtime boundary.
   - JNI is a narrow, versioned interface rather than a bridge for every game call.

## First engineering milestones

### N0 — Establish the executable contract
- Record J511 executable fingerprints and PE geometry from the existing audit.
- Produce a machine-readable inventory of sections, imports, relocations, and relevant runtime assumptions.
- Compare both known J511 executable variants; do not assume they are interchangeable.
- Identify the minimum API and instruction coverage needed for a controlled startup experiment.

### N1 — Prove the execution backend
- Inspect the target phone's supported ABIs, Android version, GPU renderer, and graphics API.
- Evaluate candidates against Android's Bionic environment, 32-bit x86 execution, Wine integration, threading, signals/exceptions, and graphics/audio integration.
- Build a tiny, original test program (not game code) that exercises the required CPU, memory, import-call, thread, and exception behavior.
- Run it on the target Android device and capture logs and performance.
- Select an approach only after the proof passes. If no candidate fits, document the requirements for a custom interpreter/recompiler before writing a large engine.

### N2 — Build the native host
- Add a CMake-based Android native library and a small JNI lifecycle API.
- Add structured logging, capability reporting, and deterministic shutdown/restart.
- Keep the host initially independent of proprietary game files.

### N3 — Implement required platform APIs
- Implement and test the Win32/API subset discovered in N0.
- Add graphics, audio, input, filesystem, timing, and threading backends incrementally.
- Maintain a test matrix for each API and fail clearly on unsupported calls.

### N4 — First real-game boot
- Load the player's J511 executable and data locally.
- Reach a reproducible boot milestone with logs and crash diagnostics.
- Do not mark the game playable until the title screen and a real gameplay session work on-device.

### N5 — Compatibility and performance
- Validate saves, audio, controls, transitions, and longer sessions.
- Profile CPU, GPU, memory, thermal behavior, and battery use on the target phone.
- Add Lua mod loading only after the unmodded game is stable.

## Architecture decision rules

- Prefer reuse of compatible, properly licensed open-source CPU/OS components over reimplementing an entire x86 processor and Windows environment.
- Reuse does not mean blindly embedding a desktop Linux distribution or a Windows emulator. Android-specific process, filesystem, graphics, audio, and lifecycle constraints must be proven.
- If a candidate depends on a separate Linux userspace, treat packaging, storage size, startup time, and device performance as explicit engineering risks.
- Do not choose a backend based on a successful APK build alone. The proof must execute a small x86 test workload on the actual Android device.
- Keep the existing WebAssembly work isolated as a fallback/research branch; it is not the architecture for this native route.

## Current status

**N0 planning started. N1 not yet proven. The native JNI host is a smoke-test scaffold, not a game runtime.**

The immediate next step is to add device capability reporting and then prove a 32-bit Windows execution path on the actual Android device before implementing the game-facing APIs.

## N2 progress — versioned JNI host

The Android host now exposes a small versioned JNI contract:
- `nativeApiVersion()` reports API version 1.
- `nativeInitialize()` marks the host initialized and returns an explicit status.
- `nativeStatus()` reports the current host state.
- `nativeShutdown()` clears the host state.

The launcher checks the API version before initialization. The native state is idempotent and uses an atomic flag so future worker-thread integration has a defined state boundary.

**This remains lifecycle scaffolding only.** There is no CPU emulator, PE loader, Wine/Win32 layer, graphics backend, or game execution in this commit. The next meaningful proof is still a separately built original x86 test workload running through a selected backend on the target phone.
