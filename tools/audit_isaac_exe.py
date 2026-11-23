#!/usr/bin/env python3
"""Read-only audit of a user-supplied Isaac Windows executable.

Reports PE metadata and embedded game-version strings. It does not unpack,
patch, modify, or execute the input.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import struct
from pathlib import Path

UPSTREAM_J460_INPUT = {
    "size": 9_176_064,
    "sha256": "b4743967f3d31050f7b4222e42ac6beae6a0b7850b1f1adaac07ef7b94d01ec8",
}
VERSION_RE = re.compile(rb"(?<![0-9])1\\.9\\.7\\.\\d+(?:\\.J\\d+)?")


def audit(path: Path) -> dict:
    data = path.read_bytes()
    report = {
        "file": path.name,
        "size": len(data),
        "sha256": hashlib.sha256(data).hexdigest(),
        "version_strings": sorted({
            match.group().decode("ascii") for match in VERSION_RE.finditer(data)
        }),
        "pe": None,
        "matches_upstream_j460_input": False,
        "warning": (
            "Embedded version strings are labels, not proof of provenance, "
            "unpacked state, or compatibility with a particular recompiler."
        ),
    }
    report["matches_upstream_j460_input"] = (
        report["size"] == UPSTREAM_J460_INPUT["size"]
        and report["sha256"] == UPSTREAM_J460_INPUT["sha256"]
    )

    if len(data) < 0x40 or data[:2] != b"MZ":
        report["error"] = "Not a valid MZ executable."
        return report

    pe_offset = struct.unpack_from("<I", data, 0x3C)[0]
    if pe_offset + 24 > len(data) or data[pe_offset:pe_offset + 4] != b"PE\\0\\0":
        report["error"] = "Missing or invalid PE header."
        return report

    coff = pe_offset + 4
    machine, count, timestamp, _, _, optional_size, characteristics = (
        struct.unpack_from("<HHIIIHH", data, coff)
    )
    optional = coff + 20
    if optional + optional_size > len(data) or optional_size < 60:
        report["error"] = "Invalid optional-header bounds."
        return report

    magic = struct.unpack_from("<H", data, optional)[0]
    entry = struct.unpack_from("<I", data, optional + 16)[0]
    image_base = (
        struct.unpack_from("<I", data, optional + 28)[0]
        if magic == 0x10B else None
    )
    section_align, file_align = struct.unpack_from("<II", data, optional + 32)
    image_size, header_size = struct.unpack_from("<II", data, optional + 56)

    sections = []
    section_table = optional + optional_size
    for index in range(count):
        offset = section_table + index * 40
        if offset + 40 > len(data):
            report["error"] = "Section table exceeds file bounds."
            return report
        name = data[offset:offset + 8].split(b"\\0", 1)[0].decode("ascii", "replace")
        virtual_size, rva, raw_size, raw_offset = struct.unpack_from(
            "<IIII", data, offset + 8
        )
        flags = struct.unpack_from("<I", data, offset + 36)[0]
        sections.append({
            "name": name,
            "virtual_size": virtual_size,
            "rva": rva,
            "raw_size": raw_size,
            "raw_offset": raw_offset,
            "characteristics": f"0x{flags:08x}",
        })

    report["pe"] = {
        "header_offset": pe_offset,
        "machine": f"0x{machine:04x}",
        "section_count": count,
        "timestamp": f"0x{timestamp:08x}",
        "optional_header_magic": f"0x{magic:04x}",
        "entry_rva": f"0x{entry:08x}",
        "image_base": f"0x{image_base:08x}" if image_base is not None else None,
        "section_alignment": section_align,
        "file_alignment": file_align,
        "image_size": image_size,
        "header_size": header_size,
        "characteristics": f"0x{characteristics:04x}",
        "sections": sections,
    }
    return report


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("executables", nargs="+", type=Path)
    args = parser.parse_args()
    reports = []
    for path in args.executables:
        reports.append(audit(path))
    print(json.dumps(reports, indent=2))
    return 0 if all("error" not in report for report in reports) else 1


if __name__ == "__main__":
    raise SystemExit(main())
