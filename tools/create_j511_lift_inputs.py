#!/usr/bin/env python3
"""Create conservative J511 import metadata for the upstream lifter.

Every import receives an UNKNOWN-PURGE token (0xffff). This prevents the
lifter from silently assuming cdecl when J511's calling convention has not
yet been measured. The output is suitable for generating lifted C that routes
unknown imports through the upstream loud-trap path; it is not a working shim
implementation and does not emit C files.
"""
from __future__ import annotations

import argparse
import json
import re
from pathlib import Path


SHIM_BASE_RE = re.compile(
    r"^\s*#define\s+ISAAC_SHIM_BASE\s+(0x[0-9a-fA-F]+)u\s*$",
    re.MULTILINE,
)


def c_ident(dll: str, symbol: str) -> str:
    stem = dll.lower()
    for suffix in (".dll", "-l1-1-0", ".drv"):
        stem = stem.replace(suffix, "")
    stem = "".join(char if char.isalnum() else "_" for char in stem)
    name = "".join(char if (char.isalnum() or char == "_") else "_" for char in symbol)
    return f"imp_{stem}__{name}"


def generate(report: dict, shim_base: int) -> tuple[dict, dict]:
    rows = list(report.get("imports", []))
    seen_slots = set()
    normalized = []
    for row in rows:
        slot = int(str(row["iatSlotVa"]), 16)
        if slot in seen_slots:
            raise ValueError(f"duplicate J511 IAT slot: 0x{slot:08x}")
        seen_slots.add(slot)
        dll = str(row["dll"])
        symbol = str(row["symbol"])
        if not dll or not symbol:
            raise ValueError(f"missing DLL or symbol for IAT slot 0x{slot:08x}")
        normalized.append({
            "slot": slot,
            "dll": dll,
            "symbol": symbol,
            "callSites": int(row.get("observedCallSites", 0)),
            "cident": c_ident(dll, symbol),
        })

    normalized.sort(key=lambda row: (-row["callSites"], row["dll"], row["symbol"]))
    imports = {
        "schemaVersion": 1,
        "source": "J511 PE-index import reachability report",
        "warning": "Call-site counts are static evidence only; they are not a complete reachability proof.",
        "symbols": [
            {
                "dll": row["dll"],
                "symbol": row["symbol"],
                "iatVa": f"0x{row['slot']:08x}",
                "callSites": row["callSites"],
            }
            for row in normalized
        ],
    }
    shim_rows = []
    for index, row in enumerate(normalized):
        shim_rows.append({
            "index": index,
            "dll": row["dll"],
            "symbol": row["symbol"],
            "iatSlotVa": row["slot"],
            "shimVa": shim_base + index * 16,
            "cident": row["cident"],
            "argBytes": 0xFFFF,
            "isStdcall": 0,
            "argBytesSource": "UNKNOWN-PURGE",
            "convention": "unknown",
            "conventionSource": "not-measured-for-J511",
            "callSites": row["callSites"],
            "verdict": "UNIMPLEMENTED",
            "purgeConfidence": "none",
        })
    shim_table = {
        "schemaVersion": 1,
        "totalImports": len(shim_rows),
        "shimBase": f"0x{shim_base:08x}",
        "warning": (
            "All imports are deliberately UNIMPLEMENTED with UNKNOWN-PURGE. "
            "This metadata prevents unsafe default-cdecl lifting; it does not implement the imports."
        ),
        "imports": shim_rows,
        "dynamicImports": [],
    }
    return imports, shim_table


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--report", required=True, type=Path,
                        help="j511-import-report.json")
    parser.add_argument("--upstream", required=True, type=Path,
                        help="upstream recompiler checkout, used to read ISAAC_SHIM_BASE")
    parser.add_argument("--out", required=True, type=Path,
                        help="directory for imports.json and shim-table.json")
    args = parser.parse_args()

    if not args.report.is_file():
        parser.error(f"import report not found: {args.report}")
    header = args.upstream / "scripts/recomp/host/include/isaac_host.h"
    if not header.is_file():
        parser.error(f"upstream host header not found: {header}")

    match = SHIM_BASE_RE.search(header.read_text(encoding="utf-8"))
    if not match:
        parser.error(f"ISAAC_SHIM_BASE not found in {header}")
    shim_base = int(match.group(1), 16)

    report = json.loads(args.report.read_text(encoding="utf-8"))
    imports, shim_table = generate(report, shim_base)
    args.out.mkdir(parents=True, exist_ok=True)
    imports_path = args.out / "imports.json"
    shim_path = args.out / "shim-table.json"
    imports_path.write_text(json.dumps(imports, indent=2) + "\n", encoding="utf-8")
    shim_path.write_text(json.dumps(shim_table, indent=2) + "\n", encoding="utf-8")
    print(f"J511 imports: {len(imports['symbols'])}")
    print("ABI/purge: UNKNOWN-PURGE for every import; no J460 verdicts copied.")
    print(f"wrote {imports_path}")
    print(f"wrote {shim_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
