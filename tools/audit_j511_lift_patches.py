#!/usr/bin/env python3
"""Audit J460 lift-patch anchors against a freshly generated J511 analysis.

The report is intentionally evidence-only. A matching VA or containing
function is not proof that the old replacement is semantically valid for J511.
No patch is applied and no generated C is modified.
"""
from __future__ import annotations

import argparse
import ast
import json
import re
import sqlite3
from pathlib import Path


HEX = re.compile(r"^0x([0-9a-fA-F]+)")


def _address(value):
    if isinstance(value, ast.Constant):
        if isinstance(value.value, int):
            return value.value
        if isinstance(value.value, str):
            match = HEX.match(value.value.strip())
            if match:
                return int(match.group(1), 16)
    return None


def extract_patch_anchors(source: str) -> list[dict]:
    tree = ast.parse(source)
    anchors = []
    for node in tree.body:
        if isinstance(node, ast.AnnAssign):
            name = node.target.id if isinstance(node.target, ast.Name) else None
            value = node.value
        elif isinstance(node, ast.Assign) and len(node.targets) == 1:
            name = node.targets[0].id if isinstance(node.targets[0], ast.Name) else None
            value = node.value
        else:
            continue
        if not name or not isinstance(value, (ast.Dict, ast.List, ast.Tuple)):
            continue
        if name not in {
            "PATCHES", "BLOCK_PATCHES", "WRAP_PATCHES",
            "RGON_HOOKS", "RGON_INSN_HOOKS", "PROBE_PATCHES",
        }:
            continue

        entries = []
        if isinstance(value, ast.Dict):
            entries = [key for key in value.keys if key is not None]
        else:
            entries = list(value.elts)

        for entry in entries:
            candidate = entry
            if isinstance(entry, ast.Tuple) and entry.elts:
                candidate = entry.elts[0]
            address = _address(candidate)
            if address is None:
                continue
            anchors.append({
                "patchGroup": name,
                "address": address,
                "addressHex": f"0x{address:08x}",
                "sourceLine": getattr(entry, "lineno", getattr(node, "lineno", None)),
            })
    # A source may refer to the same anchor more than once in the same group.
    unique = {(a["patchGroup"], a["address"]): a for a in anchors}
    return sorted(unique.values(), key=lambda a: (a["patchGroup"], a["address"]))


def load_functions(path: Path) -> list[dict]:
    functions = []
    with path.open(encoding="utf-8") as handle:
        for line_number, line in enumerate(handle, 1):
            if not line.strip():
                continue
            row = json.loads(line)
            start = int(str(row["va"]), 16)
            end_value = row.get("endVa")
            if end_value is None:
                continue
            end = int(str(end_value), 16)
            functions.append({
                "start": start,
                "end": end,
                "name": row.get("zhlName") or row.get("name") or "",
            })
    return sorted(functions, key=lambda row: row["start"])


def audit(source: str, functions: list[dict], index: sqlite3.Connection) -> dict:
    anchors = extract_patch_anchors(source)
    instruction_vas = {
        int(row[0]) for row in index.execute("SELECT va FROM insn")
    }
    for anchor in anchors:
        va = anchor["address"]
        containing = next(
            (fn for fn in functions if fn["start"] <= va < fn["end"]),
            None,
        )
        anchor["instructionExistsInJ511"] = va in instruction_vas
        anchor["containingJ511Function"] = (
            f"0x{containing['start']:08x}" if containing else None
        )
        anchor["containingJ511FunctionName"] = containing["name"] if containing else None
        anchor["manualSemanticReviewRequired"] = True
        anchor["applyAllowed"] = False

    groups = {}
    for anchor in anchors:
        group = groups.setdefault(anchor["patchGroup"], {
            "anchors": 0, "exactInstructionMatches": 0, "insideJ511Function": 0,
        })
        group["anchors"] += 1
        group["exactInstructionMatches"] += int(anchor["instructionExistsInJ511"])
        group["insideJ511Function"] += int(anchor["containingJ511Function"] is not None)

    return {
        "schemaVersion": 1,
        "purpose": "Compare upstream J460 lift-patch anchor locations with J511 function/instruction evidence.",
        "totalPatchAnchors": len(anchors),
        "groups": groups,
        "patchesApplied": 0,
        "globalApplyAllowed": False,
        "warning": (
            "Address overlap is not semantic equivalence. Every J460 replacement must be "
            "re-derived and reviewed against J511 bytes and lifted P-code before use."
        ),
        "anchors": anchors,
    }


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True, type=Path,
                        help="local upstream recompiler checkout")
    parser.add_argument("--functions", required=True, type=Path,
                        help="J511 functions.jsonl from the Ghidra export")
    parser.add_argument("--index", required=True, type=Path,
                        help="J511 pe-index.sqlite from the static analysis runner")
    parser.add_argument("--out", required=True, type=Path,
                        help="JSON report output path")
    args = parser.parse_args()

    patch_file = args.upstream / "scripts/recomp/lift/lift_patches.py"
    if not patch_file.is_file():
        parser.error(f"Upstream lift patch file not found: {patch_file}")
    if not args.functions.is_file():
        parser.error(f"J511 function inventory not found: {args.functions}")
    if not args.index.is_file():
        parser.error(f"J511 PE index not found: {args.index}")

    source = patch_file.read_text(encoding="utf-8")
    functions = load_functions(args.functions)
    with sqlite3.connect(args.index) as db:
        report = audit(source, functions, db)

    args.out.parent.mkdir(parents=True, exist_ok=True)
    args.out.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"J460 lift-patch anchors found: {report['totalPatchAnchors']}")
    for group, stats in sorted(report["groups"].items()):
        print(
            f"  {group}: {stats['anchors']} anchors, "
            f"{stats['exactInstructionMatches']} exact instruction matches, "
            f"{stats['insideJ511Function']} inside J511 functions"
        )
    print("No patches were applied; every anchor requires semantic review.")
    print(f"wrote {args.out}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
