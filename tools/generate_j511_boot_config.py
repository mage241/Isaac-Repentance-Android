#!/usr/bin/env python3
"""Derive a J511-specific C boot layout from fresh PE boot-table artifacts.

This replaces the upstream J460 address constants. It validates that the
identity-mapped PE image, guest heap, stack, TEB/TLS and import shim slots do
not overlap before emitting a header. It does not claim that imports are
implemented or that the resulting game has booted.
"""
from __future__ import annotations

import argparse
import json
from pathlib import Path


def number(value, field: str) -> int:
    if isinstance(value, int):
        return value
    if isinstance(value, str):
        try:
            return int(value, 0)
        except ValueError:
            pass
    raise ValueError(f"missing or invalid numeric field: {field}")


def align_up(value: int, alignment: int) -> int:
    return (value + alignment - 1) & ~(alignment - 1)


def derive(boot: dict, mem: dict, import_data: dict) -> dict:
    image_base = number(boot.get("imageBase"), "imageBase")
    image_size = number(boot.get("sizeOfImage"), "sizeOfImage")
    image_end = image_base + image_size
    if image_base != 0x00400000:
        raise ValueError(f"identity map expects preferred image base 0x00400000, got 0x{image_base:08x}")
    if number(mem.get("imageBase"), "memimage.imageBase") != image_base:
        raise ValueError("boot-table and memory-image base addresses disagree")
    if number(mem.get("sizeOfImage"), "memimage.sizeOfImage") != image_size:
        raise ValueError("boot-table and memory-image image sizes disagree")

    startup = boot.get("startup") or {}
    main_va = number(startup.get("mainVa"), "startup.mainVa")
    entry_va = number(boot.get("entryVa"), "entryVa")
    tables = startup.get("initTermTables") or []
    if len(tables) != 2:
        raise ValueError(f"expected exactly two CRT initializer tables, got {len(tables)}")
    by_order = {number(t.get("runOrder"), "initTermTables.runOrder"): t for t in tables}
    if set(by_order) != {1, 2}:
        raise ValueError("CRT initializer tables must have distinct runOrder values 1 (XI) and 2 (XC)")
    xi, xc = by_order[1], by_order[2]
    xi_start, xi_end = number(xi.get("startVa"), "XI.startVa"), number(xi.get("endVa"), "XI.endVa")
    xc_start, xc_end = number(xc.get("startVa"), "XC.startVa"), number(xc.get("endVa"), "XC.endVa")
    for label, start, end in (("entry", entry_va, entry_va + 1), ("main", main_va, main_va + 1),
                              ("XI", xi_start, xi_end), ("XC", xc_start, xc_end)):
        if start < image_base or end > image_end or start >= end:
            raise ValueError(f"{label} range 0x{start:08x}..0x{end:08x} lies outside J511 image")

    tls = boot.get("tls") or {}
    tls_present = bool(tls.get("present"))
    tls_template = number(tls.get("rawDataStartVa", 0), "tls.rawDataStartVa") if tls_present else 0
    tls_size = number(tls.get("rawDataBytes", 0), "tls.rawDataBytes") if tls_present else 0
    if tls_size > 0x400:
        raise ValueError(f"J511 TLS template ({tls_size} bytes) exceeds the host TLS block (1024 bytes)")
    tls_index = number(tls.get("indexAddrVa", 0), "tls.indexAddrVa") if tls_present else 0
    tls_callbacks = number(tls.get("callbacksAddrVa", 0), "tls.callbacksAddrVa") if tls_present else 0
    callback_list = tls.get("callbacks", []) if tls_present else []
    if tls_size and (tls_template < image_base or tls_template + tls_size > image_end):
        raise ValueError("TLS template lies outside the image")
    for name, va in (("TLS index", tls_index), ("TLS callback array", tls_callbacks)):
        if va and not image_base <= va < image_end:
            raise ValueError(f"{name} lies outside the image")

    iat = boot.get("iat") or {}
    iat_slots = number(iat.get("symbolSlots"), "iat.symbolSlots")
    slots = [s for s in iat.get("slots", []) if not s.get("terminator")]
    if len(slots) != iat_slots:
        raise ValueError("IAT symbolSlots count does not match non-terminator slots")
    iat_va = min((number(s.get("slotVa"), "iat.slotVa") for s in slots), default=0)
    imports = import_data.get("symbols") or []
    if len(imports) != iat_slots:
        raise ValueError(f"import metadata has {len(imports)} symbols but PE IAT has {iat_slots}")

    stack_reserve = number(boot.get("stackReserve"), "stackReserve")
    if stack_reserve <= 0 or stack_reserve > 0x01000000:
        raise ValueError(f"unreasonable PE stack reserve: 0x{stack_reserve:x}")

    # Keep the upstream guest/host partition, but move the heap beyond the
    # larger J511 image. The measured stack and fixed TEB/shim areas stay apart.
    heap_va = align_up(image_end, 0x00100000)
    heap_size = 0x18000000
    stack_top = 0x19ff0000
    stack_bottom = stack_top - stack_reserve
    teb_va, peb_va, tls_array_va, tls_block_va = 0x1a000000, 0x1a001000, 0x1a002000, 0x1a003000
    shim_base, shim_stride = 0x1b000000, 16
    shim_end = shim_base + iat_slots * shim_stride
    guest_limit, host_base = 0x1bf00000, 0x1c000000
    regions = [
        ("PE image", image_base, image_end),
        ("guest heap", heap_va, heap_va + heap_size),
        ("guest stack", stack_bottom, stack_top),
        ("TEB/PEB/TLS", teb_va, tls_block_va + 0x1000),
        ("shim tokens", shim_base, shim_end),
    ]
    for i, (an, alo, ahi) in enumerate(regions):
        if alo < 0 or ahi <= alo or ahi > guest_limit:
            raise ValueError(f"{an} exceeds guest address limit: 0x{alo:08x}..0x{ahi:08x}")
        for bn, blo, bhi in regions[i + 1:]:
            if alo < bhi and blo < ahi:
                raise ValueError(f"guest regions overlap: {an} and {bn}")
    if heap_va + heap_size > stack_bottom:
        raise ValueError("guest heap collides with measured stack reservation")
    if shim_end > guest_limit:
        raise ValueError("shim token table exceeds guest address limit")

    return {
        "image_base": image_base, "image_size": image_size, "image_end": image_end,
        "entry_va": entry_va, "main_va": main_va, "iat_va": iat_va, "iat_slots": iat_slots,
        "xi_start": xi_start, "xi_end": xi_end, "xc_start": xc_start, "xc_end": xc_end,
        "tls_cb_va": tls_callbacks, "tls_index_va": tls_index,
        "tls_template_va": tls_template, "tls_template_size": tls_size,
        "heap_va": heap_va, "heap_size": heap_size, "stack_top": stack_top,
        "stack_size": stack_reserve, "teb_va": teb_va, "peb_va": peb_va,
        "tls_array_va": tls_array_va, "tls_block_va": tls_block_va,
        "shim_base": shim_base, "shim_stride": shim_stride,
        "guest_limit": guest_limit, "guard_va": guest_limit, "guard_size": 0x00100000,
        "host_base": host_base, "tls_callbacks": callback_list,
        "regions": [{"name": n, "start": f"0x{a:08x}", "end": f"0x{b:08x}"} for n, a, b in regions],
    }


