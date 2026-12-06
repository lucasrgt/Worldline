"""One official-server run of a pack on a Worldline base variant: the pack's archives and configs replace the
variant's mods, the script runs on a fresh or copied world, and the trace, the twin log, the wall time and the
game JVM's peak RSS come back."""

from dataclasses import dataclass
from hashlib import sha256
import os
from pathlib import Path
import re
import shutil
import subprocess
import time

from official_server import HERE, ROOT, encoded_property
from pack_model import file_hash

DRIVER = ROOT / "local/pack-doctor/driver"


@dataclass
class Trial:
    directory: Path
    trace: Path
    log: Path
    returncode: int
    seconds: float
    rss_mb: float

    def lines(self, prefix=""):
        if not self.trace.is_file():
            return []
        with self.trace.open(errors="replace") as src:
            return [line.rstrip("\n") for line in src if line.startswith(prefix)]

    def log_text(self):
        return self.log.read_text(errors="replace") if self.log.is_file() else ""


def as_pack(pack, ids):
    """The observer's pack dict for the mods IDS of PACK, in pack order, with every config file."""
    chosen = [m for m in pack.mods if m.id in ids and not m.loader]
    return {"mods": {m.id: {"archive": str(m.archive), "sha256": m.sha256, "requires": m.requires} for m in chosen},
            "order": [m.id for m in chosen], "config": pack.config}


def write_configs(pack, directory):
    configs = directory / "pack-config"
    configs.mkdir()
    hashes = []
    for name, entry in sorted(pack["config"].items()):
        dest = configs / name
        dest.parent.mkdir(parents=True, exist_ok=True)
        if "properties" in entry:
            data = "".join(encoded_property(k) + "=" + encoded_property(v) + "\n"
                           for k, v in sorted(entry["properties"].items())).encode("ascii")
        else:
            data = Path(entry["file"]).read_bytes()
        dest.write_bytes(data)
        hashes.append(name + "\t" + sha256(data).hexdigest() + "\n")
    return configs, sha256("".join(hashes).encode()).hexdigest()


def driver():
    """PackOfficialTrial compiled once per source and gate classes."""
    classes = ROOT / ".worldline/gate/classes"
    if not classes.is_dir():
        raise RuntimeError("run java tools/harness/Gate.java once so .worldline/gate/classes exists")
    source = HERE / "PackOfficialTrial.java"
    key = sha256(source.read_bytes() + str(classes.stat().st_mtime_ns).encode()).hexdigest()[:16]
    out = DRIVER / key
    if not (out / "PackOfficialTrial.class").is_file():
        out.mkdir(parents=True, exist_ok=True)
        subprocess.run(["javac", "-J-Xmx1g", "-cp", str(classes), "-d", str(out), str(source)], cwd=ROOT, check=True)
    return out, classes


def peak_rss(pid):
    """Largest VmHWM among the descendants of PID, in MB (Linux /proc)."""
    best, pending = 0, [pid]
    while pending:
        current = pending.pop()
        try:
            for task in Path(f"/proc/{current}/task").iterdir():
                pending.extend(int(c) for c in (task / "children").read_text().split())
            status = Path(f"/proc/{current}/status").read_text()
            match = re.search(r"VmHWM:\s+(\d+) kB", status)
            if match and current != pid:
                best = max(best, int(match[1]))
        except OSError:
            continue
    return best / 1024


def run(base, pack, directory, script, world=None, timeout=3600, options=None):
    """Run SCRIPT (text) for PACK (an as_pack dict) on BASE; WORLD is copied in when given. OPTIONS(directory)
    gives extra game JVM options (the optimization lab's phase clock and JFR), written to jvm.options."""
    directory = Path(directory).resolve()
    directory.mkdir(parents=True)
    if options:
        (directory / "jvm.options").write_text("".join(o + "\n" for o in options(directory)))
    if world:
        shutil.copytree(world, directory / "world", symlinks=False)
    configs, digest = write_configs(pack, directory)
    pin = (ROOT / "evidence/b1.7.3" / base / "server-simulation/PIN").read_text()
    lines = [line for line in pin.splitlines() if not re.match(r"^(mod\.\d+=|mod\.config\.(dir|pins|sha256)=)", line)]
    lines += ["mod.config.dir=" + str(configs), "mod.config.sha256=" + digest]
    pin_dir = directory / "variants/b1.7.3" / base / "server-simulation"
    pin_dir.mkdir(parents=True)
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
    text = []
    for line in script.splitlines():
        if line.startswith("mod "):
            continue
        if line.startswith("mod-config "):
            text += [f"mod {n} {pack['mods'][n]['sha256']}" for n in sorted(pack["mods"])]
            line = "mod-config " + digest
        text.append(line)
    (directory / "run.script").write_text("\n".join(text) + "\n")
    tools, classes = driver()
    trace = directory / "result.trace"
    env = {k: v for k, v in os.environ.items() if k not in ("DISPLAY", "WAYLAND_DISPLAY", "XAUTHORITY")}
    env["WORLDLINE_LOCKSTEP_EVIDENCE_ROOT"] = str(directory / "variants")
    started, peak = time.monotonic(), 0.0
    with (directory / "driver.log").open("wb") as log:
        process = subprocess.Popen(["java", "-Xmx1g", "-cp", os.pathsep.join(map(str, (tools, classes))),
                                    "PackOfficialTrial", base, str(directory / "run.script"), str(directory),
                                    str(trace)], env=env, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        while process.poll() is None:
            peak = max(peak, peak_rss(process.pid))
            if time.monotonic() - started > timeout:
                process.kill()
            time.sleep(0.5)
    return Trial(directory, trace, trace.with_suffix(".trace.log"), process.returncode,
                 time.monotonic() - started, peak)
