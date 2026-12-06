"""Run a single client pack variant via ClientLockstep (PackClientTrial.java) in a private directory."""

import os
from pathlib import Path
import re
import shutil
import subprocess
import time

from facts import ROOT
from official_server import HERE, encoded_property
from pack_input import pin_lines
from pack_model import file_hash
import runtime_trial

CLIENT_DRIVER = ROOT / "local/pack-doctor/client-driver"


def game_of(base):
    if (ROOT / "evidence/b1.7.3" / base / "client-simulation/PIN").is_file():
        return "b1.7.3"
    if (ROOT / "evidence/1.2.5" / base / "client-simulation/PIN").is_file():
        return "1.2.5"
    if (ROOT / "local/evidence/b1.7.3" / base / "client-simulation/PIN").is_file():
        return "b1.7.3"
    if (ROOT / "local/evidence/1.2.5" / base / "client-simulation/PIN").is_file():
        return "1.2.5"
    raise ValueError(f"no client-simulation PIN for variant {base}")


def client_pin(base, game=None):
    game = game or game_of(base)
    for prefix in ("evidence", "local/evidence"):
        path = ROOT / prefix / game / base / "client-simulation/PIN"
        if path.is_file():
            return path
    raise ValueError(f"missing client-simulation PIN for {game}/{base}")


def header(base, ticks, game=None):
    """Header of the base variant's frozen client-simulation script (with render frames enabled)."""
    game = game or game_of(base)
    found = sorted((ROOT / "evidence" / game).glob(f"{base}*/client-simulation/*.script"),
                   key=lambda path: (path.parts[-3] != base, str(path)))
    if not found:
        found = sorted((ROOT / "evidence" / game).glob("*/client-simulation/*.script"))
    if not found:
        raise ValueError(f"no client-simulation script for {game}/{base}")
    lines = found[0].read_text().splitlines()
    keep = [l for l in lines if l and not l.startswith(("@", "#", "ticks ", "mod ", "digest-every "))]
    if not any(l == "render frames" for l in keep):
        keep.append("render frames")
    return keep + [f"digest-every {max(10, ticks)}", f"ticks {ticks}"]


def driver():
    """Compile ClientLockstep runner (if needed) and PackClientTrial once per source hash."""
    runner_classes = ROOT / ".worldline/clientstep/runner"
    if not (runner_classes / "ClientstepRunner.class").is_file():
        subprocess.run(["java", "-Xmx1g", str(ROOT / "oracles/client-simulation/ClientLockstep.java"),
                        "--compile-only"], cwd=ROOT, check=True)
    source = HERE / "PackClientTrial.java"
    from hashlib import sha256
    key = sha256(source.read_bytes() + str(runner_classes.stat().st_mtime_ns).encode()).hexdigest()[:16]
    out = CLIENT_DRIVER / key
    if not (out / "PackClientTrial.class").is_file():
        out.mkdir(parents=True, exist_ok=True)
        subprocess.run(["javac", "-J-Xmx1g", "-cp", str(runner_classes), "-d", str(out), str(source)],
                       cwd=ROOT, check=True)
    return out, runner_classes


def run(base, pack, directory, script, timeout=1800, options=None):
    """Run client lockstep SCRIPT for PACK on client variant BASE; return runtime_trial.Trial. OPTIONS(directory)
    gives extra game JVM options (the optimization lab's phase clock and JFR), written to jvm.options."""
    game = game_of(base)
    directory = Path(directory).resolve()
    directory.mkdir(parents=True, exist_ok=True)
    if options:
        (directory / "jvm.options").write_text("".join(o + "\n" for o in options(directory)))
    configs, digest = runtime_trial.write_configs(pack, directory)
    pin = client_pin(base, game).read_text()
    lines = [l for l in pin.splitlines() if not re.match(r"^(mod\.\d+=|mod\.config\.(dir|pins|sha256)=)", l)]
    lines += ["mod.config.dir=" + str(configs), "mod.config.sha256=" + digest]
    pin_dir = directory / "variants" / game / base / "client-simulation"
    pin_dir.mkdir(parents=True, exist_ok=True)
    (pin_dir / "PIN").write_text("\n".join(lines) + "\n")

    rows = [f"count={len(pack['order'])}"]
    for index, name in enumerate(pack["order"]):
        spec = pack["mods"][name]
        if file_hash(Path(spec["archive"])) != spec["sha256"]:
            raise ValueError("archive changed during the session: " + name)
        rows += [f"{index}.id={encoded_property(name)}", f"{index}.sha256={spec['sha256']}",
                 f"{index}.path={encoded_property(spec['archive'])}",
                 f"{index}.overlay={'true' if spec.get('overlay') else 'false'}"]
    (directory / "archives.properties").write_text("\n".join(rows) + "\n", encoding="ascii")

    mod_lines = [f"mod {n} {pack['mods'][n]['sha256']}" for n in sorted(pack["mods"])]
    text, injected = [], False
    for line in script.splitlines():
        if line.startswith("mod "):
            continue
        if line.startswith("mod-config "):
            text.extend(mod_lines)
            line = "mod-config " + digest
            injected = True
        text.append(line)
    if not injected and mod_lines:
        text.extend(mod_lines)
        text.append("mod-config " + digest)
    (directory / "run.script").write_text("\n".join(text) + "\n")

    tools, runner_classes = driver()
    trace = directory / "result.trace"
    env = {k: v for k, v in os.environ.items() if k not in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY")}
    env["CLIENTSTEP_EVIDENCE_ROOT"] = str(directory / "variants")
    env["CLIENTSTEP_COLLECT"] = "1"
    started, peak = time.monotonic(), 0.0
    with (directory / "driver.log").open("wb") as log:
        process = subprocess.Popen(
            ["java", "-Xmx1g", "-cp", os.pathsep.join(map(str, (tools, runner_classes))),
             "PackClientTrial", game, base, str(directory / "run.script"), str(directory), str(trace)],
            env=env, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        while process.poll() is None:
            peak = max(peak, runtime_trial.peak_rss(process.pid))
            if time.monotonic() - started > timeout:
                process.kill()
            time.sleep(0.5)
    return runtime_trial.Trial(directory, trace, trace.with_suffix(".trace.log"), process.returncode,
                               time.monotonic() - started, peak)
