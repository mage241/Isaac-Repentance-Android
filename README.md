# Isaac Repentance Android — launcher and runtime research

An experimental Android launcher exploring whether a user's own copy of **The Binding of Isaac: Repentance+** can be run on Android.

## Current milestone

- Kotlin Android launcher builds through GitHub Actions.
- The app can select and remember the user's game folder and optional mods folder.
- The app now displays device diagnostics: Android version, reported chipset, supported CPU ABIs, RAM, and reported Vulkan hardware features.
- These diagnostics are used to assess runtime feasibility; they do not prove that the game or a compatibility layer will work.

## Runtime status

**The game is not playable from this app yet.** Repentance+ is listed for Windows. A possible technical route is a Windows compatibility stack using Wine and x86-64 translation (such as the general approach used by Winlator), but this repository does not yet contain or integrate that runtime.

The next engineering steps are to collect device diagnostics, choose a legally redistributable runtime integration strategy, and validate the game launch path on real hardware before enabling the Launch button.

## Files and licensing

This repository does not contain game binaries, game assets, Steam files, or third-party runtime binaries. Use only a game copy you are legally entitled to use. Do not upload proprietary game files here.

Any future third-party runtime integration must preserve its own licence notices and redistribution requirements.

## Build

Open the repository in Android Studio, or use the GitHub Actions workflow. A successful workflow run uploads `app-debug.apk` as an artifact.
