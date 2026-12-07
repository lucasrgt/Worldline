"""Render health: the probe agent's build and `renderhealth 1` config, its `renderhealth-out 1` records (also
written by the Mesa journey driver for its per-frame probe), and the verdicts: clean, leaking, erroring and
throwing, with the phase, hook site and mod behind each."""

from hashlib import sha256
from pathlib import Path
import re
import subprocess
import zipfile

from facts import ROOT
import phases

HERE = Path(__file__).resolve().parent
BUILD = ROOT / "local/pack-doctor/renderhealth"
SOURCES = ("RenderHealthHooks.java", "RenderHealthAgent.java", "RenderHealthRewriter.java")
ASM = "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"
GL_ERRORS = {0x500: "GL_INVALID_ENUM", 0x501: "GL_INVALID_VALUE", 0x502: "GL_INVALID_OPERATION",
             0x503: "GL_STACK_OVERFLOW", 0x504: "GL_STACK_UNDERFLOW", 0x505: "GL_OUT_OF_MEMORY",
             0x506: "GL_INVALID_FRAMEBUFFER_OPERATION"}
MODES = ("frame", "phase", "deep")


def java_major(java="java"):
    """The feature release of JAVA (8 for 1.8)."""
    text = subprocess.run([str(java), "-version"], capture_output=True, text=True, check=True).stderr
    found = re.search(r'version "(\d+)(?:\.(\d+))?', text)
    if not found:
        raise RuntimeError(f"cannot read the version of {java}")
    major = int(found.group(1))
    return int(found.group(2)) if major == 1 else major


def build(java="java", root=BUILD):
    """(agent jar, runtime jar) for the JVM JAVA, compiled once per source and Java release under ROOT. The
    agent uses the JDK's internal ASM, so it is compiled by that JDK's own javac."""
    major = java_major(java)
    javac = Path(java).with_name("javac") if Path(java).parent != Path("") else Path("javac")
    sources = [HERE / name for name in SOURCES]
    key = sha256(b"".join(p.read_bytes() for p in sources) + str(major).encode()).hexdigest()[:16]
    out = Path(root) / key
    agent, runtime = out / "renderhealth-agent.jar", out / "renderhealth-runtime.jar"
    if agent.is_file() and runtime.is_file():
        return agent, runtime
    classes = out / "classes"
    classes.mkdir(parents=True, exist_ok=True)
    flags = ["-XDignore.symbol.file"] if major <= 8 else ["--add-exports", ASM]
    subprocess.run([str(javac), "-J-Xmx1g", "-nowarn", *flags, "-d", str(classes), *map(str, sources)],
                   check=True, capture_output=True)
    with zipfile.ZipFile(runtime, "w") as jar:
        jar.write(classes / "RenderHealthHooks.class", "RenderHealthHooks.class")
    with zipfile.ZipFile(agent, "w") as jar:
        jar.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nPremain-Class: RenderHealthAgent\n\n")
        for path in sorted(classes.glob("RenderHealth*.class")):
            if path.name != "RenderHealthHooks.class":
                jar.write(path, path.name)
    return agent, runtime


def config(out, runtime, deep=False, base=(), skip=(), skip_sources=(), limit=0, table=None, roots=None):
    """The agent's `renderhealth 1` file: by default the client frame roots and phase rules of the phase clock;
    TABLE ({phase: rules}) and ROOTS ([(class, name, desc)]) replace them."""
    table = phases.CLIENT if table is None else table
    roots = [r[:3] for r in phases.CLIENT_ROOTS] if roots is None else roots
    lines = ["renderhealth 1", f"runtime {runtime}", f"out {out}", f"limit {limit}",
             f"deep {'on' if deep else 'off'}"]
    lines += [f"phase {name}" for name in table]
    lines += [f"root {c} {n} {d}" for c, n, d in roots]
    for name, rules in table.items():
        for rule in rules:
            lines.append(" ".join(("call" if len(rule) == 6 else "method", *rule, name)))
    lines += [f"base {jar}" for jar in base] + [f"skip {p}" for p in skip]
    lines += [f"skip-source {p}" for p in skip_sources]
    return "\n".join(lines) + "\n"


def options(directory, java="java", build_root=BUILD, **settings):
    """JVM options that record DIRECTORY/health.txt; SETTINGS are config()'s keywords."""
    agent, runtime = build(java, build_root)
    conf = Path(directory) / "renderhealth.conf"
    conf.write_text(config(Path(directory) / "health.txt", runtime, **settings))
    out = [f"-javaagent:{agent}={conf}"]
    return out + (["--add-exports", ASM] if java_major(java) >= 9 else [])


def parse(text):
    """{'phases', 'stacks', 'gl', 'sites': {id: label}, 'frames': [(frame, start, end, errors, uneven)],
    'counts': [{'count', 'first', 'key': [...], 'message', 'trace'}], 'firstSite', 'frameCount',
    'matched': {phase: methods and call sites its rules matched; 'other' counts frame roots}}."""
    lines = text.splitlines()
    if not lines or lines[0] != "renderhealth-out 1":
        raise ValueError("not a renderhealth-out 1 file")
    out = {"phases": [], "stacks": [], "gl": "unused", "sites": {}, "frames": [], "counts": [],
           "firstSite": None, "frameCount": 0, "matched": {}}
    for line in lines[1:]:
        if line.startswith("  ") and out["counts"]:
            kind, _, rest = line.strip().partition(" ")
            row = out["counts"][-1]
            if kind == "m":
                row["message"] = rest
            else:
                row["trace"].append(rest)
            continue
        kind, _, rest = line.partition(" ")
        if kind in ("phases", "stacks"):
            out[kind] = rest.split()
        elif kind == "gl":
            out["gl"] = rest
        elif kind == "matched":
            name, count = rest.split()
            out["matched"][name] = int(count)
        elif kind == "site":
            ident, _, label = rest.partition(" ")
            out["sites"][int(ident)] = label
        elif kind == "f":
            v = [int(x) for x in rest.split()]
            n = len(out["stacks"])
            out["frames"].append((v[0], v[1:1 + n], v[1 + n:1 + 2 * n], v[1 + 2 * n], v[2 + 2 * n]))
        elif kind == "c":
            count, first, key = rest.split(" ", 2)
            out["counts"].append({"count": int(count), "first": int(first), "key": key.split(" "),
                                  "message": "", "trace": []})
        elif kind == "first-site":
            frame, site, stack, delta = rest.split()
            out["firstSite"] = {"frame": int(frame), "site": int(site), "stack": stack, "delta": int(delta)}
        elif kind == "frames":
            out["frameCount"] = int(rest)
    return out
