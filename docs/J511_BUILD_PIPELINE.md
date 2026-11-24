# J511 build pipeline (analysis and C-lift stages)

This guide joins the three J511-specific tools into one reproducible sequence. It uses the user's own J511 executable as input and keeps generated files outside the source tree. It does **not** create a playable runtime: import shims are still trap-only, and the lifted C has not yet been integrated with a J511-specific host build.

## Prerequisites

- A local checkout of this repository.
- A local checkout of `chiikabu/the-browsing-of-isaac` (the upstream recompiler).
- Python 3.11+ with the upstream analysis dependencies, including Capstone.
- Node.js 20+.
- Ghidra installed and available through `GHIDRA_HOME` (or pass `--ghidra-home`).
- The J511 `isaac-ng.exe` that matches one of the two audited fingerprints accepted by the tools.

Do not use the upstream J460 `prepare-input.py` on J511. Do not run the stock J460 boot build against J511 output: its lift patches and host address assumptions have not been re-derived.

## 1. Export J511 functions and P-code with Ghidra

From the Android repository root:

```bash
python tools/run_j511_ghidra_export.py \
  --upstream ../the-browsing-of-isaac \
  --input /path/to/isaac-ng.exe \
  --ghidra-home /path/to/ghidra
```

The output is isolated under the upstream checkout:

```
../the-browsing-of-isaac/output/j511/variant-a/export/
```

The variant directory is `variant-a` or `variant-b`, depending on the executable fingerprint. Confirm that the export contains non-empty `summary.json` and `functions.jsonl`, as well as the analyze/recover completion receipts. The export runner validates the executable hash before accepting the output.

## 2. Generate the J511 PE index, boot inventory, and conservative import metadata

Use the matching export's `functions.jsonl` so the address-specific J460 assumptions are audited against J511:

```bash
python tools/run_j511_static_analysis.py \
  --upstream ../the-browsing-of-isaac \
  --input /path/to/isaac-ng.exe \
  --out build/j511-analysis \
  --functions ../the-browsing-of-isaac/output/j511/variant-a/export/functions.jsonl
```

The tool writes a hash-keyed PE index, import reachability report, trap-only import/shim metadata, boot-table and memory-image reports, a derived J511 boot-layout header/JSON, and J460 patch/host-address audit reports. The host-address audit is fingerprinted with both the exact J511 executable SHA-256 and the upstream host C/header source tree, so stale reports are rejected after either side changes. Review `build/j511-analysis/j511-static-analysis-summary.json` and every audit report; a zero exit code means the analysis stages completed, not that the boot layout or host implementation is proven correct.

## 3. Lift J511 code to C

Only after both previous stages succeed:

```bash
python tools/run_j511_lift.py \
  --upstream ../the-browsing-of-isaac \
  --input /path/to/isaac-ng.exe \
  --export-dir ../the-browsing-of-isaac/output/j511/variant-a/export \
  --analysis-dir build/j511-analysis \
  --out build/j511-lift \
  --jobs 8
```

Use the same variant path selected in step 1. The runner checks the executable/export hash, PE-index hash, and IAT/shim identity before starting. It unions Ghidra function starts with relocation-backed code-pointer targets, invokes the upstream P-code lifter, and runs the re-entry patcher. It intentionally does not apply the upstream J460 semantic lift patches.

Expected output includes `build/j511-lift/summary.json` and `lifted_*.c` files. Inspect `failed`, `missing_callees`, `text_coverage_pct`, `callind_remaining`, and `callind_const_unresolved`; nonzero failures or unresolved indirect calls need investigation before linking.

## 4. Prepare and link an isolated J511 WebAssembly diagnostic build

After steps 1–3 succeed and the upstream checkout has its Emscripten/Lua prerequisites:

```bash
python tools/prepare_j511_build.py \
  --upstream ../the-browsing-of-isaac \
  --input /path/to/isaac-ng.exe \
  --analysis-dir build/j511-analysis \
  --lift-dir build/j511-lift \
  --out build/j511-link
```

The script stages a private copy of the upstream host tree, substitutes the generated J511 boot constants and trap-only import table, removes the hard-coded J460 TLS addresses, and invokes the upstream linker with J460 semantic lift patches disabled. It writes build outputs under the upstream checkout's `output/j511/` tree and does not edit the upstream tracked source. Use `--dry-run` to prepare and inspect the overlay without invoking Emscripten.

It also requires the J511 host-address audit. If inherited J460 guest-address literals remain unreviewed, linking is blocked by default. `--allow-unreviewed-host-addresses` exists only for a non-playable diagnostic link; it does not make those host hooks safe or J511-compatible.

**Important:** this is a diagnostic link only. The generated IAT entries remain `UNKNOWN-PURGE` / `UNIMPLEMENTED`; the game will trap when an unimplemented import is reached. A successful WASM link is not a successful game boot.

## Current hard blockers after the C lift

1. **Import/ABI layer:** every J511 import is deliberately marked `UNKNOWN-PURGE` / `UNIMPLEMENTED`. The generated shims trap. They are scaffolding, not implementations.
2. **Host/boot integration:** a private overlay now wires the generated `j511_boot_config.h` into the host header, removes the J460 TLS template constants, and isolates J511 build outputs. This is only initial plumbing; CRT startup, TLS semantics, Win32 behavior, graphics/audio, and dynamic imports still need J511-specific implementation and tests.
3. **Semantic lift patches:** J460 patches are audited as evidence only. Matching addresses or function shapes are not proof that a patch is safe to reuse.
4. **WebAssembly link:** a J511 wrapper now invokes the upstream linker with J460 semantic lift patches disabled and blocks on unreviewed inherited host-address literals. The wrapper has not yet been run against a completed J511 Ghidra export/lift, so a successful link remains unproven.
5. **Android validation:** no J511 WASM boot, title screen, gameplay, saves, audio, touch input, or mod compatibility has been demonstrated yet.

The Android APK workflow only verifies the Android host project. A successful APK build is not evidence that the game runtime is playable.
