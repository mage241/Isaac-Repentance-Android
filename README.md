# Isaac Repentance Android — launcher and WebAssembly runtime host

An experimental Android launcher for a locally built WebAssembly distribution of *The Binding of Isaac: Repentance+*. The launcher does not include the game or compile it on the phone.

## Current status

- Kotlin Android launcher and original-game-folder picker.
- Runtime ZIP importer with path traversal checks, entry limits, and an unpacked-size limit.
- Local WebView host that serves the imported files from the app's private storage under `https://isaac.local`.
- Android WebView capability probe and device diagnostics.
- PowerShell helper to package a PC-built shipping distribution into the ZIP layout accepted by the app.

**The game has not yet been verified as playable on Android.** A successful import only confirms that the expected files are present. WebAssembly JSPI, WebGL 2, WebAudio, input, memory use, and actual gameplay still need testing on real devices.

## Build the runtime ZIP

The upstream port must first be built on a PC using the user's own game copy and the toolchain described in its [development guide](https://github.com/mage241/the-browsing-of-isaac/blob/main/docs/DEVELOPING.md).

See [docs/BUILD-ANDROID-RUNTIME.md](docs/BUILD-ANDROID-RUNTIME.md) for the shipping and packaging steps. The helper is:

```powershell
.\tools\package-runtime.ps1 -DistPath "C:\path\to\the-browsing-of-isaac\.scratch\game-dist"
```

Then transfer the generated ZIP to the phone and import it in the launcher.

## Build the Android app

Open the repository in Android Studio, or use the GitHub Actions workflow. A successful workflow run uploads an `app-debug.apk` artifact.

## Game data and licensing

This repository does not contain game binaries, game assets, Steam files, or third-party runtime binaries. Use only a game copy you are legally entitled to use. Do not upload proprietary game files or the generated runtime ZIP to this repository.

The browser port's code is GPL-3.0-or-later. That licence does not grant rights to the proprietary game code, assets, or data. Any future third-party runtime integration must retain its own licence notices and redistribution requirements.

## Known unfinished work

- Verify that the current Android System WebView supports the exact WebAssembly features required by the port.
- Boot and test the imported runtime on real Android hardware.
- Fix any file-serving, graphics, audio, input, lifecycle, or memory issues found.
- Implement and test Android-side mod-folder integration. The upstream browser port has Lua mod support, but this launcher does not yet expose full mod support.
- Measure performance before making any FPS promises.
