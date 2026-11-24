#!/usr/bin/env python3
"""Generate fresh, executable-derived J511 analysis artifacts.

This runner does not patch, unpack, execute, or modify the supplied game EXE.
It stages copies of selected upstream analysis scripts in a temporary workspace
and applies narrow path/hash-override edits there only. The upstream checkout
and the Android repository remain untouched.

Outputs:
  - a J511-specific Capstone PE/xref SQLite index
  - boot tables, IAT slots and initializer inventory (startup heuristics are
    reported as evidence and may reject a changed CRT startup shape)
  - a J511 memory image and segmented image containers

These are analysis/build inputs, not a playable runtime.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

KNOWN = {
    "A": ("d8014a5d998a02ce1da894e125caf61b233a871894a231b5597ec68c926785e1", 9_347_072),
    "B": ("024ed7300fbed8b65afa1fdd1e36f20b446ede65dcdda0c8375d0423aa9f078d", 9_537_032),
}


def identify(path: Path) -> tuple[str, str]:
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    size = path.stat().st_size
    for variant, (expected_hash, expected_size) in KNOWN.items():
        if digest == expected_hash and size == expected_size:
            return variant, digest
    raise ValueError(
        "Input does not match either audited J511 executable. "
        f"Observed size={size}, sha256={digest}."
    )


def copy_script(src: Path, dst: Path) -> None:
    if not src.is_file():
        raise FileNotFoundError(f"Required upstream script is missing: {src}")
    dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(src, dst)


def prepare_workspace(upstream: Path, workspace: Path) -> None:
    """Copy just the script modules needed; never edits the upstream checkout."""
    decomp = workspace / "scripts" / "decomp" / "tools"
    host = workspace / "scripts" / "recomp" / "host"
    copy_script(upstream / "scripts/decomp/tools/pe.py", decomp / "pe.py")
    copy_script(upstream / "scripts/decomp/tools/build-pe-index.py", decomp / "build-pe-index.py")
    copy_script(upstream / "scripts/recomp/host/pe.py", host / "pe.py")
    copy_script(upstream / "scripts/recomp/host/boot_tables.py", host / "boot_tables.py")
    copy_script(upstream / "scripts/recomp/host/memimage.py", host / "memimage.py")

    # The upstream census PE module pins one exact J460 SHA. In this isolated
    # copy only, allow an explicit input path and disable that old hash gate.
    p = decomp / "pe.py"
    source = p.read_text(encoding="utf-8")
    source = source.replace(
        'PE_PATH = REPO_ROOT / "tools" / "isaac-ng.unpacked.exe"',
        'PE_PATH = Path(os.environ.get("ISAAC_PE_PATH", str(REPO_ROOT / "tools" / "isaac-ng.unpacked.exe")))',
    )
    source = source.replace(
        "import struct\n",
        "import os\nimport struct\n",
        1,
    )
    source = source.replace(
        "def __init__(self, path: Path = PE_PATH, verify_hash: bool = True):",
        "def __init__(self, path: Path = PE_PATH, verify_hash: bool = False):",
    )
    if "ISAAC_PE_PATH" not in source or "verify_hash: bool = False" not in source:
        raise RuntimeError("Could not safely adapt the temporary census PE reader.")
    p.write_text(source, encoding="utf-8")

    # The host PE module has no hash gate, but its input/output locations are
    # fixed. Make those paths explicit in the temporary copy only.
    p = host / "pe.py"
    source = p.read_text(encoding="utf-8")
    source = source.replace(
        "import struct\n",
        "import os\nimport struct\n",
        1,
    )
    source = source.replace(
        'TARGET = REPO_ROOT / "tools" / "isaac-ng.unpacked.exe"',
        'TARGET = Path(os.environ.get("ISAAC_PE_PATH", str(REPO_ROOT / "tools" / "isaac-ng.unpacked.exe")))',
    )
    source = source.replace(
        'OUT_DIR = REPO_ROOT / "output" / "recomp" / "host"',
        'OUT_DIR = Path(os.environ.get("ISAAC_OUT_DIR", str(REPO_ROOT / "output" / "recomp" / "host")))',
    )
    source = source.replace(
        'CENSUS_DIR = REPO_ROOT / "output" / "recomp" / "census"',
        'CENSUS_DIR = Path(os.environ.get("ISAAC_CENSUS_DIR", str(REPO_ROOT / "output" / "recomp" / "census")))',
    )
    if "ISAAC_PE_PATH" not in source or "ISAAC_OUT_DIR" not in source:
        raise RuntimeError("Could not safely adapt the temporary host PE reader.")
    p.write_text(source, encoding="utf-8")


def run(label: str, command: list[str], env: dict[str, str], cwd: Path) -> int:
    print(f"\n===== {label} =====", flush=True)
    print(" ".join(command), flush=True)
    result = subprocess.run(command, cwd=cwd, env=env, check=False)
    print(f"[{label}] exit code: {result.returncode}", flush=True)
    return result.returncode


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream", required=True, type=Path,
                        help="local chiikabu/the-browsing-of-isaac checkout")
    parser.add_argument("--input", required=True, type=Path,
                        help="one of the two previously audited J511 executables")
    parser.add_argument("--out", required=True, type=Path,
                        help="directory for J511 analysis outputs")
    parser.add_argument("--python", default=sys.executable,
                        help="Python interpreter with capstone installed")
    parser.add_argument("--functions", type=Path,
                        help="optional J511 functions.jsonl from the Ghidra export; enables J460 lift-patch anchor audit")
    parser.add_argument("--dry-run", action="store_true",
                        help="validate inputs and temporary adaptations without running analysis")
    args = parser.parse_args()

    try:
        upstream = args.upstream.resolve(strict=True)
        input_path = args.input.resolve(strict=True)
        out = args.out.resolve()
        variant, digest = identify(input_path)
        if not (upstream / "scripts/decomp/tools/build-pe-index.py").is_file():
            raise ValueError("Upstream checkout is missing the PE index builder.")
        functions_path = args.functions.resolve(strict=True) if args.functions else None
        if not shutil.which(args.python) and not Path(args.python).is_file():
            raise ValueError(f"Python interpreter not found: {args.python}")

        print(f"J511 variant: {variant}")
        print(f"SHA-256: {digest}")
        print(f"Input size: {input_path.stat().st_size}")
        print(f"Output: {out}")
        print("The upstream checkout and original executable will not be modified.")

        with tempfile.TemporaryDirectory(prefix=f"isaac-j511-{variant.lower()}-") as temp:
            workspace = Path(temp)
            prepare_workspace(upstream, workspace)
            if args.dry_run:
                print("Temporary script adaptations validated; no analysis was run.")
                return 0

            env = os.environ.copy()
            env["ISAAC_PE_PATH"] = str(input_path)
            env["ISAAC_OUT_DIR"] = str(out / "host")
            env["ISAAC_CENSUS_DIR"] = str(out / "census")
            env["PYTHONUNBUFFERED"] = "1"

            index_rc = run(
                "J511 PE index",
                [args.python, str(workspace / "scripts/decomp/tools/build-pe-index.py")],
                env, workspace,
            )
            index_src = workspace / "output" / "decomp" / digest[:12] / "index" / "pe-index.sqlite"
            if index_rc == 0 and index_src.is_file():
                index_dst = out / "decomp" / digest[:12] / "index" / "pe-index.sqlite"
                index_dst.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(index_src, index_dst)
                print(f"J511 PE index saved: {index_dst}")
            elif index_rc == 0:
                print("PE index builder exited successfully but its SQLite output was not found.",
                      file=sys.stderr)
                index_rc = 1

            imports_rc = 1
            if index_rc == 0 and index_dst.is_file():
                imports_rc = run(
                    "J511 import reachability report",
                    [
                        args.python,
                        str(Path(__file__).resolve().with_name("report_j511_imports.py")),
                        "--index", str(index_dst),
                        "--out", str(out / "imports" / "j511-import-report.json"),
                    ],
                    env, workspace,
                )

            lift_metadata_rc = 1
            if imports_rc == 0:
                lift_metadata_rc = run(
                    "J511 conservative lift metadata",
                    [
                        args.python,
                        str(Path(__file__).resolve().with_name("create_j511_lift_inputs.py")),
                        "--report", str(out / "imports" / "j511-import-report.json"),
                        "--upstream", str(upstream),
                        "--out", str(out / "lift-inputs"),
                    ],
                    env, workspace,
                )

            boot_rc = run(
                "J511 boot tables",
                [args.python, str(workspace / "scripts/recomp/host/boot_tables.py")],
                env, workspace,
            )
            mem_rc = run(
                "J511 memory image",
                [args.python, str(workspace / "scripts/recomp/host/memimage.py")],
                env, workspace,
            )

            boot_config_rc = 1
            if boot_rc == 0 and mem_rc == 0 and lift_metadata_rc == 0:
                boot_config_rc = run(
                    "J511 derived boot layout",
                    [
                        args.python,
                        str(Path(__file__).resolve().with_name("generate_j511_boot_config.py")),
                        "--boot-tables", str(out / "host" / "boot-tables.json"),
                        "--memimage", str(out / "host" / "memimage.json"),
                        "--imports", str(out / "lift-inputs" / "imports.json"),
                        "--out", str(out / "host" / "j511_boot_config.h"),
                        "--json-out", str(out / "host" / "j511_boot_config.json"),
                    ],
                    env, workspace,
                )

            patch_audit_rc = None
            if functions_path is not None:
                if index_rc == 0 and index_dst.is_file():
                    patch_audit_rc = run(
                        "J460 lift-patch anchor audit against J511",
                        [
                            args.python,
                            str(Path(__file__).resolve().with_name("audit_j511_lift_patches.py")),
                            "--upstream", str(upstream),
                            "--functions", str(functions_path),
                            "--index", str(index_dst),
                            "--out", str(out / "lift-patch-audit.json"),
                        ],
                        env, workspace,
                    )
                else:
                    patch_audit_rc = 1
                    print("Skipping lift-patch audit: J511 PE index was not generated.", file=sys.stderr)

            host_audit_rc = None
            if functions_path is not None:
                if index_rc == 0 and index_dst.is_file() and mem_rc == 0:
                    host_audit_rc = run(
                        "J460 host address audit against J511",
                        [
                            args.python,
                            str(Path(__file__).resolve().with_name("audit_j511_host_addresses.py")),
                            "--upstream", str(upstream),
                            "--functions", str(functions_path),
                            "--index", str(index_dst),
                            "--memimage", str(out / "host" / "memimage.json"),
                            "--out", str(out / "host-address-audit.json"),
                        ],
                        env, workspace,
                    )
                else:
                    host_audit_rc = 1
                    print("Skipping host address audit: J511 index or memory image is missing.", file=sys.stderr)

            if host_audit_rc == 0:
                host_audit_path = out / "host-address-audit.json"
                host_audit = json.loads(host_audit_path.read_text(encoding="utf-8"))
                host_audit["executableSha256"] = digest
                host_audit["variant"] = variant
                host_audit_path.write_text(
                    json.dumps(host_audit, indent=2) + "\n", encoding="utf-8"
                )

            summary = {
                "variant": variant,
                "sha256": digest,
                "input": str(input_path),
                "returnCodes": {
                    "peIndex": index_rc,
                    "importReport": imports_rc,
                    "liftMetadata": lift_metadata_rc,
                    "bootTables": boot_rc,
                    "memoryImage": mem_rc,
                    "bootConfig": boot_config_rc,
                    "liftPatchAudit": patch_audit_rc,
                    "hostAddressAudit": host_audit_rc,
                },
                "playableRuntime": False,
                "notes": [
                    "PE index is newly generated from this J511 executable.",
                    "Boot-table extraction uses the upstream CRT startup heuristic; inspect its output and checks.",
                    "Import shim classifications are not generated here because upstream J460 address-based verdicts are not safe to reuse.",
                    "J511 boot config derives image, heap, stack, TLS, CRT initializer and IAT layout; a separate isolated host-overlay tool wires these values into initial linker scaffolding.",
                    "If --functions is supplied, J460 lift-patch anchors are compared to J511 instructions/functions; none are approved for automatic application.",
                    "These artifacts do not constitute a playable runtime.",
                ],
            }
            out.mkdir(parents=True, exist_ok=True)
            (out / "j511-static-analysis-summary.json").write_text(
                json.dumps(summary, indent=2) + "\n", encoding="utf-8"
            )
            print("\nSummary:")
            print(json.dumps(summary, indent=2))
            required_codes = [index_rc, imports_rc, lift_metadata_rc, boot_rc, mem_rc, boot_config_rc]
            if patch_audit_rc is not None:
                required_codes.append(patch_audit_rc)
            if host_audit_rc is not None:
                required_codes.append(host_audit_rc)
            return 0 if all(code == 0 for code in required_codes) else 1

    except (OSError, ValueError, RuntimeError) as error:
        print(f"J511 static analysis: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
