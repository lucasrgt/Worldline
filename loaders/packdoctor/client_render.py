"""Headless Mesa EGL scene rendering checks for Beta 1.7.3 ModLoader/ModLoaderMP client packs."""

from hashlib import sha256
import os
from pathlib import Path
import re
import shutil
import subprocess

from checkup import check
import client_trial
from facts import ROOT
from findings import finding
from official_server import HERE, encoded_property
import runtime_trial

RENDER_DRIVER = ROOT / "local/pack-doctor/render-driver"
DEFAULT_SCENES = (
    ROOT / "oracles/rendering/scenes/gui-main-menu.scene",
    ROOT / "oracles/rendering/scenes/pack-blocks-closeup.scene",
    ROOT / "oracles/rendering/scenes/pack-terrain-day.scene",
)


def parse_evidence(path):
    """Parse key value lines from a render-evidence file."""
    data = {}
    for line in Path(path).read_text().splitlines():
        if " " in line:
            k, v = line.split(" ", 1)
            data[k] = v.strip()
    return data


def mod_blocks_scene(block_ids, out_dir):
    """Generate a compact Beta 1.7.3 flat render scene showcasing up to 8 mod blocks."""
    blocks = [int(b) for b in block_ids if 0 < int(b) <= 255][:8]
    if not blocks:
        return None
    lines = [
        "render-scene 1", "name pack-mod-blocks", "world flat", "seed 17320110707",
        "preload 3", "camera 0.5 65.8 -1.5 0.0 20.0", "graphics fancy",
        "ambient-occlusion 1", "render-distance 1", "gui-scale 2", "texture-pack default",
        "time 1500", "weather clear", "partial-ticks 0.0", "ticks 40", "screen none",
        "hide-gui 1", "health 20", "air 300",
        "fill -5 63 1 5 63 7 1 0",
    ]
    for i, bid in enumerate(blocks):
        lines.append(f"block {-3 + (i % 4) * 2} 64 {3 + (i // 4) * 2} {bid} 0")
    scene = Path(out_dir) / "pack-mod-blocks.scene"
    scene.write_text("\n".join(lines) + "\n")
    return scene


def _driver():
    runner_classes = ROOT / ".worldline/render/classes/runner"
    if not (runner_classes / "RenderRunner.class").is_file():
        subprocess.run(["java", "-Xmx1g", str(ROOT / "oracles/rendering/RenderOracle.java"),
                        "--compile-only"], cwd=ROOT, check=True)
    driver_src = [HERE / "PackRenderTrial.java", HERE / "OfficialPackRenderMain.java",
                  HERE / "OfficialPackRenderGame.java", HERE / "OfficialPackRenderReflect.java",
                  HERE / "PackJourneyMain.java", HERE / "RenderHealthFrame.java"]
    key = sha256(b"".join(p.read_bytes() for p in driver_src) + str(runner_classes.stat().st_mtime_ns).encode()).hexdigest()[:16]
    out = RENDER_DRIVER / key
    if not (out / "PackRenderTrial.class").is_file():
        out.mkdir(parents=True, exist_ok=True)
        subprocess.run([
            "javac", "-J-Xmx1g",
            "--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
            "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED",
            "-cp", str(runner_classes), "-d", str(out), str(HERE / "PackRenderTrial.java")
        ], cwd=ROOT, check=True)
    return out, runner_classes


def _resolve_loader_overlays(base):
    pin = client_trial.client_pin(base, "b1.7.3").read_text().splitlines()
    props = dict(l.split("=", 1) for l in pin if "=" in l and not l.startswith("#"))
    if props.get("loader.launch") != "jar-mod":
        return None
    loaders = []
    idx = 1
    while f"loader.{idx}" in props:
        name, sha = props[f"loader.{idx}"].split("@", 1)
        mod_dir = ROOT / "local/mods" / sha
        if not mod_dir.is_dir():
            raise ValueError(f"missing pinned loader {name}@{sha} under local/mods")
        (jar,) = mod_dir.iterdir()
        loaders.append(jar)
        idx += 1
    return list(reversed(loaders))


