"""Unit tests for ClientLockstep client runtime scripts, agreement, render scene generation, and evidence."""

import argparse
from pathlib import Path
import tempfile
import unittest

import client_render
import client_runtime
import client_trial
import pack_doctor
from runtime_trial import Trial
import scripts


class ClientRuntimeUnitTests(unittest.TestCase):
    def test_client_header_and_smoke_script_generation(self):
        head = client_trial.header("modloadermp+probe", 30, "b1.7.3")
        text = "\n".join(head)
        self.assertIn("client-script 2", text)
        self.assertIn("render frames", text)
        self.assertIn("ticks 30", text)

        rows = scripts.registry([
            "r block 1 minecraft:stone uu",
            "r block 213 pd-cli:cliBlock CliBlock",
            "r item 12020 pd-cli:cliItem CliItem",
            "r entity 112 pd-cli:CliWalker CliWalker",
        ])
        smoke = client_runtime.smoke_script("modloadermp+probe", rows, ["pd-cli"], 25, "b1.7.3")
        self.assertIn("@ 0 set -3 24 1 pd-cli:cliBlock 0", smoke)
        self.assertIn("@ 0 give 0 pd-cli:cliItem 1 0", smoke)
        self.assertIn("@ 0 spawn pd-cli:CliWalker -2 24 -2", smoke)
        self.assertIn("ticks 25", smoke)

    def test_live_client_vs_server_agreement_detects_id_mismatch(self):
        srv = scripts.registry(["r block 213 pd-mod:block MyBlock", "r tile - pd-mod:TE MyTE"])
        cli = scripts.registry(["r block 219 pd-mod:block MyBlock", "r tile - pd-mod:TE2 MyTE"])
        findings = client_runtime._agreement(srv, cli)
        self.assertEqual(len(findings), 1)
        self.assertEqual(findings[0]["check"], "runtime.client-agreement")
        self.assertIn("213 on server and 219 on client", findings[0]["title"])

    def test_client_booted_predicate(self):
        with tempfile.TemporaryDirectory() as tmp:
            d = Path(tmp)
            t = d / "a.trace"
            l = d / "a.trace.log"
            t.write_text("r block 1 minecraft:stone uu\nt 3\n")
            l.write_text("ok\n")
            self.assertTrue(client_runtime._client_booted(Trial(d, t, l, 0, 1.0, 200.0), 4))
            self.assertFalse(client_runtime._client_booted(Trial(d, t, l, 1, 1.0, 200.0), 4))
            self.assertFalse(client_runtime._client_booted(Trial(d, t, l, 0, 1.0, 200.0), 10))

    def test_render_mod_blocks_scene_and_evidence_parsing(self):
        with tempfile.TemporaryDirectory() as tmp:
            d = Path(tmp)
            scene = client_render.mod_blocks_scene([210, 213, 400], d)
            self.assertIsNotNone(scene)
            content = scene.read_text()
            self.assertIn("block -3 64 3 210 0", content)
            self.assertIn("block -1 64 3 213 0", content)
            self.assertNotIn("400 0", content)
            ev_path = d / "gui-main-menu.evidence"
            ev_path.write_text(
                "render-evidence 1\nscene gui-main-menu\n"
                "no_window display_created=0 env_display=unset env_wayland=unset awt_headless=1 x11_wayland_sockets=0\n"
                "egl_platform EGL_PLATFORM_SURFACELESS_MESA\nnon_black_pixels 123456\n"
            )
            ev = client_render.parse_evidence(ev_path)
            self.assertEqual(ev["non_black_pixels"], "123456")
            self.assertIn("SURFACELESS_MESA", ev["egl_platform"])
            self.assertIn("awt_headless=1", ev["no_window"])

    def test_cli_accepts_client_runtime_render_and_matrix_flags(self):
        args = pack_doctor.parser().parse_args(
            ["check", "p.json", "--base", "modloadermp+probe", "--runtime",
             "--matrix", "--client-runtime", "--client-base", "modloadermp+probe", "--render"]
        )
        self.assertTrue((args.runtime, args.matrix, args.client_runtime, args.render))
        self.assertEqual(args.client_base, "modloadermp+probe")


if __name__ == "__main__":
    unittest.main()
