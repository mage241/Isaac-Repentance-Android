# J511 game-folder inventory (Dropbox metadata inspection)

Inspection date: 2026-11-24

This note records metadata and text extracted from the user's Dropbox copy of the Repentance+ game folder. It is deliberately **not** a binary reverse-engineering report: the Dropbox connector exposed file metadata and extractable text, but did not provide the raw bytes of `isaac-ng.exe` to the analysis environment. No hashes, PE fields, imports, functions, or disassembly are newly asserted here.

## Executable identity already established in prior analysis

The user's `isaac-ng.exe` was previously fingerprinted as:

- Size: 9,347,072 bytes
- SHA-256: `d8014a5d998a02ce1da894e125caf61b233a871894a231b5597ec68c926785e1`
- PE machine: i386 / PE32
- Version marker: Repentance+ 1.9.7.19.J511
- Dropbox metadata content hash: `b4a743a6340fe3f8794588b53a531c6602f0b5a1af8dd39202d620089964db0a` (Dropbox content-hash format; **not** a SHA-256 substitute)

Those binary facts are carried forward from the earlier analysis; they were not recomputed from Dropbox in this inspection. The current version-history reference lists J511 as the 2026-11-21 patch, newer than J460 (2026-04-20).

## Dropbox folder inventory

Root folder: `/Repentance+/The Binding of Isaac Rebirth/`

The immediate root listing contains the EXE, resource/data/mod/tools folders, and Windows dependencies. Notable entries:

| Entry | Size | Relevance |
|---|---:|---|
| `isaac-ng.exe` | 9,347,072 B | Target J511 executable |
| `EOSSDK-Win32-Shipping.dll` | 14,938,576 B | Epic Online Services dependency |
| `OpenAL32.dll` | 3,176,462 B | Windows audio dependency |
| `libcurl.dll` | 4,426,824 B | Networking dependency |
| `steam_api.dll` | 924,824 B | 32-bit Steam API library |
| `steam_api64.dll` | 1,068,696 B | 64-bit Steam API library also present |
| `Lua5.3.3r.dll` | 207,360 B | Lua 5.3 runtime variant |
| `Lua5.3.3f.dll` | 207,360 B | Lua 5.3 runtime variant |
| `lua51.dll` | 374,272 B | Lua 5.1 runtime also present |
| `libtheoraplayer.dll`, `libtheora.dll`, `libvorbis.dll`, `libogg.dll` | various | Video/audio codec dependencies |
| `msvcr100.dll`, `msvcp100.dll`, `msvcr110.dll`, `msvcp110.dll`, `vccorlib110.dll` | various | Microsoft runtime dependencies |

The presence of both 32-bit and 64-bit named dependencies should not be interpreted as proof that the 64-bit DLLs are loaded by this 32-bit executable. The actual import table still needs fresh binary analysis.

## Resource archive inventory

Under `resources/packed/` the folder contains these large game archives (sizes from Dropbox metadata):

- `afterbirthp.a`: 614,463,446 B
- `repentance.a`: 385,003,320 B
- `afterbirth.a`: 145,319,513 B
- `videos.a`: 93,004,538 B
- `music.a`: 182,744,758 B
- `sfx.a`: 25,333,050 B
- `graphics.a`: 17,554,022 B
- `afterbirth_kr.a`: 11,388,014 B
- `repentance_kr.a`: 6,845,176 B
- `repentance_fr.a`: 6,667,374 B
- `repentance_ru.a`: 5,831,401 B
- `repentance_es.a`: 4,488,031 B
- `repentance_zh.a`: 17,901,581 B
- `repentance_jp.a`: 4,197,023 B
- `fonts.a`: 15,061 B
- `animations.a`: 660,301 B
- `rooms.a`: 655,906 B
- `config.a`: 130,681 B

These are user-owned game data inputs, not files to embed in the public source repository. Android install design should let the user select/import their own data and keep it outside the APK.

## Resource manifest evidence

The supplied ResourceExtractor `filelist.txt` is readable text (1,032,552 B) and contains 18,926 non-empty path entries. Extension counts:

- PNG: 14,356
- ANM2: 2,417
- WAV: 1,690
- OGG: 185
- XML: 95
- FS shader files: 20
- OGV: 23
- FNT: 23
- TTF: 1
- STB: 61

This is a useful completeness manifest for verifying extracted/copied resources later. It is not itself proof that each listed resource exists in a given archive or that the resource extractor can be run on Android.

## Lua/modding evidence

The folder includes `resources/scripts/main.lua`, `enums.lua`, `json.lua`, `mobdebug.lua`, and LuaSocket scripts. Text inspection of `main.lua` confirms the game's script bootstrap exposes `RegisterMod`, callback registration/removal, mod save/load data methods, callback dispatch, and compatibility helpers. It explicitly sets:

```lua
REPENTANCE = true
REPENTANCE_PLUS = true
```

The supplied `enums.lua` defines a broad `ModCallbacks` table, including gameplay, input, entity, room, and mod-unload callbacks. This confirms that the game folder contains the Lua-side mod API bootstrap and enums; it does **not** prove full mod support on Android by itself. The Android port must preserve the actual Lua VM, filesystem layout, callback execution, save-data paths, and any native extension expectations. The Linux socket native module and Windows DLL variants also show that platform-specific Lua modules need deliberate treatment.

The `mods/` and `data/` directories were empty in the Dropbox listing at inspection time. The mod API scripts are under `resources/scripts/`.

## Engineering implications for J511 Android work

1. **J511 remains the target.** Do not feed this EXE into the J460-only pipeline or rename it to pass J460 validation.
2. **The asset side looks substantially present.** The large packed archives and a 18,926-entry resource manifest are available for later import/validation.
3. **The engine side is still the blocker.** J511 needs a fresh Ghidra export, P-code lift, measured import/ABI shims, J511-specific host patches, and a successful link/boot. Existing PR tooling is scaffolding and intentionally leaves unknown imports as traps.
4. **Lua compatibility is promising but not proven.** The real Lua bootstrap and callback definitions are present; native Lua modules, filesystem paths, and REPENTOGON-specific native hooks remain compatibility risks.
5. **The Android WebView host remains a separate integration task.** Upstream documents JSPI, WebGL 2, and WebAudio as runtime requirements. The APK's WebView must be probed for those capabilities before treating it as a viable host.
6. **Do not ask the user to upload the EXE again.** The current limitation is connector binary-transfer access, not missing user cooperation. A fresh raw binary copy is required only when the user can provide it through an available file-transfer route or when Dropbox binary download becomes available.

## Current status

- Dropbox metadata and text inspection: completed for root, resources, data, mods, and a partial recursive tools scan.
- Fresh J511 executable disassembly: blocked because raw EXE bytes were not delivered by the Dropbox connector.
- J511 export/lift pipeline CI: latest recorded run for commit `8f708ecab763683b2f5119192422d7933e187618` completed successfully. This validates the runner/tests, not a real J511 export or playable game.
- Playable Android build: not yet produced.
