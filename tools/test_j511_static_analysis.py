"""Unit tests for the isolated J511 static-analysis staging helper."""
from __future__ import annotations

import importlib.util
import tempfile
import unittest
from pathlib import Path

MODULE_PATH = Path(__file__).with_name("run_j511_static_analysis.py")
SPEC = importlib.util.spec_from_file_location("j511_static_analysis", MODULE_PATH)
MODULE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(MODULE)


class J511StaticAnalysisTests(unittest.TestCase):
    def test_unknown_executable_fingerprint_is_rejected(self):
        with tempfile.TemporaryDirectory() as temp:
            exe = Path(temp) / "unknown.exe"
            exe.write_bytes(b"not a supported executable")
            with self.assertRaisesRegex(ValueError, "does not match either audited J511"):
                MODULE.identify(exe)

    def test_workspace_adapts_only_copied_pe_readers(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            upstream = root / "upstream"
            workspace = root / "workspace"

            decomp = upstream / "scripts/decomp/tools"
            host = upstream / "scripts/recomp/host"
            decomp.mkdir(parents=True)
            host.mkdir(parents=True)

            (decomp / "pe.py").write_text(
                'import struct\n'
                'REPO_ROOT = Path(__file__).resolve().parents[3]\n'
                'PE_PATH = REPO_ROOT / "tools" / "isaac-ng.unpacked.exe"\n'
                'def __init__(self, path: Path = PE_PATH, verify_hash: bool = True):\n',
                encoding="utf-8",
            )
            (decomp / "build-pe-index.py").write_text("# fixture\n", encoding="utf-8")
            (host / "pe.py").write_text(
                'import struct\n'
                'REPO_ROOT = Path(__file__).resolve().parents[3]\n'
                'TARGET = REPO_ROOT / "tools" / "isaac-ng.unpacked.exe"\n'
                'OUT_DIR = REPO_ROOT / "output" / "recomp" / "host"\n'
                'CENSUS_DIR = REPO_ROOT / "output" / "recomp" / "census"\n',
                encoding="utf-8",
            )
            (host / "boot_tables.py").write_text("# fixture\n", encoding="utf-8")
            (host / "memimage.py").write_text("# fixture\n", encoding="utf-8")

            original_decomp = (decomp / "pe.py").read_text(encoding="utf-8")
            original_host = (host / "pe.py").read_text(encoding="utf-8")

            MODULE.prepare_workspace(upstream, workspace)

            staged_decomp = (workspace / "scripts/decomp/tools/pe.py").read_text(encoding="utf-8")
            staged_host = (workspace / "scripts/recomp/host/pe.py").read_text(encoding="utf-8")
            self.assertIn("ISAAC_PE_PATH", staged_decomp)
            self.assertIn("verify_hash: bool = False", staged_decomp)
            self.assertIn("ISAAC_PE_PATH", staged_host)
            self.assertIn("ISAAC_OUT_DIR", staged_host)
            self.assertIn("ISAAC_CENSUS_DIR", staged_host)
            self.assertEqual(original_decomp, (decomp / "pe.py").read_text(encoding="utf-8"))
            self.assertEqual(original_host, (host / "pe.py").read_text(encoding="utf-8"))


if __name__ == "__main__":
    unittest.main()