def _prepare_pack_tree(pack, overlays, out_dir):
    mc_dir = Path(out_dir) / ".minecraft"
    mods_dir = mc_dir / "mods"
    cfg_dir = mc_dir / "config"
    mods_dir.mkdir(parents=True, exist_ok=True)
    cfg_dir.mkdir(parents=True, exist_ok=True)
    for name, entry in sorted(pack.config.items()):
        dest = cfg_dir / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        if "properties" in entry:
            text = "".join(encoded_property(k) + "=" + encoded_property(v) + "\n"
                           for k, v in sorted(entry["properties"].items()))
            dest.write_text(text, encoding="ascii")
        else:
            dest.write_bytes(Path(entry["file"]).read_bytes())
    extra_overlays = []
    for mod in pack.mods:
        if mod.loader:
            continue
        if mod.id in overlays:
            extra_overlays.append(Path(mod.archive))
        else:
            shutil.copy2(mod.archive, mods_dir / Path(mod.archive).name)
    return extra_overlays


def run(pack, base, out_dir, mod_blocks=(), facts=None):
    """Run headless Mesa offscreen render scenes for PACK on BASE; return (findings, checks, scene_results)."""
    out_dir = Path(out_dir).resolve()
    out_dir.mkdir(parents=True, exist_ok=True)
    game = client_trial.game_of(base)
    if game != "b1.7.3":
        return [], [check("client-render", "render", "Offscreen Mesa scene rendering", "runtime", "skipped",
                          f"render harness targets b1.7.3 (pack is {game})")], {}
    loaders = _resolve_loader_overlays(base)
    if loaders is None:
        return [], [check("client-render", "render", "Offscreen Mesa scene rendering", "runtime", "skipped",
                          f"{base} launches through Knot rather than jar-mod overlays")], {}

    facts = facts or {}
    overlays = {m.id for m in pack.mods if any(u.get("overrides") for u in facts.get(m.id, []))}
    mod_overlays = _prepare_pack_tree(pack, overlays, out_dir)
    all_overlays = list(reversed(mod_overlays)) + loaders
    props = [f"overlays.count={len(all_overlays)}"] + [f"overlay.{i}={encoded_property(str(p))}"
                                                        for i, p in enumerate(all_overlays)]
    props_path = out_dir / "pack.properties"
    props_path.write_text("\n".join(props) + "\n", encoding="ascii")

    scenes = list(DEFAULT_SCENES)
    custom = mod_blocks_scene(mod_blocks, out_dir)
    if custom is not None:
        scenes.append(custom)

    tools, runner_classes = _driver()
    proc = subprocess.run(
        ["java", "-Xmx1g",
         "--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED",
         "--add-exports", "java.base/jdk.internal.org.objectweb.asm.tree=ALL-UNNAMED",
         "-cp", os.pathsep.join(map(str, (tools, runner_classes))),
         "PackRenderTrial", str(out_dir), str(props_path), *map(str, scenes)],
        cwd=ROOT, capture_output=True, text=True, timeout=1200)
    log_text = (out_dir / "render.log").read_text(errors="replace") if (out_dir / "render.log").is_file() else ""
    results, findings = {}, []
    for scene in scenes:
        name = scene.stem
        ev_file = out_dir / f"{name}.evidence"
        if not ev_file.is_file() or proc.returncode != 0:
            tail = (log_text or proc.stderr or proc.stdout).splitlines()[-15:]
            findings.append(finding(
                "runtime.client-render", "render", "broken", pack.name,
                f"headless render failed on scene {name} (exit {proc.returncode})",
                root=f"client-render:{name}", kind="runtime",
                evidence=tail or ["no .evidence file generated"],
                repro={"steps": [f"Run pack-doctor check --client-runtime --render on {pack.name}."]},
                fix="Inspect render.log for client mod GL/texture or ModLoader initialization errors."))
            continue
        ev = parse_evidence(ev_file)
        results[name] = ev
        non_black = int(ev.get("non_black_pixels", "0"))
        no_win = ev.get("no_window", "")
        if non_black <= 0 or "awt_headless=1" not in no_win or "display_created=0" not in no_win:
            findings.append(finding(
                "runtime.client-render", "render", "broken", pack.name,
                f"invalid offscreen frame for {name}: non_black_pixels={non_black}",
                root=f"client-render-blank:{name}", kind="runtime",
                evidence=[f"no_window={no_win}", f"rgba_sha256={ev.get('rgba_sha256', '-')}"],
                fix="Verify block/GUI textures and Mesa offscreen framebuffer rendering."))
    detail = f"{len(results)}/{len(scenes)} scenes rendered cleanly (Mesa offscreen EGL)"
    return findings, [check("client-render", "render", "Offscreen Mesa scene rendering", "runtime",
                            "ran" if results else "failed", detail)], results
