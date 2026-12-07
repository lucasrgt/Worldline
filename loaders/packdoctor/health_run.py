"""`doctor health`: the render health check. On a jar-mod client base it flies N frames of the camera journey on
headless Mesa with the probe agent (phase brackets, or with --deep also the mod hook sites) and the journey
driver's per-frame probe; --prove adds a run with every probe off whose frame hashes must match. --attach DIR
prints the JVM options that put the probe into any other client launch (a launcher, the lazuli-loader), and
--read DIR judges what such a run wrote. --self-test runs the synthetic leaking, erroring and throwing renderer
on Mesa."""

import os
from pathlib import Path
import subprocess
from types import SimpleNamespace
import zipfile

from facts import ROOT
import health_verdict
import render_health

OFFICIAL = ROOT / "local/artifacts/minecraft-b1.7.3-client.jar"
FIXTURES = Path(__file__).resolve().parent / "fixtures/renderhealth"
RENDER = ROOT / ".worldline/render"
FAKE_TABLE = {"world": [("HealthFrame", "world", "()V")], "gui": [("HealthFrame", "gui", "(I)V")]}
FAKE_ROOTS = [("HealthFrame", "render", "(I)V")]


def twin_java():
    """The game JVM the Mesa journey runs on (WORLDLINE_TWIN_JAVA or WORLDLINE_GAME_JAVA, else the harness's)."""
    raw = os.environ.get("WORLDLINE_TWIN_JAVA") or os.environ.get("WORLDLINE_GAME_JAVA")
    if not raw:
        return "java"
    return str(Path(raw) / "bin/java") if Path(raw).is_dir() else raw


def harness_classes():
    """The Mesa harness's own default-package classes (clock, random, scene driver): deep mode leaves calls into
    them alone, they are not mod hooks."""
    dirs = [RENDER / "classes/official", RENDER / "classes/gl", ROOT / ".worldline/pack-render-driver"]
    return sorted({p.stem.split("$")[0] for d in dirs if d.is_dir() for p in d.glob("*.class")})


def sample(poses_text, frames):
    """FRAMES poses spread evenly over the journey, so every journey phase is drawn."""
    lines = poses_text.splitlines()
    poses = [line for line in lines if line.startswith("pose ")]
    if frames <= 0 or frames >= len(poses):
        return poses_text
    keep = {int(i * len(poses) / frames) for i in range(frames)}
    head = [line for line in lines if not line.startswith("pose ")]
    return "\n".join(head + [p for i, p in enumerate(poses) if i in keep]) + "\n"


def judged(directory, table):
    """The judged runs a directory holds: the agent's records, then the journey driver's per-frame probe;
    official classes carry their Feather names when the mappings are installed."""
    import names
    classes = names.table("client")[1]
    out = []
    for name, label in (("health.txt", "Probe agent"), ("journey.health", "Frame probe")):
        path = Path(directory) / name
        if path.is_file():
            parsed = render_health.parse(path.read_text())
            out.append({**health_verdict.judge(parsed, table, classes), "label": label})
    if not out:
        raise RuntimeError(f"no render health records in {directory}")
    return out


def frame_lines(trace):
    path = Path(trace)
    return [line for line in path.read_text().splitlines() if line.startswith("frame ")] if path.is_file() else []


def proof_of(probed, plain):
    """Whether two runs drew the same frames (lines `frame N ... HASH`)."""
    a, b = frame_lines(probed), frame_lines(plain)
    diff = next((f"{x} | {y}" for x, y in zip(a, b) if x != y), None if len(a) == len(b) else "frame count")
    return {"frames": len(a), "identical": bool(a) and diff is None, "firstDifference": diff}


def mesa(args, directory, pack):
    import journey
    import journey_render
    focus = tuple(float(v) for v in args.focus.split()) if args.focus else journey.RENDER_FOCUS
    scene = Path(args.scene).read_text() if args.scene else journey.scene(focus)
    poses = sample(journey.render_poses(focus), args.frames)
    mode = "deep" if args.deep else "phase"

    def probe(run_dir):
        return render_health.options(run_dir, twin_java(), deep=args.deep, base=[OFFICIAL], skip=harness_classes(),
                                     skip_sources=[str(ROOT / ".worldline") + os.sep]) + \
            [f"-Dworldline.render.health={mode}"]

    trial = journey_render.run(pack, pack.base, directory / "probe", scene, poses, options=probe)
    if trial.returncode != 0:
        raise RuntimeError(f"the probe run failed; see {trial.directory / 'render.log'}")
    proof = None
    if args.prove:
        plain = journey_render.run(pack, pack.base, directory / "plain", scene, poses,
                                   options=lambda _: ["-Dworldline.render.health=off"])
        proof = proof_of(trial.trace, plain.trace)
    return trial.directory, proof


