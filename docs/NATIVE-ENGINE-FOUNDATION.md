# Native Android engine foundation

This is an original, clean-room Android engine foundation. It does not contain
The Binding of Isaac code, artwork, audio, maps, or other proprietary assets.

## Current prototype

- C++17 engine core compiled with the Android NDK.
- OpenGL ES 2 renderer with a generated test arena and placeholder player.
- Native frame update and touch-driven movement.
- Android-generated PCM shot sound through AudioTrack.
- Versioned local JSON save for the prototype player's position.
- Landscape immersive test activity, separate from the launcher.

## Build

Android CI installs CMake and the NDK and compiles the native library for
arm64-v8a, armeabi-v7a and x86_64.

The prototype activity is intentionally not wired into the launcher yet. It is
a runtime-engine test surface, not a playable Repentance+ implementation.
