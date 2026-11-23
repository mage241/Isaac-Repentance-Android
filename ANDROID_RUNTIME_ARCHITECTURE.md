# Android WebAssembly runtime architecture

## Goal

Run the actual Repentance+ engine on Android by hosting the existing WebAssembly recompilation in Android WebView. Do not recreate Isaac's gameplay in a new engine: that would be a separate game, not a port.

## Runtime path

1. **Engine distribution** — the upstream build produces the browser distribution (HTML, ES modules, WebAssembly module, segment data, archive/index files and game data). This repository does not contain those proprietary game files or a compiled game distribution.
2. **Private installation** — the Android app stores a complete distribution in app-private storage. The existing `GameRuntimeStore` validates and extracts it without exposing game data to a server.
3. **Local secure origin** — `GameRuntimeActivity` serves the distribution at `https://isaac.local/`. WASM responses use `application/wasm`; archive reads support bounded byte slices and streamed base64 for the upstream host.
4. **Browser host** — Android System WebView provides WebAssembly + JSPI, WebGL 2 and WebAudio. The runtime's own touch layer handles movement, shooting, menus and item actions.
5. **Android integration** — lifecycle pause/resume, controller routing, vibration and app-managed save export can be hardened without changing the game engine.

## Device compatibility gate

`RuntimeProbeActivity` tests from the same `https://isaac.local` secure-origin scheme used by the game host:

- secure context
- WebAssembly validation and streaming compilation with the correct WASM MIME type
- WebAssembly JSPI (`Suspending` and `promising`)
- WebGL 2 context creation
- WebAudio availability
- Android and WebView versions for diagnosis

Passing means the browser host exposes the required primitives; it does not prove the full game distribution boots or runs at an acceptable frame rate.

## Build boundary

The Android host, secure local file server, capability checks, input bridge and packaging pipeline can be implemented and CI-built without proprietary content. The actual game module and data cannot be generated from the launcher alone. A playable build still requires the compatible upstream engine-build input at the separate build stage.

## Current status

- Android WebView host and private runtime storage: present on `main`.
- Native renderer experiment: separate draft PR; not the Isaac engine and not part of this path.
- Secure-origin browser capability probe: implemented in this branch.
- Actual Repentance+ WebAssembly distribution: not present.
- Full game boot and on-device performance: not yet tested.
