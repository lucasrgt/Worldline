"""Unit tests for the 15-domain Sensitivity Atlas catalog, rejection matchers, and opt-in projections."""
from collections import Counter
import hashlib
from pathlib import Path
import re
import sys
import tempfile
import unittest

sys.path.insert(0, str(Path(__file__).resolve().parent))
import atlas_catalog
import atlas_lazuli
import atlas_probes
import atlas_rejections
import run
import save_rejection


class AtlasCatalogTests(unittest.TestCase):
    def test_every_domain_has_at_least_eight_defects(self):
        items = run.atlas_items()
        counts = Counter((game, domain) for _, game, domain, _ in items)
        expected_domains = {
            ("b1.7.3", "lockstep"),
            ("1.2.5", "lockstep"),
            ("b1.7.3", "lighting"),
            ("b1.7.3", "clientstep"),
            ("1.2.5", "clientstep"),
            ("b1.7.3", "wire"),
            ("1.2.5", "wire"),
            ("b1.7.3", "saves"),
            ("1.2.5", "saves"),
            ("b1.7.3", "terrain"),
            ("1.2.5", "terrain"),
            ("b1.7.3", "render"),
            ("b1.7.3", "protocol"),
            ("1.2.5", "protocol"),
            ("b1.7.3", "census"),
        }
        self.assertEqual(set(counts), expected_domains)
        for pair, total in counts.items():
            self.assertGreaterEqual(total, 8, f"{pair} has only {total} defects")
        self.assertEqual(len(items), len(set(items)), "duplicate atlas item")

    def test_every_extra_mutant_is_registered_in_java_agent(self):
        agent_dir = Path(__file__).resolve().parent / "agent"
        text = (agent_dir / "AtlasCatalogA.java").read_text() + (agent_dir / "AtlasCatalogB.java").read_text()
        registered = set(re.findall(r'add(?:LightTick)?\(map,\s*"([a-z0-9-]+)"', text))
        self.assertEqual(set(atlas_catalog.ATLAS_EXTRA), registered)

    def test_agent_sources_exist(self):
        names = {source.name for source in run.agent_sources()}
        self.assertIn("AtlasAgent.java", names)
        self.assertIn("AtlasCatalogC.java", names)

    def test_optimizer_defects_match_the_java_agent_and_the_table(self):
        java = (Path(run.__file__).parent / "agent" / "AtlasCatalogC.java").read_text()
        core = re.search(r'CORE = "([^"]*)"', java).group(1)
        rows = {}
        for prefix, body in re.findall(r'\{"([\w-]+)", "[\d.b]+", "\w+", (.*?)\}', java, re.S):
            words = " ".join(core if part == "CORE" else part.strip('"')
                             for part in re.findall(r'"[^"]*"|CORE', body))
            rows.update({f"{prefix}-lz-{family}": prefix for family in words.split()})
        python = {name for name in atlas_lazuli.LAZULI if "-lz-" in name}
        self.assertEqual(python, set(rows))
        table = (Path(run.__file__).parent / "atlas-sweep.tsv").read_text().splitlines()[1:]
        self.assertEqual(python, {row.split("\t")[2] for row in table if "-lz-" in row.split("\t")[2]})

    def test_required_defect_classes_present(self):
        classes = {entry[3] for entry in atlas_catalog.ATLAS_EXTRA.values()}
        for required in (
            "rng-draw", "off-by-one-tick", "swapped-field", "dropped-packet-field",
            "nbt-key-order", "nbt-tag", "chunk-decoration-order", "light-order", "sound-delay",
        ):
            self.assertIn(required, classes)

    def test_strip_tiles_projection(self):
        orig = b"lockstep-script 2\nseed 1\n"
        overlay = b"lockstep-script 2\nobserve-tiles 1\nseed 1\n"
        orig_sha = hashlib.sha256(orig).hexdigest()
        overlay_sha = hashlib.sha256(overlay).hexdigest()
        expected = f"lockstep-trace 2\nscript {orig_sha}\nt 1 time=1\nend 4\n".encode()
        observed = (
            f"lockstep-trace 2\nscript {overlay_sha}\nt 1 time=1\n"
            f"te 0 64 0 Furnace deadbeef01234567\nte- 0 64 0\nend 6\n"
        ).encode()
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp) / "official"
            path.write_bytes(observed)
            sha, removed = atlas_probes.strip_tiles_projection(path, orig_sha, overlay_sha)
        self.assertEqual(removed, 2)
        self.assertEqual(sha, hashlib.sha256(expected).hexdigest())

    def test_strip_terrain_entities(self):
        plain = (
            b"terrain-trace 2\n"
            b"0 0 sections=00ff blocks=aa populated=1\n"
            b"0 1 sections=00ff blocks=bb populated=1\n"
            b"end 2\n"
        )
        with_ents = (
            b"terrain-trace 2\n"
            b"0 0 sections=00ff blocks=aa populated=1 entities=0\n"
            b"0 1 sections=00ff blocks=bb populated=1 entities=3/0123456789abcdef\n"
            b"end 2\n"
        )
        sha, count = atlas_probes.strip_terrain_entities(with_ents)
        self.assertEqual(count, 2)
        self.assertEqual(sha, hashlib.sha256(plain).hexdigest())

    def test_rejection_matchers(self):
        with tempfile.TemporaryDirectory() as tmp:
            folder = Path(tmp)
            cand = folder / "candidate"
            cand.mkdir()
            (cand / "observation.log").write_text(
                "Exception in thread \"main\" java.lang.IllegalArgumentException: rejoin needs the pause menu\n"
                "\tat net.minecraft.src.ClientstepScript.require(ClientstepScript.java:133)\n"
            )
            first, ev = atlas_rejections.clientstep(folder)
            self.assertEqual(ev["kind"], "clientstep-script-assertion")
            self.assertIn("rejoin", first["candidate"])

            (folder / "runner.log").write_text("census sensitivity failed: fuel burn mismatch\n")
            first, ev = atlas_rejections.census(folder)
            self.assertEqual(ev["kind"], "census-assertion")

            (folder / "runner.log").write_text("protocol29 runner failed: p29 frame failed\n")
            first, ev = atlas_rejections.protocol_125(folder, "p29-server-list-ping")
            self.assertEqual(ev["kind"], "protocol-125-rejection")

            (folder / "runner.log").write_text(
                "WORLDLINE_EXTERNAL_CONFORMANCE=m115-lever-activation\tFAIL\tlever off-state drift\n"
            )
            first, ev = atlas_rejections.protocol_b173(folder, "m115-lever-activation")
            self.assertEqual(ev["kind"], "protocol-b173-rejection")

            log = cand / "observation.log"
            log.write_text(
                'Exception in thread "main" java.lang.reflect.InvocationTargetException\n'
                "Caused by: java.lang.IllegalStateException: unloaded chest item lost\n"
                "\tat Saves125Cases.require(Saves125Cases.java:199)\n"
                "\tat Saves125WorldCases.chunkUnloadSaveReload(Saves125WorldCases.java:68)\n"
                "\tat SavesCases.execute(SavesCases.java:39)\n"
            )
            (folder / "runner.log").write_text(
                f"saves oracle failed: save twin failed (exit 1, log {log.resolve()}):\n"
            )
            first, ev = save_rejection.find(folder)
            self.assertEqual(ev["kind"], "case-assertion")


if __name__ == "__main__":
    unittest.main()
