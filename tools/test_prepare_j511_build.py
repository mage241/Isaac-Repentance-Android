#!/usr/bin/env python3
"""Unit tests for the isolated J511 host overlay transformations."""
from __future__ import annotations

import importlib.util
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parent / "prepare_j511_build.py"
SPEC = importlib.util.spec_from_file_location("prepare_j511_build", SCRIPT)
MODULE = importlib.util.module_from_spec(SPEC)
assert SPEC and SPEC.loader
SPEC.loader.exec_module(MODULE)


class J511OverlayTests(unittest.TestCase):
    def test_host_address_audit_blocks_unreviewed_j460_literals(self):
        digest = "a" * 64
        host_digest = "c" * 64
        report = {
            "executableSha256": digest,
            "hostSourceSha256": host_digest,
            "occurrences": [
                {"classification": "inside-j511-function"},
                {"classification": "outside-j511-image-or-unmapped"},
            ],
        }
        with self.assertRaisesRegex(ValueError, "Refusing to link"):
            MODULE.validate_host_address_audit(report, digest, host_digest)
        self.assertEqual(
            MODULE.validate_host_address_audit(report, digest, host_digest, True), 2
        )
        self.assertEqual(
            MODULE.validate_host_address_audit(
                {
                    "executableSha256": digest,
                    "hostSourceSha256": host_digest,
                    "occurrences": [],
                },
                digest,
                host_digest,
            ),
            0,
        )
        with self.assertRaisesRegex(ValueError, "does not match the selected executable"):
            MODULE.validate_host_address_audit(report, "b" * 64, host_digest)
        with self.assertRaisesRegex(ValueError, "upstream host sources"):
            MODULE.validate_host_address_audit(report, digest, "d" * 64)


    def test_host_source_fingerprint_changes_when_host_code_changes(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            source = root / "src"
            source.mkdir()
            first = source / "boot.c"
            first.write_text("int boot(void) { return 1; }", encoding="utf-8")
            digest_a = MODULE.hash_host_sources(source)
            nested = source / "nested"
            nested.mkdir()
            (nested / "host.h").write_text("#define VALUE 1", encoding="utf-8")
            digest_b = MODULE.hash_host_sources(source)
            self.assertNotEqual(digest_a, digest_b)
            first.write_text("int boot(void) { return 2; }", encoding="utf-8")
            self.assertNotEqual(digest_b, MODULE.hash_host_sources(source))

    def test_staging_directory_must_be_outside_upstream_checkout(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            upstream = root / "upstream"
            upstream.mkdir()
            safe_out = root / "android-build" / "j511"
            self.assertEqual(
                MODULE.validate_staging_paths(upstream, safe_out),
                safe_out / "host-overlay",
            )
            with self.assertRaisesRegex(ValueError, "outside the upstream checkout"):
                MODULE.validate_staging_paths(upstream, upstream / "output")
            with self.assertRaisesRegex(ValueError, "filesystem root"):
                MODULE.validate_staging_paths(upstream, Path(upstream.anchor))

    def test_staging_overlay_symlink_is_not_replaced(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            upstream = root / "upstream"
            upstream.mkdir()
            out = root / "staging"
            out.mkdir()
            (out / "host-overlay").symlink_to(root, target_is_directory=True)
            with self.assertRaisesRegex(ValueError, "symlink"):
                MODULE.validate_staging_paths(upstream, out)

    def test_header_selects_generated_j511_layout_and_poison_legacy_only_macros(self):
        original = (
            "before\n"
            "#define ISAAC_IMAGE_BASE 0x00400000u\n"
            "#define ISAAC_TLS_BLOCK_SIZE 0x400u\n"
            "#define ISAAC_HOST_BASE_VA 0x1c000000u\n"
            "after\n"
        )
        result = MODULE.patch_host_header_text(original)
        self.assertIn('#if defined(ISAAC_J511_BUILD)', result)
        self.assertIn('#include "j511_boot_config.h"', result)
        self.assertIn("#define ISAAC_TEXT_VA J511_LAYOUT_MACRO_NOT_DERIVED", result)
        self.assertIn("#else\n#define ISAAC_IMAGE_BASE 0x00400000u", result)
        self.assertIn("#endif /* ISAAC_J511_BUILD */", result)
        self.assertTrue(result.endswith("after\n"))

    def test_host_boot_no_longer_overrides_generated_tls_template(self):
        source = (
            "/* .tls raw-data template: 17 bytes at 0x00bb3318 (zero-fill, see boot log). */\n"
            "#define ISAAC_TLS_TEMPLATE_VA  0x00bb3318u\n"
            "#define ISAAC_TLS_TEMPLATE_SIZE 17u\n"
            "void boot(void) {}\n"
        )
        result = MODULE.patch_host_boot_text(source)
        self.assertNotIn("0x00bb3318u", result)
        self.assertNotIn("#define ISAAC_TLS_TEMPLATE_SIZE", result)
        self.assertIn("J511 PE TLS directory", result)

    def test_pe_helper_writes_to_j511_private_output(self):
        source = (
            "REPO_ROOT = Path(__file__).resolve().parents[3]\n"
            'OUT_DIR = REPO_ROOT / "output" / "recomp" / "host"\n'
            'CENSUS_DIR = REPO_ROOT / "output" / "recomp" / "census"\n'
        )
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            result = MODULE.patch_pe_text(source, root)
            self.assertIn(f"REPO_ROOT = Path({str(root)!r})", result)
            self.assertIn('"output" / "j511" / "host-build"', result)
            self.assertIn('"output" / "j511" / "census"', result)

    def test_build_script_is_isolated_and_disables_j460_lift_patches(self):
        source = (
            'HERE = Path(__file__).resolve().parent\n'
            'HOST = HERE.parent / "host"\n'
            'REPO_ROOT = HERE.parents[2]\n'
            'OUT_LIFT = REPO_ROOT / "output" / "recomp" / "lift"\n'
            'OUT_HOST = REPO_ROOT / "output" / "recomp" / "host"\n'
            'BOOT_OUT = OUT_LIFT / "boot"\n'
            'HOST_CFLAGS = [\n'
            '    "-O1", "-std=gnu11", "-Wall", "-Wextra", "-Wno-unused-parameter",\n'
            ']\n'
            'LIFT_CFLAGS = ["-O2", "-w", "-DRECOMP_MEM_CHECK=1"]\n'
        )
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            upstream = root / "upstream"
            overlay = root / "overlay"
            result = MODULE.make_build_script(source, upstream, overlay)
            self.assertIn(f'HERE = Path({str(upstream / "scripts/recomp/lift")!r})', result)
            self.assertIn(f'HOST = Path({str(overlay)!r})', result)
            self.assertIn('"output" / "j511" / "lift"', result)
            self.assertIn('"output" / "j511" / "host-build"', result)
            self.assertIn("-DISAAC_J511_BUILD=1", result)


if __name__ == "__main__":
    unittest.main()
