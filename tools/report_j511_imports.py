#!/usr/bin/env python3
"""Report J511 import reachability evidence from a fresh PE index.

Counts direct IAT call sites and calls through import thunks. It deliberately
does not assign ABI conventions, purge sizes, or shim verdicts: those require
additional J511-specific evidence and review.
"""
from __future__ import annotations

import argparse
import csv
import json
import re
import sqlite3
from collections import defaultdict
from pathlib import Path


def build_report(db: sqlite3.Connection) -> dict:
    imports = {
        int(va): str(name)
        for va, name in db.execute("SELECT va, name FROM imp ORDER BY va")
    }
    direct = defaultdict(list)
    for src, dst in db.execute(
        "SELECT src, dst FROM xref WHERE kind='call_mem' ORDER BY dst, src"
    ):
        if dst in imports:
            direct[int(dst)].append(int(src))

    thunks = defaultdict(list)
    for thunk_va, slot_va in db.execute(
        "SELECT src, dst FROM xref WHERE kind='jmp_mem' ORDER BY dst, src"
    ):
        if slot_va in imports:
            thunks[int(slot_va)].append(int(thunk_va))

    thunk_calls = defaultdict(list)
    for slot_va, thunk_vas in thunks.items():
        for thunk_va in thunk_vas:
            for src, in db.execute(
                "SELECT src FROM xref WHERE dst=? AND kind IN ('call','call_slot') ORDER BY src",
                (thunk_va,),
            ):
                thunk_calls[slot_va].append(int(src))

    # Match only a MOV from an absolute IAT address into a general register.
    # This records register-held import pointers without pretending that the
    # subsequent indirect CALL was conclusively paired with that load.
    absolute_mov = re.compile(
        r"^\\s*[a-z][a-z0-9]*,\\s*(?:dword ptr\\s*)?\\[\\s*(0x[0-9a-fA-F]+)\\s*\\]\\s*$",
        re.IGNORECASE,
    )
    reg_loads = defaultdict(list)
    try:
        for va, operands in db.execute("SELECT va, ops FROM insn WHERE mn='mov' ORDER BY va"):
            match = absolute_mov.match(str(operands))
            if match:
                slot = int(match.group(1), 16)
                if slot in imports:
                    reg_loads[slot].append(int(va))
    except sqlite3.OperationalError:
        # Keep working with older PE-index schemas, but mark the evidence as
        # unavailable rather than silently treating it as zero.
        reg_loads_available = False
    else:
        reg_loads_available = True

    rows = []
    for slot, qualified in imports.items():
        dll, sep, symbol = qualified.partition("!")
        direct_sites = sorted(set(direct.get(slot, [])))
        thunk_sites = sorted(set(thunk_calls.get(slot, [])))
        thunk_entries = sorted(set(thunks.get(slot, [])))
        register_load_sites = sorted(set(reg_loads.get(slot, [])))
        all_sites = sorted(set(direct_sites + thunk_sites))
        status = (
            "HAS_STATIC_CALL_EVIDENCE" if all_sites else
            "REGISTER_HELD_LOAD_EVIDENCE" if register_load_sites else
            "NO_DIRECT_OR_THUNK_CALL_EVIDENCE"
        )
        rows.append({
            "iatSlotVa": f"0x{slot:08x}",
            "dll": dll,
            "symbol": symbol if sep else "",
            "directCallSites": len(direct_sites),
            "thunkEntries": len(thunk_entries),
            "callsViaThunks": len(thunk_sites),
            "registerHeldLoads": len(register_load_sites),
            "registerHeldLoadVas": [f"0x{x:08x}" for x in register_load_sites],
            "observedCallSites": len(all_sites),
            "directCallSiteVas": [f"0x{x:08x}" for x in direct_sites],
            "thunkEntryVas": [f"0x{x:08x}" for x in thunk_entries],
            "thunkCallSiteVas": [f"0x{x:08x}" for x in thunk_sites],
            "status": status,
            "shimVerdict": "UNCLASSIFIED",
            "callingConvention": "UNCLASSIFIED",
            "purgeBytes": None,
        })
    rows.sort(key=lambda row: (-row["observedCallSites"], row["dll"], row["symbol"]))
    with_sites = sum(1 for row in rows if row["observedCallSites"])
    return {
        "schemaVersion": 1,
        "evidenceSource": "J511 PE index SQLite (direct IAT calls + calls to import thunks)",
        "totalImports": len(rows),
        "importsWithStaticCallEvidence": with_sites,
        "importsWithoutDirectOrThunkEvidence": len(rows) - with_sites,
        "totalObservedCallSites": sum(row["observedCallSites"] for row in rows),
        "totalRegisterHeldLoads": sum(row["registerHeldLoads"] for row in rows),
        "registerHeldLoadEvidenceAvailable": reg_loads_available,
        "warning": (
            "No direct/thunk call evidence does not prove an import is unreachable. "
            "Register-held loads are counted but not paired with later indirect calls; dynamically resolved imports are not classified here."
        ),
        "safety": (
            "Calling conventions, stack purge sizes, and shim verdicts are intentionally "
            "unclassified; do not reuse J460 address-based decisions."
        ),
        "imports": rows,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--index", required=True, type=Path,
                        help="J511 pe-index.sqlite generated by run_j511_static_analysis.py")
    parser.add_argument("--out", required=True, type=Path,
                        help="output JSON report path")
    args = parser.parse_args()
    if not args.index.is_file():
        parser.error(f"PE index does not exist: {args.index}")

    with sqlite3.connect(args.index) as db:
        report = build_report(db)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    csv_path = args.out.with_suffix(".csv")
    with csv_path.open("w", newline="", encoding="utf-8") as handle:
        fields = [
            "iatSlotVa", "dll", "symbol", "directCallSites", "thunkEntries",
            "callsViaThunks", "registerHeldLoads", "observedCallSites", "status", "shimVerdict",
            "callingConvention", "purgeBytes",
        ]
        writer = csv.DictWriter(handle, fieldnames=fields)
        writer.writeheader()
        for row in report["imports"]:
            writer.writerow({key: row[key] for key in fields})

    print(f"imports: {report['totalImports']}")
    print(f"with direct/thunk call evidence: {report['importsWithStaticCallEvidence']}")
    print(f"without direct/thunk evidence: {report['importsWithoutDirectOrThunkEvidence']}")
    print(f"observed call sites: {report['totalObservedCallSites']}")
    print(f"wrote {args.out}")
    print(f"wrote {csv_path}")
    print("All shim verdicts and ABI classifications remain UNCLASSIFIED.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
