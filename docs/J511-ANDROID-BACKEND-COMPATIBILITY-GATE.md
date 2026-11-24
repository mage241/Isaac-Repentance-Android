# J511 Android Backend Compatibility Gate

## Purpose

This note records the compatibility requirements that must be proven before selecting and embedding an x86/Windows execution backend for Repentance+ J511. It prevents a common category error: an x86 Linux emulator is not, by itself, a Windows executable runtime.

## Known target contract

- The audited J511 executable is a 32-bit x86 Windows PE image (I386).
- The Android host is ARM-based and uses Android's Bionic runtime.
- The game must run its original code; a launcher-only build or visual substitute does not satisfy the project goal.
- The runtime must be packaged and controlled by this Android project, while respecting the licenses of any third-party components.

## Candidate assessment

| Candidate | What it provides | Missing requirement / risk | Current decision |
|---|---|---|---|
| Box86 alone | x86 Linux userspace instruction translation on a 32-bit ARM Linux host | Does not load Windows PE or implement Win32; expects a 32-bit Linux userspace and libraries | Not sufficient |
| Box86 + Wine-i386 | A known x86 Windows-on-ARM Linux arrangement | Requires a working 32-bit ARM Linux userspace, Wine i386, compatible libraries, process/thread/signal behavior, and graphics/audio integration; Android Bionic is not interchangeable with glibc | Research candidate only |
| Box64 + Wine | x86-64 Windows compatibility route on ARM64 | J511 is 32-bit x86, so Box64 alone is the wrong CPU target | Not the J511 path |
| FEX | x86/x86-64 Linux user-mode translation | Full Linux userspace is not an Android target by itself; it does not supply Win32 | Do not select as a drop-in |
| Full custom x86 interpreter + Win32 layer | Maximum control over Android integration | Enormous implementation and compatibility scope; would still need graphics, audio, threading, filesystem, and Windows API behavior | Last resort, not assumed |

## Android-specific distinction

`Build.SUPPORTED_32_BIT_ABIS` reports Android application ABIs supported by the device. A reported `armeabi-v7a` ABI is useful evidence that Android can run 32-bit ARM apps, but it does **not** prove that a complete 32-bit Linux/glibc userspace exists or that Box86 and Wine-i386 can run inside the app sandbox.

Likewise, a successful Android NDK build only proves that our JNI library compiles for the selected Android ABI. It does not prove x86 instruction translation, Windows PE loading, Win32 behavior, or game compatibility.

## Required proof before backend selection

A candidate is a **GO** only after all of these are demonstrated on the target Android device:

1. The Android package can initialize the candidate backend without root.
2. The backend can execute a small original 32-bit x86 test program (not game code).
3. The test can call through the intended Windows compatibility layer and return a known result.
4. Memory allocation/protection, callbacks, threads, synchronization, and exception/signal behavior needed by the game are tested.
5. A minimal graphics and audio path can be opened and closed across Android activity pause/resume.
6. Logs identify the exact backend build, ABI, and each passed/failed test. Unsupported behavior must fail visibly.

A host-side test or a green APK build is not a substitute for this device-side proof.

## Proposed implementation sequence

### Gate A — confirm Android host capabilities
- Capture device model, Android API, supported 32-bit and 64-bit ABIs, RAM, Vulkan version, and graphics renderer.
- Keep this information in diagnostics; do not infer compatibility from the model name alone.

### Gate B — validate the 32-bit Linux compatibility environment
- Determine whether an Android-hosted 32-bit ARM userspace can be packaged and launched without root.
- Verify its libc and dynamic-loader requirements against the Android process boundary.
- Establish how the x86 guest's Linux system calls and Wine-i386 dependencies are serviced.
- Reject the candidate if this requires an unmaintainable or unsafe collection of binary patches.

### Gate C — run an isolated x86/Windows proof
- Build a tiny original 32-bit x86 test executable.
- Run it through the candidate CPU and Windows compatibility layers.
- Capture startup, import-call, thread, memory, and shutdown results.
- Only then add game-specific PE loading or platform APIs.

### Gate D — game compatibility audit
- Generate a complete import, relocation, and PE-section inventory for the selected J511 executable.
- Map each required API to implemented, unsupported, or not-yet-tested status.
- Identify the game's graphics API and required Windows runtime dependencies before writing shims.

## Current decision

**No execution backend is selected yet.** Box86 + Wine-i386 remains a research candidate, not an Android-ready solution. The next engineering milestone is Gate A/B followed by a device-side x86/Windows proof. Until those pass, the native JNI host remains lifecycle scaffolding and the app must not claim to run Repentance+.

## References

- Box86 documents itself as an x86 Linux userspace emulator and describes the 32-bit host userspace requirement: https://github.com/ptitSeb/box86
- Box86's Wine notes describe using Box86 with Wine-i386 on ARM Linux: https://github.com/ptitSeb/box86/blob/master/docs/X86WINE.md
- Winlator describes its Android architecture as Wine plus Box86/Box64, but its current README describes running x86-64 Windows applications: https://github.com/brunodev85/winlator
- FEX FAQ explains why its full Linux userspace is not a direct Android target: https://wiki.fex-emu.com/index.php/FAQ