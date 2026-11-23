# Executable compatibility status

## What the current Android launcher checks

When a game folder is selected, the launcher reads the top-level `isaac-ng.exe` locally and calculates its SHA-256 and byte length. The file is not uploaded. A match is reported only for the exact input fingerprint accepted by the current upstream recompiler. A mismatch is reported as **unrecognised**, not as a guessed game version.

## Current upstream recompiler target

The current `chiikabu/the-browsing-of-isaac` build pipeline is version-bound. Its `scripts/recomp/prepare-input.py` requires:

- Size: `9,176,064` bytes
- SHA-256: `b4743967f3d31050f7b4222e42ac6beae6a0b7850b1f1adaac07ef7b94d01ec8`
- A pristine Steamless-unpacked PE32 input with matching PE headers and section geometry.

It then validates 21 measured patch spans and requires the prepared output to match a second canonical SHA-256. The upstream development notes identify the resulting game target as Repentance+ `1.9.7.17.J460`.

This is not a generic EXE importer. A file with a different size or hash cannot safely be made compatible by changing the expected size/hash constants. The addresses, PE layout, lifted functions, import tables, host shims, and version-specific patches all depend on the exact executable.

## The user's currently recorded EXE

The Dropbox inventory previously recorded `isaac-ng.exe` at `9,347,072` bytes. That is 171,008 bytes larger than the current upstream input size. The size alone does **not** prove which game version it is, whether it is packed, or whether it is otherwise compatible. The Android fingerprint screen can inspect the actual file when the user selects the folder.

As of 2026-11-23, the public version history lists Repentance+ `1.9.7.19.J511` as the latest patch, released on 2026-11-21. This does not establish that the user's EXE is that version.

## What supporting a newer executable really requires

A separate target must be researched and validated. At minimum:

1. Identify the exact executable build and its unpacked-file fingerprint.
2. Measure and validate its PE headers, section geometry, imports, and changed code/data regions.
3. Re-run the Ghidra export and rebuild the executable-specific function/import indexes.
4. Reconcile changed functions, calling conventions, host shims, data layouts, and game asset expectations.
5. Rebuild the WebAssembly module and run the upstream boot, gameplay, save, audio, and mod test suites.
6. Add the target as an explicit supported profile. Never silently apply the 1.9.7.17 patch table to a different executable.

The launcher fingerprint is diagnostic only. It does not unpack an executable, remove DRM, or convert an unsupported game version.

## References

- [Upstream executable preparation script](https://github.com/chiikabu/the-browsing-of-isaac/blob/main/scripts/recomp/prepare-input.py)
- [Upstream development/build instructions](https://github.com/chiikabu/the-browsing-of-isaac/blob/main/docs/DEVELOPING.md)
- [Repentance+ version history](https://bindingofisaacrebirth.wiki.gg/wiki/Version_History)