def emit_header(config: dict, destination: Path) -> None:
    mapping = {
        "ISAAC_IMAGE_BASE": "image_base", "ISAAC_IMAGE_SIZE": "image_size",
        "ISAAC_IMAGE_END": "image_end", "ISAAC_ENTRY_VA": "entry_va",
        "ISAAC_MAIN_VA": "main_va", "ISAAC_IAT_VA": "iat_va",
        "ISAAC_IAT_SLOTS": "iat_slots", "ISAAC_XI_START_VA": "xi_start",
        "ISAAC_XI_END_VA": "xi_end", "ISAAC_XC_START_VA": "xc_start",
        "ISAAC_XC_END_VA": "xc_end", "ISAAC_TLS_CB_VA": "tls_cb_va",
        "ISAAC_TLS_INDEX_VA": "tls_index_va", "ISAAC_TLS_TEMPLATE_VA": "tls_template_va",
        "ISAAC_TLS_TEMPLATE_SIZE": "tls_template_size", "ISAAC_HEAP_VA": "heap_va",
        "ISAAC_HEAP_SIZE": "heap_size", "ISAAC_STACK_TOP_VA": "stack_top",
        "ISAAC_STACK_SIZE": "stack_size", "ISAAC_TEB_VA": "teb_va",
        "ISAAC_PEB_VA": "peb_va", "ISAAC_TLS_ARRAY_VA": "tls_array_va",
        "ISAAC_TLS_BLOCK_VA": "tls_block_va", "ISAAC_SHIM_BASE": "shim_base",
        "ISAAC_SHIM_STRIDE": "shim_stride", "ISAAC_GUEST_LIMIT_VA": "guest_limit",
        "ISAAC_GUARD_VA": "guard_va", "ISAAC_GUARD_SIZE": "guard_size",
        "ISAAC_HOST_BASE_VA": "host_base",
    }
    lines = [
        "/* Generated from this J511 executable's PE boot tables. Do not hand-edit. */",
        "#ifndef ISAAC_J511_BOOT_CONFIG_H", "#define ISAAC_J511_BOOT_CONFIG_H", "",
    ]
    for macro, key in mapping.items():
        lines.append(f"#define {macro} 0x{config[key]:08x}u")
    lines.extend(["", "#endif", ""])
    destination.parent.mkdir(parents=True, exist_ok=True)
    destination.write_text("\n".join(lines), encoding="utf-8")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--boot-tables", required=True, type=Path)
    parser.add_argument("--memimage", required=True, type=Path)
    parser.add_argument("--imports", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path, help="generated C header path")
    parser.add_argument("--json-out", type=Path, help="optional machine-readable config path")
    args = parser.parse_args()
    try:
        boot = json.loads(args.boot_tables.read_text(encoding="utf-8"))
        mem = json.loads(args.memimage.read_text(encoding="utf-8"))
        imports = json.loads(args.imports.read_text(encoding="utf-8"))
        config = derive(boot, mem, imports)
        emit_header(config, args.out)
        if args.json_out:
            args.json_out.parent.mkdir(parents=True, exist_ok=True)
            args.json_out.write_text(json.dumps(config, indent=2) + "\n", encoding="utf-8")
        print(f"J511 image: 0x{config['image_base']:08x}..0x{config['image_end']:08x}")
        print(f"J511 heap: 0x{config['heap_va']:08x}..0x{config['heap_va'] + config['heap_size']:08x}")
        print(f"J511 main: 0x{config['main_va']:08x}; IAT imports: {config['iat_slots']}")
        print(f"TLS callbacks: {len(config['tls_callbacks'])}; XI: 0x{config['xi_start']:08x}..0x{config['xi_end']:08x}; XC: 0x{config['xc_start']:08x}..0x{config['xc_end']:08x}")
        print(f"wrote {args.out}")
        return 0
    except (OSError, ValueError, KeyError, TypeError) as error:
        print(f"J511 boot config: {error}")
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