def self_test(directory):
    """The synthetic renderer on Mesa, once with every probe off and once deep: [(check, passed)] and the run."""
    native, bridge, gl = RENDER / "native/libworldline_render_gl.so", RENDER / "classes/bridge", RENDER / "classes/gl"
    if not (native.is_file() and (gl / "org/lwjgl/opengl/GL11.class").is_file()):
        raise RuntimeError("the Mesa GL bridge is not built: run `worldline doctor check --render` once")
    classes = directory / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    cp = os.pathsep.join(map(str, (classes, bridge, gl)))
    subprocess.run(["javac", "-J-Xmx1g", "-nowarn", "-cp", cp, "-d", str(classes), str(FIXTURES / "HealthFrame.java"),
                    str(FIXTURES / "mesa/HealthMesaMain.java")], check=True, capture_output=True)
    base = directory / "base.jar"
    with zipfile.ZipFile(base, "w") as jar:
        jar.write(classes / "HealthFrame.class", "HealthFrame.class")
    env = {k: v for k, v in os.environ.items() if k not in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY")}
    env.update(LIBGL_ALWAYS_SOFTWARE="1", GALLIUM_DRIVER="llvmpipe", LP_NUM_THREADS="1", EGL_LOG_LEVEL="fatal")
    run = lambda options: subprocess.run(["java", "-Xmx256m", *options, "-cp", cp, "HealthMesaMain", str(native)],
                                         capture_output=True, text=True, env=env, check=True).stdout
    plain = run([])
    probed = run(render_health.options(directory, deep=True, base=[base], skip=["HealthMesaMain"],
                                       table=FAKE_TABLE, roots=FAKE_ROOTS))
    health = health_verdict.judge(render_health.parse((directory / "health.txt").read_text()))
    return expectations(health, plain == probed), health


def expectations(health, same_output):
    """The self-test's checks of one deep run of HealthFrame."""
    first = health["firstSite"] or {}
    names = {(e["where"], e["name"]) for e in health["errors"]}
    thrown = {(t["where"], t["type"]) for t in health["throws"]}
    return [
        ("frames drawn the same with the probe on and off", same_output),
        ("leaking: modelview grows one per frame from frame 0",
         any(l["stack"] == "modelview" and l["firstFrame"] == 0 and l["ratePerFrame"] == 1 for l in health["leaks"])),
        ("leaking: the exception in frame 5 left a projection push",
         any(l["stack"] == "projection" and l["firstFrame"] == 5 for l in health["leaks"])),
        ("first uneven hook: LeakyHud.draw",
         first.get("where") == "method LeakyHud.draw()V" and first.get("frame") == 0),
        ("erroring: GL_INVALID_ENUM in the BadEnum hook", ("call HealthFrame.gui -> BadEnum.draw",
                                                          "GL_INVALID_ENUM") in names),
        ("erroring: GL_STACK_OVERFLOW once the stack is full", any(e["name"] == "GL_STACK_OVERFLOW"
                                                                  for e in health["errors"])),
        ("throwing: the escaped IllegalStateException", ("escaped", "java.lang.IllegalStateException") in thrown),
        ("throwing: the caught NullPointerException", ("caught", "java.lang.NullPointerException") in thrown),
        ("verdicts", health["verdicts"] == ["leaking", "erroring", "throwing"]),
    ]


def report(directory, runs, name, base, proof=None):
    import profile_report
    import report_page
    data = profile_report.minimal(SimpleNamespace(name=name, b=name, base=base))
    data.update({"health": {"runs": runs, "proof": proof}})
    return report_page.write(Path(directory), data)


def main(args, out_dir):
    if args.attach:
        directory = Path(args.attach).resolve()
        directory.mkdir(parents=True, exist_ok=True)
        print("\n".join(render_health.options(directory, args.java or twin_java(), deep=args.deep,
                                              base=[args.base_jar or OFFICIAL], skip=args.skip, limit=args.limit)))
        return 0
    if args.self_test:
        directory = out_dir(args, "health", "self-test")
        checks, health = self_test(directory)
        for check, passed in checks:
            print(f"{'pass' if passed else 'FAIL'}  {check}")
        print(report(directory, [dict(health, label="Synthetic renderer, deep")], "self-test", "-"))
        return 0 if all(p for _, p in checks) else 1
    if args.read:
        directory = Path(args.read).resolve()
        table = {}
        for folder in args.mods:  # the first folder that holds a class names its mod
            table = dict(health_verdict.owners_from_folder(folder), **table)
        runs, proof, base = judged(directory, table), None, args.base or "-"
        name = args.name or directory.name
    else:
        if not args.target:
            raise ValueError("health needs a TARGET, --attach DIR, --read DIR or --self-test")
        import lab_run
        import profiling
        from pack_input import load_pack
        pack = load_pack(args.target, args.base)
        directory = out_dir(args, "health", Path(args.target).stem)
        run_dir, proof = mesa(args, directory, pack)
        runs = judged(run_dir, profiling.owners(lab_run.owner_rows(pack)))
        name, base = pack.name, pack.base
    for run in runs:
        print(f"[{run['label']}]")
        print("\n".join(health_verdict.lines(run)))
    if proof:
        print(f"pixel proof: {'identical' if proof['identical'] else 'changed'} over {proof['frames']} frames")
    print(report(directory, runs, name, base, proof))
    clean = all(r["verdicts"] == ["clean"] for r in runs)
    return 0 if clean and (proof is None or proof["identical"]) else 1
