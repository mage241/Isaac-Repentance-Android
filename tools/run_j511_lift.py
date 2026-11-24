#!/usr/bin/env python3
"""Run the upstream x86-32 -> C lift on audited Repentance+ J511 inputs.

Requires a completed J511 Ghidra export and the output of
run_j511_static_analysis.py. It uses only J511-derived function inventory,
PE index, import metadata and executable bytes. The generated import layer is
trap-only/UNKNOWN-PURGE, so this stage is a code-generation milestone, not a
playable runtime.

This runner deliberately does NOT apply upstream lift_patches.py: those
replacements are J460-specific until individually re-derived for J511.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import shutil
import sqlite3
import subprocess
import sys
from pathlib import Path


KNOWN_J511 = {
    "A": ("d8014a5d998a02ce1da894e125caf61b233a871894a231b5597ec68c926785e", 9_347_072),
    "B": ("024ed7300fbed8b65afa1fdd1e36f20b446ede65dcdda0c8375d0423aa9f078d", 9_537_032),
}


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def identify_j511(path: Path) -> str:
    digest = sha256(path)
    size = path.stat().st_size
    if not any(digest == expected and size == expected_size
               for expected, expected_size in KNOWN_J511.values()):
        raise ValueError(
            "Input does not match either audited J511 executable: "
            f"size={size}, sha256={digest}."
        )
    return digest


def load_export(export_dir: Path, expected_hash: str) -> tuple[Path, Path, int]:
    summary_path = export_dir / "summary.json"
    functions_path = export_dir / "functions.jsonl"
    fragments_path = export_dir / "recovered-functions.tsv"
    if not summary_path.is_file() or not functions_path.is_file():
        raise ValueError("Ghidra export needs summary.json and functions.jsonl.")
    summary = json.loads(summary_path.read_text(encoding="utf-8"))
    actual = str(summary.get("input", {}).get("sha256", "")).lower()
    if actual != expected_hash:
        raise ValueError(
            "Ghidra export executable hash does not match the selected J511 EXE: "
            f"export={actual or 'missing'}, exe={expected_hash}."
        )
    starts = []
    with functions_path.open(encoding="utf-8") as handle:
        for line in handle:
            if not line.strip():
                continue
            row = json.loads(line)
            if row.get("inText"):
                starts.append(int(str(row["va"]), 16))
    starts = sorted(set(starts))
    if not starts:
        raise ValueError("Ghidra inventory contains no in-text function starts.")
    return functions_path, fragments_path, len(starts)


def _c_ident(dll: str, symbol: str) -> str:
    stem = dll.lower()
    for suffix in (".dll", "-l1-1-0", ".drv"):
        stem = stem.replace(suffix, "")
    stem = "".join(char if char.isalnum() else "_" for char in stem)
    name = "".join(char if char.isalnum() or char == "_" else "_" for char in symbol)
    return f"imp_{stem}__{name}"


def validate_import_metadata(imports_path: Path, shims_path: Path) -> int:
    """Reject stale or mismatched IAT/shim sidecars before generating lifted C."""
    imports_data = json.loads(imports_path.read_text(encoding="utf-8"))
    shims_data = json.loads(shims_path.read_text(encoding="utf-8"))
    symbols = imports_data.get("symbols")
    rows = shims_data.get("imports")
    if not isinstance(symbols, list) or not isinstance(rows, list):
        raise ValueError("J511 imports.json or shim-table.json has an invalid schema.")
    if len(symbols) != len(rows):
        raise ValueError(
            f"J511 import/shim count mismatch: {len(symbols)} imports, {len(rows)} shims."
        )
    try:
        shim_base = int(str(shims_data["shimBase"]), 0)
    except (KeyError, TypeError, ValueError) as error:
        raise ValueError("J511 shim table is missing a valid shimBase.") from error

    by_slot = {}
    for row in rows:
        try:
            slot = int(str(row["iatSlotVa"]), 0)
        except (KeyError, TypeError, ValueError) as error:
            raise ValueError("J511 shim row has an invalid IAT slot.") from error
        if slot in by_slot:
            raise ValueError(f"Duplicate J511 shim IAT slot: 0x{slot:08x}.")
        by_slot[slot] = row

    seen_slots = set()
    for symbol in symbols:
        try:
            slot = int(str(symbol["iatVa"]), 0)
            dll, name = str(symbol["dll"]), str(symbol["symbol"])
        except (KeyError, TypeError, ValueError) as error:
            raise ValueError("J511 import symbol is missing its DLL, name, or IAT VA.") from error
        if slot in seen_slots:
            raise ValueError(f"Duplicate J511 import IAT slot: 0x{slot:08x}.")
        seen_slots.add(slot)
        row = by_slot.get(slot)
        if row is None:
            raise ValueError(f"No J511 shim exists for IAT slot 0x{slot:08x}.")
        expected_name = _c_ident(dll, name)
        if row.get("cident") != expected_name or row.get("dll") != dll or row.get("symbol") != name:
            raise ValueError(f"J511 import/shim identity mismatch at IAT slot 0x{slot:08x}.")
        index = row.get("index")
        if not isinstance(index, int) or index < 0 or row.get("shimVa") != shim_base + index * 16:
            raise ValueError(f"J511 shim address/index mismatch at IAT slot 0x{slot:08x}.")
        if row.get("argBytes") != 0xFFFF or row.get("verdict") != "UNIMPLEMENTED":
            raise ValueError(
                "This runner only accepts conservative UNKNOWN-PURGE/UNIMPLEMENTED "
                "J511 shim metadata; refusing guessed ABI values."
            )
    if seen_slots != set(by_slot):
        raise ValueError("J511 shim table contains entries absent from imports.json.")
    return len(symbols)


def validate_analysis(analysis_dir: Path, digest: str) -> tuple[Path, Path, Path]:
    index = analysis_dir / "decomp" / digest[:12] / "index" / "pe-index.sqlite"
    imports = analysis_dir / "lift-inputs" / "imports.json"
    shims = analysis_dir / "lift-inputs" / "shim-table.json"
    for path in (index, imports, shims):
        if not path.is_file():
            raise ValueError(f"Required J511 analysis artifact is missing: {path}")
    with sqlite3.connect(f"{index.as_uri()}?mode=ro", uri=True) as db:
        meta = dict(db.execute("SELECT key, value FROM meta"))
    if meta.get("sha256", "").lower() != digest:
        raise ValueError("PE index SHA-256 does not match the selected J511 executable.")
    import_count = validate_import_metadata(imports, shims)
    print(f"Validated {import_count} J511 IAT entries against their UNKNOWN-PURGE shim tokens.")
    return index, imports, shims


def make_start_file(functions_path: Path, destination: Path, upstream: Path, exe: Path) -> tuple[int, int]:
    """Union Ghidra function entries with absolute code pointers from PE relocations.

    The upstream start-list generator pins its input to J460. Reuse its
    read-only PE/code-pointer implementation directly for J511 instead.
    """
    ghidra_starts = set()
    with functions_path.open(encoding="utf-8") as handle:
        for line in handle:
            if not line.strip():
                continue
            row = json.loads(line)
            if row.get("inText") and not row.get("external"):
                ghidra_starts.add(int(str(row["va"]), 16))

    lift_tools = upstream / "scripts" / "recomp" / "lift"
    if not (lift_tools / "codeptrs.py").is_file() or not (lift_tools / "pe.py").is_file():
        raise ValueError("Upstream code-pointer scanner or PE32 reader is missing.")
    sys.path.insert(0, str(lift_tools))
    try:
        from pe import PE32  # type: ignore
        from codeptrs import code_pointers  # type: ignore
        pe = PE32(str(exe))
        pointers = code_pointers(pe)
    finally:
        sys.path.pop(0)

    pointer_targets = {
        int(target)
        for slots in pointers.values()
        for _slot, target in slots
    }
    starts = sorted(ghidra_starts | pointer_targets)
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text("".join(f"0x{va:08x}\n" for va in starts), encoding="utf-8")
    provenance = {
        "schemaVersion": 1,
        "executableSha256": sha256(exe),
        "ghidraUniqueStarts": len(ghidra_starts),
        "dataCodePointerTargets": len(pointer_targets),
        "overlap": len(ghidra_starts & pointer_targets),
        "unionStarts": len(starts),
        "warning": "Relocation-backed code pointers are useful lift targets, but are not proof every target is a function entry.",
    }
    destination.with_suffix(".json").write_text(json.dumps(provenance, indent=2) + "\n", encoding="utf-8")
    return len(starts), len(pointer_targets)

def make_continuations(index: Path, destination: Path) -> int:
    with sqlite3.connect(f"{index.as_uri()}?mode=ro", uri=True) as db:
        rows = db.execute(
            "SELECT DISTINCT va + size FROM insn WHERE mn='call' ORDER BY va + size"
        ).fetchall()
    values = sorted({int(row[0]) for row in rows})
    destination.write_text("".join(f"{va:08x}\n" for va in values), encoding="utf-8")
    return len(values)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True, type=Path,
                        help="local chiikabu/the-browsing-of-isaac checkout")
    parser.add_argument("--input", required=True, type=Path,
                        help="audited J511 executable A or B")
    parser.add_argument("--export-dir", required=True, type=Path,
                        help="J511 Ghidra export directory containing summary.json/functions.jsonl")
    parser.add_argument("--analysis-dir", required=True, type=Path,
                        help="output directory from run_j511_static_analysis.py")
    parser.add_argument("--out", required=True, type=Path,
                        help="dedicated output directory for lifted C files")
    parser.add_argument("--python", default=sys.executable)
    parser.add_argument("--jobs", type=int, default=8)
    parser.add_argument("--split-va", default="0x30000")
    parser.add_argument("--force", action="store_true",
                        help="delete and recreate the dedicated lift output directory")
    parser.add_argument("--dry-run", action="store_true")
    args = parser.parse_args()

    try:
        upstream = args.upstream.resolve(strict=True)
        exe = args.input.resolve(strict=True)
        export_dir = args.export_dir.resolve(strict=True)
        analysis_dir = args.analysis_dir.resolve(strict=True)
        out = args.out.resolve()
        if not 1 <= args.jobs <= 64:
            raise ValueError("--jobs must be between 1 and 64")
        split_va = int(args.split_va, 0)
        if split_va <= 0:
            raise ValueError("--split-va must be positive")
        digest = identify_j511(exe)
        functions, fragments, function_count = load_export(export_dir, digest)
        index, imports, shims = validate_analysis(analysis_dir, digest)

        lift_parallel = upstream / "scripts/recomp/lift/lift_parallel.py"
        patch_reentry = upstream / "scripts/recomp/lift/patch_reentry.py"
        for path in (lift_parallel, patch_reentry):
            if not path.is_file():
                raise ValueError(f"Required upstream lifter script is missing: {path}")

        if out.exists() and any(out.iterdir()):
            if not args.force:
                raise ValueError(f"Output directory is not empty; use --force to replace it: {out}")
            shutil.rmtree(out)
        out.mkdir(parents=True, exist_ok=True)
        starts_file = out / ".j511-function-starts.txt"
        start_count, pointer_count = make_start_file(functions, starts_file, upstream, exe)
        continuations = out / ".j511-call-continuations.txt"
        continuation_count = make_continuations(index, continuations)

        command = [
            args.python, str(lift_parallel),
            "--jobs", str(args.jobs),
            "--exe", str(exe),
            "--va-file", str(starts_file),
            "--split-va", hex(split_va),
            "--out", str(out),
            "--module", "lifted",
            "--ghidra-functions", str(functions),
            "--pe-index", str(index),
            "--imports", str(imports),
            "--shim-table", str(shims),
            "--dispatch", "auto",
        ]
        if fragments.is_file():
            command.extend(["--fragments-tsv", str(fragments)])

        print(f"J511 SHA-256: {digest}")
        print(f"Ghidra in-text functions: {function_count}")
        print(f"Functions queued (Ghidra + data code pointers): {start_count}")
        print(f"Data code-pointer targets included: {pointer_count}")
        print(f"J511 call continuations for re-entry: {continuation_count}")
        print("Every imported call is routed through UNKNOWN-PURGE trap metadata.")
        print("No J460 lift patches will be applied.")
        print("Lift command:")
        print(subprocess.list2cmdline(command))
        if args.dry_run:
            print("Dry run complete; no C lifting was started.")
            return 0

        result = subprocess.run(command, cwd=upstream, check=False)
        if result.returncode != 0:
            print(f"lift_parallel.py failed with exit code {result.returncode}", file=sys.stderr)
            return result.returncode or 1

        summary_path = out / "summary.json"
        if not summary_path.is_file():
            raise ValueError("Lifter exited successfully but summary.json was not produced.")

        reentry_command = [
            args.python, str(patch_reentry),
            "--dir", str(out),
            "--exe", str(exe),
            "--cont", str(continuations),
        ]
        reentry = subprocess.run(reentry_command, cwd=upstream, check=False)
        if reentry.returncode != 0:
            print(f"patch_reentry.py failed with exit code {reentry.returncode}", file=sys.stderr)
            return reentry.returncode or 1

        summary = json.loads(summary_path.read_text(encoding="utf-8"))
        print("J511 C lift summary:")
        print(json.dumps({
            key: summary.get(key) for key in (
                "lifted", "failed", "missing_callees", "text_coverage_pct",
                "callind_remaining", "callind_const_unresolved", "files",
            )
        }, indent=2))
        print("This is lifted C, not a linked WebAssembly module or playable runtime.")
        return 0 if summary.get("failed", 0) == 0 else 1

    except (OSError, ValueError, sqlite3.Error) as error:
        print(f"J511 lift runner: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
