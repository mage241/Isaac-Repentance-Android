# Android WebView runtime gate

This is a device-side gate for the bundled WebView host, not a game boot test.

## Why this gate exists

The Android app serves the local runtime at `https://isaac.local/`. Testing a browser in another app is not equivalent: Android System WebView version, GPU driver, secure-origin behavior, and app WebView settings all affect the result.

The upstream runtime's development notes identify WebAssembly JSPI, WebGL 2, and WebAudio as required browser capabilities. The current Android probe therefore checks those explicitly. It also runs small compile/instantiate, streaming-WASM, Worker, IndexedDB, and WebAudio-context tests rather than relying only on property presence.

## Run it

1. Install the development APK on the target Android device.
2. Open **TEST ANDROID WEBVIEW** from the launcher.
3. Wait for asynchronous checks to finish.
4. Record the Android version, Android System WebView version, and every PASS/MISSING result.
5. Repeat after updating Android System WebView if a required capability is missing.

The probe creates and removes only a tiny temporary IndexedDB database and, if available, one temporary OPFS file. It does not read the user's game files.

## Required results before runtime integration

| Capability | Required result | Reason |
|---|---|---|
| Secure context | PASS | Local HTTPS origin must expose secure-context APIs |
| WebAssembly API | PASS | Engine is compiled to WASM |
| JSPI | PASS | Required by the current upstream runtime build |
| WASM compile + instantiate | PASS | Confirms actual engine-module compilation path |
| WASM streaming compile | PASS | Confirms streaming path used by modern browser hosts |
| WebGL 2 | PASS | Upstream renderer requires WebGL 2 |
| WebAudio API and context creation | PASS | Audio host requires WebAudio |
| Worker creation and execution | PASS | Runtime uses worker-based file/asset work |
| IndexedDB read/write | PASS | Browser-side persistence capability |

SharedArrayBuffer is informational for the current single-threaded host. OPFS is also informational: the Android host stores the runtime and imported game data in app-private files and serves them locally; OPFS is not treated as a hard blocker.

## What a pass does not prove

A passing probe does not prove that the J511 engine has been lifted, linked, or booted. It also does not prove GPU correctness, stable frame pacing, audio output, save compatibility, Lua mod support, REPENTOGON compatibility, or touch-control behavior. Those require the actual J511-compatible runtime and end-to-end device tests.

Do not mark the project playable based only on a successful Gradle build, a structurally valid runtime package, or this probe.
