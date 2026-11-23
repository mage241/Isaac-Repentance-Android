#!/usr/bin/env python3
"""Run a fresh Ghidra/P-code export for one of the audited Repentance+ J511 EXEs.

This deliberately bypasses the upstream J460-only prepare-input.py gate. It does
NOT patch or unpack the executable. It only runs export-all.mjs against the
user-supplied J511 input, with isolated project/output directories.

A successful export is an analysis milestone, not a playable runtime.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import struct
import subprocess
import sys
from pathlib import Path

KNOWN_J511 = {
    "A": {
        "sha256": "d8014a5d998a02ce1da894e125caf61b233a871894a231b5597ec68c926785e1",
        "size": 9_347_072,
        "sections": 5,
        "entry_rva": 0x00710457,
        "image_size": 0x00924000,
    },
    "B": {
        "sha256": "024ed7300fbed8b65afa1fdd1e36f20b446ede65dcdda0c8375d0423aa9f078d",
        "size": 9_537_032,
        "sections": 6,
        "entry_rva": 0x00924310,
        "image_size": 0x00953000,
    },
}
J511_TIMESTAMP = 0x6B01D5E1
VERSION_MARKER = b"1.9.7.19.J511"


def inspect_input(path: Path) -> tuple[str, dict]:
    data = path.read_bytes()
    digest = hashlib.sha256(data).hexdigest()
    variant = next(
        (name for name, expected in KNOWN_J511.items()
         if digest == expected["sha256"] and len(data) == expected["size"]),
        None,
    )
    if variant is None:
        raise ValueError(
            "Unsupported executable fingerprint. This runner accepts only the "
            "two previously audited J511 files (A or B); it will not guess a version. "
            f"Got {len(data)} bytes, SHA-256 {digest}."
        )
    if VERSION_MARKER not in data:
        raise ValueError("The expected J511 version marker is missing.")

    if len(data) < 0x40 or data[:2] != b"MZ":
        raise ValueError("Input is not a valid MZ executable.")
    pe_offset = struct.unpack_from("<I", data, 0x3C)[0]
    if pe_offset + 24 > len(data) or data[pe_offset:pe_offset + 4] != b"PE\0\0":
        raise ValueError("Missing or invalid PE header.")
    coff = pe_offset + 4
    machine, section_count, timestamp, _, _, optional_size, _ = struct.unpack_from(
        "<HHIIIHH", data, coff
    )
    optional = coff + 20
    if optional + optional_size > len(data) or optional_size < 60:
        raise ValueError("Invalid PE optional-header bounds.")
    magic = struct.unpack_from("<H", data, optional)[0]
    entry_rva = struct.unpack_from("<I", data, optional + 16)[0]
    image_size = struct.unpack_from("<I", data, optional + 56)[0]

    expected = KNOWN_J511[variant]
    observed = {
        "machine": machine,
        "section_count": section_count,
        "timestamp": timestamp,
        "optional_header_magic": magic,
        "entry_rva": entry_rva,
        "image_size": image_size,
    }
    if (
        machine != 0x014C
        or timestamp != J511_TIMESTAMP
        or magic != 0x010B
        or section_count != expected["sections"]
        or entry_rva != expected["entry_rva"]
        or image_size != expected["image_size"]
    ):
        raise ValueError(
            f"PE geometry does not match audited J511 variant {variant}: "
            + json.dumps(observed, sort_keys=True)
        )
    return variant, {
        "file": path.name,
        "variant": variant,
        "size": len(data),
        "sha256": digest,
        **{key: (hex(value) if key in {"timestamp", "entry_rva", "image_size"}
                 else value) for key, value in observed.items()},
    }


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True, type=Path,
                        help="path to a local chiikabu/the-browsing-of-isaac checkout")
    parser.add_argument("--input", required=True, type=Path,
                        help="one of the two audited J511 executables")
    parser.add_argument("--ghidra-home", type=Path,
                        help="Ghidra installation (or set GHIDRA_HOME)")
    parser.add_argument("--threads", type=int, default=8)
    parser.add_argument("--timeout", type=int, default=240)
    parser.add_argument("--heap", default="6G")
    parser.add_argument("--analyze-heap", default="10G")
    parser.add_argument("--recover-heap", default="6G")
    parser.add_argument("--force", action="store_true")
    parser.add_argument("--dry-run", action="store_true",
                        help="validate inputs and print the command without running it")
    args = parser.parse_args()
    if not 1 <= args.threads <= 64:
        parser.error("--threads must be between 1 and 64")
    if args.timeout < 5:
        parser.error("--timeout must be at least 5 seconds")
    return args


def main() -> int:
    args = parse_args()
    try:
        upstream = args.upstream.resolve(strict=True)
        input_path = args.input.resolve(strict=True)
        export_driver = upstream / "scripts" / "recomp" / "export-all.mjs"
        if not export_driver.is_file():
            raise ValueError(f"Upstream export driver not found: {export_driver}")
        if not (upstream / "scripts" / "recomp" / "README-export.md").is_file():
            raise ValueError("The upstream checkout is missing scripts/recomp/README-export.md")

        variant, fingerprint = inspect_input(input_path)
        node = shutil.which("node")
        if not node:
            raise ValueError("Node.js was not found on PATH. Install Node.js 20 or newer.")
        node_version = subprocess.run(
            [node, "--version"], capture_output=True, text=True, check=False
        )
        version_text = node_version.stdout.strip().lstrip("v").split(".")[0]
        if node_version.returncode != 0 or not version_text.isdigit() or int(version_text) < 20:
            raise ValueError("Node.js 20 or newer is required by the upstream recompiler.")
        ghidra = args.ghidra_home or (
            Path(os.environ["GHIDRA_HOME"]) if os.environ.get("GHIDRA_HOME") else None
        )
        if ghidra is not None:
            ghidra = ghidra.resolve(strict=True)
            if not (ghidra / "support" / (
                "analyzeHeadless.bat" if os.name == "nt" else "analyzeHeadless"
            )).is_file():
                raise ValueError(f"Ghidra headless launcher not found under {ghidra}")

        isolated = upstream / "output" / "j511" / f"variant-{variant.lower()}"
        project_dir = isolated / "ghidra_project"
        export_dir = isolated / "export"
        project_name = f"IsaacJ511{variant}"
        command = [
            node, str(export_driver),
            "--input", str(input_path),
            "--stage", "all",
            "--project-dir", str(project_dir),
            "--project-name", project_name,
            "--out", str(export_dir),
            "--threads", str(args.threads),
            "--timeout", str(args.timeout),
            "--heap", args.heap,
            "--analyze-heap", args.analyze_heap,
            "--recover-heap", args.recover_heap,
        ]
        if ghidra is not None:
            command.extend(["--ghidra-home", str(ghidra)])
        if args.force:
            command.append("--force")

        print("J511 executable fingerprint:")
        print(json.dumps(fingerprint, indent=2))
        print("\nImportant: this starts fresh Ghidra analysis and P-code export only.")
        print("It does not produce boot tables, a memory image, a linked WASM module,")
        print("or a playable runtime. Do not run the J460 prepare-input.py on this file.")
        print("\nCommand:")
        print(subprocess.list2cmdline(command))
        if args.dry_run:
            return 0

        completed = subprocess.run(command, cwd=upstream, check=False)
        if completed.returncode != 0:
            print(f"J511 export failed with exit code {completed.returncode}.", file=sys.stderr)
            return completed.returncode or 1

        required = [
            export_dir / "analyze-done.json",
            export_dir / "recover-done.json",
            export_dir / "functions.jsonl",
            export_dir / "summary.json",
        ]
        missing = [str(path) for path in required if not path.is_file() or path.stat().st_size == 0]
        if missing:
            raise ValueError(
                "The exporter returned success but expected artifacts are missing: "
                + ", ".join(missing)
            )
        print("\nJ511 Ghidra export completed. Artifacts:")
        for path in required:
            print(f"  {path}")
        print("\nNext required work: regenerate the PE index, import/host census,")
        print("memory image, boot tables and host shims from this J511 export;")
        print("then lift/link and test the J511 boot. This export alone is not playable.")
        return 0
    except (OSError, ValueError, struct.error) as error:
        print(f"J511 export runner: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
