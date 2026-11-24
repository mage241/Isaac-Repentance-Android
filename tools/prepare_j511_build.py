#!/usr/bin/env python3
"""Prepare an isolated J511 host overlay and invoke the upstream WASM linker.

This never edits the upstream checkout's tracked source. It stages a private
host overlay, replaces J460 boot constants with generated J511 config, and
keeps every unmeasured import UNKNOWN-PURGE/UNIMPLEMENTED. A successful link
is a diagnostic build, NOT proof the game can boot or play.
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import re
import shutil
import subprocess
import sys
from pathlib import Path

KNOWN = {
    "d8014a5d998a02ce1da894e125caf61b233a871894a231b5597ec68c926785e": 9_347_072,
    "024ed7300fbed8b65afa1fdd1e36f20b446ede65dcdda0c8375d0423aa9f078d": 9_537_032,
}
GENERATED = ("shim_decls.h", "shim_table.c", "shim_weak.c")
UNMAPPED_LAYOUT_MACROS = (
    "ISAAC_TEXT_VA", "ISAAC_RDATA_VA", "ISAAC_DATA_VA", "ISAAC_SCRT_MAIN_VA",
)


def sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b""):
            h.update(chunk)
    return h.hexdigest()


def verify_j511(exe: Path) -> str:
    digest = sha256(exe)
    if KNOWN.get(digest) != exe.stat().st_size:
        raise ValueError(f"Unsupported J511 executable: size={exe.stat().st_size}, sha256={digest}")
    return digest


def hash_host_sources(root: Path) -> str:
    root = root.resolve(strict=True)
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


def validate_host_address_audit(
    report: dict, expected_sha256: str, expected_host_source_sha256: str,
    allow_unreviewed: bool = False,
) -> int:
    if str(report.get("executableSha256", "")).lower() != expected_sha256.lower():
        raise ValueError("J511 host-address audit does not match the selected executable.")
    if str(report.get("hostSourceSha256", "")).lower() != expected_host_source_sha256.lower():
        raise ValueError("J511 host-address audit does not match the current upstream host sources.")
    occurrences = report.get("occurrences", [])
    if not isinstance(occurrences, list):
        raise ValueError("J511 host-address audit has an invalid occurrences list.")
    if occurrences and not allow_unreviewed:
        counts = {}
        for row in occurrences:
            key = row.get("classification", "unclassified")
            counts[key] = counts.get(key, 0) + 1
        raise ValueError(
            "Upstream host code still contains J460-era guest address literals requiring manual J511 review: "
            + json.dumps(counts, sort_keys=True)
            + ". Refusing to link; use --allow-unreviewed-host-addresses only for a non-playable diagnostic link."
        )
    return len(occurrences)


def validate_staging_paths(upstream: Path, out: Path) -> Path:
    upstream = upstream.resolve(strict=True)
    out = out.resolve()
    if out == Path(out.anchor):
        raise ValueError("Refusing to use a filesystem root as the J511 staging directory.")
    if out == upstream or out in upstream.parents or upstream in out.parents:
        raise ValueError("J511 staging directory must be outside the upstream checkout.")
    overlay = out / "host-overlay"
    if overlay.is_symlink():
        raise ValueError(f"Refusing to replace a symlink staging overlay: {overlay}")
    return overlay


def patch_host_header_text(source: str) -> str:
    start_token = "#define ISAAC_IMAGE_BASE"
    end_token = "#define ISAAC_HOST_BASE_VA"
    start = source.find(start_token)
    end_start = source.find(end_token, start)
    if start < 0 or end_start < 0:
        raise ValueError("Upstream isaac_host.h layout block did not match the audited source shape.")
    end = source.find("\n", end_start)
    if end < 0:
        end = len(source)
    else:
        end += 1
    original = source[start:end]
    replacement = (
        "#if defined(ISAAC_J511_BUILD)\n"
        '#include "j511_boot_config.h"\n'
        "/* Host-owned guest handles remain in the reserved J511 address region. */\n"
        "#define ISAAC_TLS_BLOCK_SIZE 0x400u\n"
        "#define ISAAC_MODULE_BASE 0x1a010000u\n"
        "#define ISAAC_MODULE_STRIDE 0x1000u\n"
        "#define ISAAC_HANDLE_BASE 0x1a030000u\n"
        "#define ISAAC_HANDLE_STRIDE 16u\n"
        "/* These J460 section/startup addresses are intentionally unavailable. */\n"
        "#define ISAAC_TEXT_VA J511_LAYOUT_MACRO_NOT_DERIVED\n"
        "#define ISAAC_RDATA_VA J511_LAYOUT_MACRO_NOT_DERIVED\n"
        "#define ISAAC_DATA_VA J511_LAYOUT_MACRO_NOT_DERIVED\n"
        "#define ISAAC_SCRT_MAIN_VA J511_LAYOUT_MACRO_NOT_DERIVED\n"
        "#else\n" + original +
        "#endif /* ISAAC_J511_BUILD */\n"
    )
    return source[:start] + replacement + source[end:]


def patch_host_boot_text(source: str) -> str:
    old_comment = "/* .tls raw-data template: 17 bytes at 0x00bb3318 (zero-fill, see boot log). */"
    if source.count(old_comment) != 1:
        raise ValueError("host_boot.c TLS template comment did not match the audited upstream source.")
    source = source.replace(old_comment, "/* TLS template VA/size are generated from the J511 PE TLS directory. */", 1)
    for line in (
        "#define ISAAC_TLS_TEMPLATE_VA  0x00bb3318u",
        "#define ISAAC_TLS_TEMPLATE_SIZE 17u",
    ):
        if source.count(line) != 1:
            raise ValueError("host_boot.c TLS hard-code did not match the audited upstream source.")
        source = source.replace(line + "\n", "", 1)
    source = source.replace(
        "* 0x00c71628 as the _tls_index cell.",
        "* the _tls_index cell.",
    )
    source = source.replace(
        "* raw-data template, zero-filled beyond 17 bytes, planted at slot 0 so",
        "* raw-data template, zero-filled beyond its measured size, planted at slot 0 so",
    )
    source = source.replace(
        "/* The TLS raw-data template is 17 bytes at 0x00bb3318..0x00bb3329 with",
        "/* The TLS raw-data template size and address come from J511 PE metadata;",
    )
    return source


def patch_pe_text(source: str, upstream: Path) -> str:
    old_root = "REPO_ROOT = Path(__file__).resolve().parents[3]"
    old_out = 'OUT_DIR = REPO_ROOT / "output" / "recomp" / "host"'
    old_census = 'CENSUS_DIR = REPO_ROOT / "output" / "recomp" / "census"'
    if source.count(old_root) != 1 or source.count(old_out) != 1 or source.count(old_census) != 1:
        raise ValueError("Upstream host/pe.py path constants did not match the audited source shape.")
    source = source.replace(old_root, f"REPO_ROOT = Path({str(upstream)!r})", 1)
    source = source.replace(old_out, 'OUT_DIR = REPO_ROOT / "output" / "j511" / "host-build"')
    source = source.replace(old_census, 'CENSUS_DIR = REPO_ROOT / "output" / "j511" / "census"')
    return source


def make_build_script(source: str, upstream: Path, overlay: Path) -> str:
    old = (
        'HERE = Path(__file__).resolve().parent\n'
        'HOST = HERE.parent / "host"\n'
        'REPO_ROOT = HERE.parents[2]\n'
        'OUT_LIFT = REPO_ROOT / "output" / "recomp" / "lift"\n'
        'OUT_HOST = REPO_ROOT / "output" / "recomp" / "host"\n'
        'BOOT_OUT = OUT_LIFT / "boot"'
    )
    new = (
        f'HERE = Path({str(upstream / "scripts/recomp/lift")!r})\n'
        f'HOST = Path({str(overlay)!r})\n'
        'REPO_ROOT = HERE.parents[2]\n'
        'OUT_LIFT = REPO_ROOT / "output" / "j511" / "lift"\n'
        'OUT_HOST = REPO_ROOT / "output" / "j511" / "host-build"\n'
        'BOOT_OUT = OUT_LIFT / "boot"'
    )
    if source.count(old) != 1:
        raise ValueError("Upstream build_boot.py path constants did not match the audited source shape.")
    source = source.replace(old, new, 1)

    old_host = '    "-O1", "-std=gnu11", "-Wall", "-Wextra", "-Wno-unused-parameter",\n]'
    new_host = '    "-O1", "-std=gnu11", "-Wall", "-Wextra", "-Wno-unused-parameter", "-DISAAC_J511_BUILD=1",\n]'
    old_lift = 'LIFT_CFLAGS = ["-O2", "-w", "-DRECOMP_MEM_CHECK=1"]'
    new_lift = 'LIFT_CFLAGS = ["-O2", "-w", "-DRECOMP_MEM_CHECK=1", "-DISAAC_J511_BUILD=1"]'
    if source.count(old_host) != 1 or source.count(old_lift) != 1:
        raise ValueError("Upstream build_boot.py compiler flag declarations did not match the audited source shape.")
    source = source.replace(old_host, new_host, 1).replace(old_lift, new_lift, 1)
    return source


def prepare(args) -> tuple[Path, Path]:
    upstream = args.upstream.resolve(strict=True)
    analysis = args.analysis_dir.resolve(strict=True)
    lift = args.lift_dir.resolve(strict=True)
    out = args.out.resolve()
    exe = args.input.resolve(strict=True)
    digest = verify_j511(exe)

    config_json = analysis / "host" / "j511_boot_config.json"
    config_header = analysis / "host" / "j511_boot_config.h"
    imports_path = analysis / "lift-inputs" / "imports.json"
    shims_path = analysis / "lift-inputs" / "shim-table.json"
    generated_dir = analysis / "lift-inputs" / "generated"
    for p in (config_json, config_header, imports_path, shims_path, *(generated_dir / n for n in GENERATED)):
        if not p.is_file():
            raise FileNotFoundError(f"Required J511 build input is missing: {p}")
    if not list(lift.glob("lifted_*.c")):
        raise ValueError(f"No lifted_*.c files found in {lift}; run run_j511_lift.py first.")
    lift_summary_path = lift / "summary.json"
    lift_provenance_path = lift / ".j511-function-starts.json"
    if not lift_summary_path.is_file() or not lift_provenance_path.is_file():
        raise FileNotFoundError("J511 lift summary/provenance is missing; run run_j511_lift.py to completion.")
    lift_summary = json.loads(lift_summary_path.read_text(encoding="utf-8"))
    lift_provenance = json.loads(lift_provenance_path.read_text(encoding="utf-8"))
    if int(lift_summary.get("failed", 0)) != 0:
        raise ValueError("J511 lift summary reports failed functions; refusing to link.")
    if str(lift_provenance.get("executableSha256", "")).lower() != digest:
        raise ValueError("J511 lifted C provenance does not match the selected executable.")

    config = json.loads(config_json.read_text(encoding="utf-8"))
    imports = json.loads(imports_path.read_text(encoding="utf-8"))
    shims = json.loads(shims_path.read_text(encoding="utf-8"))
    analysis_summary_path = analysis / "j511-static-analysis-summary.json"
    if not analysis_summary_path.is_file():
        raise FileNotFoundError(f"J511 static-analysis summary is missing: {analysis_summary_path}")
    analysis_summary = json.loads(analysis_summary_path.read_text(encoding="utf-8"))
    if str(analysis_summary.get("sha256", "")).lower() != digest:
        raise ValueError("J511 static-analysis artifacts do not match the selected executable.")
    address_audit_path = analysis / "host-address-audit.json"
    if not address_audit_path.is_file():
        raise FileNotFoundError("J511 host-address audit is missing; rerun static analysis with --functions.")
    address_audit = json.loads(address_audit_path.read_text(encoding="utf-8"))
    host_source_root = upstream / "scripts/recomp/host/src"
    expected_host_source_sha256 = hash_host_sources(host_source_root)
    validate_host_address_audit(
        address_audit, digest, expected_host_source_sha256,
        args.allow_unreviewed_host_addresses,
    )
    if int(str(config["shim_base"]), 0) != int(str(shims["shimBase"]), 0):
        raise ValueError("J511 boot config and import shim table use different shim bases.")
    if int(config["iat_slots"]) != len(imports.get("symbols", [])) or len(imports["symbols"]) != len(shims.get("imports", [])):
        raise ValueError("J511 IAT/import/shim counts disagree.")
    if shims.get("warning") is None or any(row.get("verdict") != "UNIMPLEMENTED" or row.get("argBytes") != 0xFFFF for row in shims["imports"]):
        raise ValueError("Only conservative UNKNOWN-PURGE J511 trap shims are accepted.")
    lift_runner_path = Path(__file__).with_name("run_j511_lift.py")
    spec = importlib.util.spec_from_file_location("j511_lift_validation", lift_runner_path)
    if spec is None or spec.loader is None:
        raise RuntimeError("Could not load J511 lift metadata validator.")
    lift_validator = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(lift_validator)
    lift_validator.validate_import_metadata(imports_path, shims_path)

    overlay = validate_staging_paths(upstream, out)
    out.mkdir(parents=True, exist_ok=True)
    host_source = upstream / "scripts/recomp/host"
    if not (host_source / "include/isaac_host.h").is_file() or not (upstream / "scripts/recomp/lift/build_boot.py").is_file():
        raise FileNotFoundError("Upstream host or build_boot.py checkout is incomplete.")

    if overlay.exists():
        if not overlay.is_dir():
            raise ValueError(f"J511 staging overlay exists but is not a directory: {overlay}")
        shutil.rmtree(overlay)
    shutil.copytree(host_source, overlay)
    (overlay / "include/j511_boot_config.h").write_bytes(config_header.read_bytes())

    header = overlay / "include/isaac_host.h"
    header.write_text(patch_host_header_text(header.read_text(encoding="utf-8")), encoding="utf-8")
    boot = overlay / "src/host_boot.c"
    boot.write_text(patch_host_boot_text(boot.read_text(encoding="utf-8")), encoding="utf-8")
    pe = overlay / "pe.py"
    pe.write_text(patch_pe_text(pe.read_text(encoding="utf-8"), upstream), encoding="utf-8")
    for name in GENERATED:
        shutil.copy2(generated_dir / name, overlay / "generated" / name)

    # Refuse to compile if any source still consumes one of the four J460-only
    # layout macros deliberately poisoned in the J511 header.
    scan_roots = [overlay / "src", overlay / "include", overlay / "generated", lift]
    for root in scan_roots:
        for file in root.rglob("*"):
            if file.is_file() and file.suffix in (".c", ".h") and file != header:
                data = file.read_text(encoding="utf-8", errors="replace")
                for macro in UNMAPPED_LAYOUT_MACROS:
                    if re.search(r"\b" + macro + r"\b", data):
                        raise ValueError(f"J511 build references an un-derived J460 macro {macro} in {file}")

    build_source = (upstream / "scripts/recomp/lift/build_boot.py").read_text(encoding="utf-8")
    patched = make_build_script(build_source, upstream, overlay)
    out.mkdir(parents=True, exist_ok=True)
    build_script = out / "build_boot_j511.py"
    build_script.write_text(patched, encoding="utf-8")
    return overlay, build_script


def main() -> int:
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("--upstream", required=True, type=Path)
    ap.add_argument("--input", required=True, type=Path, help="audited J511 isaac-ng.exe")
    ap.add_argument("--analysis-dir", required=True, type=Path, help="run_j511_static_analysis.py output")
    ap.add_argument("--lift-dir", required=True, type=Path, help="run_j511_lift.py output")
    ap.add_argument("--out", required=True, type=Path, help="private staging directory")
    ap.add_argument("--jobs", type=int, default=8)
    ap.add_argument(
        "--allow-unreviewed-host-addresses", action="store_true",
        help="permit a diagnostic link despite inherited J460 host VA literals; never implies playability",
    )
    ap.add_argument("--dry-run", action="store_true", help="prepare the overlay and build script without invoking Emscripten")
    args = ap.parse_args()
    try:
        if not 1 <= args.jobs <= 64:
            raise ValueError("--jobs must be between 1 and 64")
        overlay, script = prepare(args)
        print(f"J511 host overlay: {overlay}")
        print(f"J511 build script: {script}")
        if args.dry_run:
            print("Dry run: no compiler or linker was invoked.")
            return 0
        cmd = [
            sys.executable, str(script), "--dir", str(args.lift_dir.resolve()),
            "--web", "--no-lift-patches", "--jobs", str(args.jobs),
        ]
        print("Running isolated J511 WebAssembly diagnostic build (J460 semantic patches disabled).")
        result = subprocess.run(cmd, cwd=args.upstream.resolve(), check=False)
        return result.returncode
    except (OSError, ValueError, KeyError, TypeError, json.JSONDecodeError) as error:
        print(f"J511 build preparation: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
