#!/usr/bin/env python3
"""Find inherited J460 guest-VA literals in upstream host C and compare with J511.

This is a triage report, not a compatibility verdict. A J460 address landing
inside a J511 section or function does not prove it still names the same object
or instruction. No source files are modified.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import sqlite3
from collections import Counter, defaultdict
from pathlib import Path


VA_LITERAL = re.compile(r"(?<![A-Za-z0-9_])0x00[0-9a-fA-F]{6}(?![A-Za-z0-9_])")


def load_functions(path: Path) -> list[dict]:
    rows = []
    with path.open(encoding="utf-8") as handle:
        for line in handle:
            if not line.strip():
                continue
            item = json.loads(line)
            if not item.get("inText") or not item.get("endVa"):
                continue
            rows.append({
                "start": int(str(item["va"]), 16),
                "end": int(str(item["endVa"]), 16),
                "name": item.get("zhlName") or item.get("name") or "",
            })
    return sorted(rows, key=lambda row: row["start"])


def hash_host_sources(root: Path) -> str:
    digest = hashlib.sha256()
    files = sorted(
        path for path in root.rglob("*")
        if path.is_file() and path.suffix.lower() in {".c", ".h"}
    )
    for path in files:
        digest.update(path.relative_to(root).as_posix().encode("utf-8"))
        digest.update(b"\\0")
        digest.update(path.read_bytes())
    return digest.hexdigest()


def scan(upstream: Path, functions: list[dict], index: sqlite3.Connection,
         memimage: dict) -> dict:
    image_base = int(memimage["imageBase"])
    image_end = image_base + int(memimage["sizeOfImage"])
    instruction_vas = {int(row[0]) for row in index.execute("SELECT va FROM insn")}

    sections = []
    for section in memimage.get("placement", []):
        if section.get("name") == "(headers)":
            start = image_base
            span = int(section.get("bytes", 0))
        else:
            start = image_base + int(section.get("rva", 0))
            span = int(section.get("bytes", 0)) + int(section.get("zeroTail", 0))
        if span:
            sections.append((start, start + span, section.get("name", "?")))

    root = upstream / "scripts/recomp/host/src"
    if not root.is_dir():
        raise ValueError(f"Upstream host source directory not found: {root}")

    occurrences = []
    by_file = defaultdict(Counter)
    for path in sorted(root.rglob("*")):
        if path.suffix.lower() not in {".c", ".h"} or not path.is_file():
            continue
        relative = str(path.relative_to(upstream))
        for line_number, line in enumerate(path.read_text(encoding="utf-8", errors="replace").splitlines(), 1):
            for match in VA_LITERAL.finditer(line):
                address = int(match.group(0), 16)
                containing = next(
                    (fn for fn in functions if fn["start"] <= address < fn["end"]),
                    None,
                )
                section = next(
                    (name for start, end, name in sections if start <= address < end),
                    None,
                )
                exact = address in instruction_vas
                if exact:
                    classification = "exact-j511-instruction-start"
                elif containing:
                    classification = "inside-j511-function"
                elif section:
                    classification = "inside-j511-section"
                else:
                    classification = "outside-j511-image-or-unmapped"

                row = {
                    "file": relative,
                    "line": line_number,
                    "literal": match.group(0),
                    "address": address,
                    "classification": classification,
                    "exactJ511InstructionStart": exact,
                    "containingJ511Function": (
                        f"0x{containing['start']:08x}" if containing else None
                    ),
                    "containingJ511FunctionName": containing["name"] if containing else None,
                    "j511Section": section,
                    "manualReviewRequired": True,
                }
                occurrences.append(row)
                by_file[relative][classification] += 1

    occurrences.sort(key=lambda row: (row["file"], row["line"], row["address"]))
    return {
        "schemaVersion": 1,
        "purpose": "Triage inherited guest virtual-address literals in upstream host C against J511 analysis.",
        "imageBase": f"0x{image_base:08x}",
        "imageEnd": f"0x{image_end:08x}",
        "hostSourceSha256": hash_host_sources(root),
        "totalAddressOccurrences": len(occurrences),
        "uniqueAddressLiterals": len({row["address"] for row in occurrences}),
        "filesWithAddressLiterals": len(by_file),
        "warning": (
            "Address overlap is not semantic equivalence. A literal inside a J511 section or function "
            "may refer to a different object. Every host fastpath/hook needs manual J511 validation."
        ),
        "byFile": {
            filename: dict(counts)
            for filename, counts in sorted(by_file.items())
        },
        "occurrences": occurrences,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True, type=Path)
    parser.add_argument("--functions", required=True, type=Path,
                        help="J511 functions.jsonl")
    parser.add_argument("--index", required=True, type=Path,
                        help="J511 pe-index.sqlite")
    parser.add_argument("--memimage", required=True, type=Path,
                        help="J511 host/memimage.json")
    parser.add_argument("--out", required=True, type=Path)
    args = parser.parse_args()

    for path in (args.functions, args.index, args.memimage):
        if not path.is_file():
            parser.error(f"required J511 analysis artifact missing: {path}")

    functions = load_functions(args.functions)
    memimage = json.loads(args.memimage.read_text(encoding="utf-8"))
    with sqlite3.connect(f"{args.index.resolve().as_uri()}?mode=ro", uri=True) as db:
        report = scan(args.upstream.resolve(strict=True), functions, db, memimage)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"J460-style host address occurrences: {report['totalAddressOccurrences']}")
    print(f"unique literals: {report['uniqueAddressLiterals']}")
    print(f"files with address literals: {report['filesWithAddressLiterals']}")
    print(f"wrote {args.out}")
    print("No host code was changed; every occurrence requires semantic review.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
