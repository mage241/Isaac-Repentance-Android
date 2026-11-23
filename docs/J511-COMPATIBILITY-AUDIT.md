# Repentance+ J511 executable compatibility audit

**Target observed:** Repentance+ `1.9.7.19.J511`
**Audit date:** 2026-11-23
**Purpose:** record the two user-supplied executable fingerprints and explain why the existing browser recompiler cannot yet consume them.

## Results from the supplied files

| Property | `isaac-ng(1).exe` | `isaac-ng.exe.bak` |
|---|---:|---:|
| File size | 9,347,072 bytes | 9,537,032 bytes |
| SHA-256 | `d8014a5d998a02ce1da894e125caf61b233a871894a231b5597ec68c926785e1` | `024ed7300fbed8b65afa1fdd1e36f20b446ede65dcdda0c8375d0423aa9f078d` |
| Embedded build string | `1.9.7.19.J511` | `1.9.7.19.J511` |
| PE machine | i386 / `0x014c` | i386 / `0x014c` |
| PE timestamp | `0x6b01d5e1` | `0x6b01d5e1` |
| Sections | 5 | 6 (includes `.bind`) |
| Entry RVA | `0x00710457` | `0x00924310` |
| Image size | `0x924000` | `0x953000` |

Both files also contain older `1.9.7.16` and generic `1.9.7.19` strings. The explicit `1.9.7.19.J511` string is the useful embedded build label. A version string is not cryptographic proof of provenance.

The two files are not interchangeable: their hashes, section counts, entry points, and image sizes differ. The `.bak` file has an additional `.bind` section. This audit does not infer what created that section or attempt to unpack or modify either file.

## Why the current recompiler rejects both

The upstream `scripts/recomp/prepare-input.py` is not a general executable importer. It accepts one exact pristine input:

- Size: `9,176,064` bytes
- SHA-256: `b4743967f3d31050f7b4222e42ac6beae6a0b7850b1f1adaac07ef7b94d01ec8`
- Fixed PE32 header, entry point, section table, and 21 historical patch spans

It validates the exact hash and PE geometry before applying any patch. Neither J511 file matches that input. The existing upstream documentation identifies its compiled browser port as Repentance+ 1.9.7.17 (J460), not J511.

**Changing the expected hash or file size would be unsafe and would not port J511.** The executable's code layout and entry point changed. A genuine J511 build needs a fresh export/lift and validation of the host boundary, generated memory image, imports, call targets, and runtime behavior against J511. The existing J460 generated output must not be presented as J511-compatible.

## Android-side status

The Android app already hosts an imported browser distribution at the secure local origin `https://isaac.local`. Its runtime file server supports local JavaScript/Wasm assets, streaming base64 reads, and byte-window reads. The user's device previously passed the important WebView probes for WebAssembly, JSPI, WebGL2, and WebAudio.

That means Android WebView is a promising target; it does **not** mean the J511 WebAssembly module has been generated or tested. The current app still expects a completed upstream-style distribution ZIP (`play.html`, `boot.wasm`, `isaac.segs.bin`, `instance/`, `dist.json`, etc.).

## Next engineering gates

1. Establish a reproducible J511 input and PE inventory without changing either supplied file.
2. Re-run Ghidra analysis/export for the J511 executable and compare recovered functions, imports, code/data references, and section layout against the J460 baseline.
3. Rebuild the PE index, host tables, memory image, import census, lifted functions, and boot module from J511.
4. Resolve new or changed imports and validate every host shim; do not reuse J460 addresses merely because a function name looks familiar.
5. Run native self-tests and browser boot tests, then test the resulting distribution in Android WebView.
6. Only after a title-screen boot succeeds should gameplay, saves, audio, touch controls, and mods be treated as test targets.

The Ghidra export is a large desktop build (the upstream documentation reports roughly 50 minutes for its bulk export on a 16-core/32-GB machine, excluding the rest of the pipeline). It is not something Android CI can generate from the launcher project.

## Read-only audit utility

Run:

```sh
python tools/audit_isaac_exe.py path/to/isaac-ng.exe path/to/isaac-ng.exe.bak
```

The script prints SHA-256, embedded version labels, PE header details, and section geometry as JSON. It never executes, unpacks, patches, or uploads the input. It deliberately does not claim that a file is compatible merely because its version string matches.

## Data and licensing boundary

Keep proprietary game executables, archives, generated game-derived code, and runtime distributions out of this repository. The audit tool and project documentation are tooling only. Build and test only with a game copy the user is authorized to use; do not publish game-derived output.
