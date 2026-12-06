"""JFR sampling for the optimization lab: the recording options, the digest, and the attribution of samples and
allocations to mods (by the archive that holds each class, or by a Mixin handler's name), to entity and
TileEntity types, and to the hook through which each mod was entered."""

from collections import Counter, defaultdict
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile

HERE = Path(__file__).resolve().parent
SETTINGS = """<?xml version="1.0" encoding="UTF-8"?>
<configuration version="2.0" label="worldline-lab">
  <event name="jdk.ExecutionSample"><setting name="enabled">true</setting><setting name="period">{period} ms</setting>
  </event>
  <event name="jdk.ObjectAllocationSample"><setting name="enabled">true</setting>
    <setting name="stackTrace">true</setting><setting name="throttle">300/s</setting></event>
  <event name="jdk.GarbageCollection"><setting name="enabled">true</setting><setting name="threshold">0 ms</setting>
  </event>
</configuration>
"""
MIXIN = re.compile(r"^(?:handler|redirect|modify\w*|wrap\w*|localvar|constant)\$\w+?\$(?:([A-Za-z0-9_-]+)\$)?")
HARNESS = ("Lockstep", "OfficialLockstep", "ServerLockstep", "Clientstep", "worldline.", "PhaseClock", "Render",
           "OfficialRender", "OfficialPackRender", "PackJourneyMain")
SERVER_ROOTS = {"OfficialLockstepWorlds.tickWorld:()V", "OfficialLockstepWorlds.tickTail:()V"}
CLIENT_ROOTS = {"px.b:(F)V", "EntityRendererProxy.b:(F)V"}
# frame: (kind, callee methods). The type is the class of the callee frame when its method is one of those: the
# TileEntity tick called by World.tickEntities, the entity tick called by World.tickEntity, the renderer's draw
# called by the client's dispatchers.
TYPES = {"server": {"dj.e:()V": ("tile-entity", {"g_:()V"}), "dj.a:(Llq;Z)V": ("entity", {"m_:()V", "E:()V"}),
                    "dp.a:(Llq;Z)V": ("entity", {"m_:()V", "E:()V"})},
         "client": {"ll.a:(Low;DDDF)V": ("tile-entity renderer", {"a:(Low;DDDF)V"}),
                    "th.a:(Lsn;DDDFF)V": ("entity renderer", {"a:(Lsn;DDDFF)V"})}}


def jvm_options(directory, period_ms=2):
    """JVM options that record DIRECTORY/recording.jfr with the lab's settings."""
    settings = Path(directory) / "lab.jfc"
    settings.write_text(SETTINGS.format(period=period_ms))
    # DebugNonSafepoints keeps debug info between safepoints, so samples inside tight compiled loops resolve.
    return ["-XX:+UnlockDiagnosticVMOptions", "-XX:+DebugNonSafepoints", "-XX:FlightRecorderOptions:stackdepth=256",
            f"-XX:StartFlightRecording=settings={settings},filename={Path(directory) / 'recording.jfr'},"
            "dumponexit=true"]


def digest(directory):
    """Fold DIRECTORY/recording.jfr into digest.txt and return its text ('' without a recording)."""
    recording, out = Path(directory) / "recording.jfr", Path(directory) / "digest.txt"
    if not recording.is_file():
        return ""
    subprocess.run(["java", "-Xmx1g", str(HERE / "JfrDigest.java"), str(recording), str(out)], check=True)
    return out.read_text()


def parse(text):
    """{'durationMs', 'samples': [(count, thread, frames)], 'allocs': [(bytes, thread, cls, frames)], 'gc': [...]}"""
    out = {"durationMs": 0, "samples": [], "allocs": [], "gc": []}
    lines = text.splitlines()
    if not lines or lines[0] != "jfr-digest 1":
        raise ValueError("not a jfr-digest 1 file")
    for line in lines[1:]:
        kind, _, rest = line.partition(" ")
        if kind == "duration-ms":
            out["durationMs"] = int(rest)
        elif kind == "s":
            count, thread, stack = rest.split(" ", 2)
            out["samples"].append((int(count), thread, stack.split("|")))
        elif kind == "a":
            weight, thread, cls, stack = rest.split(" ", 3)
            out["allocs"].append((int(weight), thread, cls, stack.split("|")))
        elif kind == "g":
            name, pause = rest.split(" ")
            out["gc"].append((name, float(pause)))
    return out


def owners(mods):
    """{class name: mod id} for MODS [(id, archive, loader)], loaders as 'loader:<id>'."""
    table = {}
    for mod_id, archive, loader in mods:
        label = f"loader:{mod_id}" if loader else mod_id
        with ZipFile(archive) as jar:
            for name in jar.namelist():
                if name.endswith(".class") and not name.startswith("META-INF/"):
                    table.setdefault(name[:-6].replace("/", "."), label)
    return table


def split(frame):
    """(class, method, descriptor) of one digest frame."""
    head, _, desc = frame.rpartition(":")
    cls, _, method = head.rpartition(".")
    return cls, method, desc


def owner(frame, table, mod_ids=()):
    cls, method, _ = split(frame)
    if cls in table:
        return table[cls]
    match = MIXIN.match(method)
    if match:
        return match.group(1) if match.group(1) in mod_ids else "mixin"
    if cls.startswith(("java.", "jdk.", "sun.", "com.sun.")):
        return "jdk"
    if cls.startswith(HARNESS):
        return "harness"
    return "minecraft"


def phase_rules(side):
    """({frame: phase} for method rules, {caller frame: [(callee 'name:desc', phase)]} for call-site rules) from
    the phase clock's tables. A call site matches on the callee's method alone: the frame shows the class that
    ran it (a TileEntity subclass), not the owner the call names."""
    import phases
    table = phases.SERVER if side == "server" else phases.CLIENT
    methods, calls = {}, defaultdict(list)
    for phase, rules in table.items():
        for rule in rules:
            frame = f"{rule[0].replace('/', '.')}.{rule[1]}:{rule[2]}"
            if len(rule) == 6:
                calls[frame].append((f"{rule[4]}:{rule[5]}", phase))
            else:
                methods[frame] = phase
    return methods, calls


def phase_of(frames, rules):
    """The innermost tick or frame phase on a stack (root first), as the phase clock would charge it."""
    methods, calls = rules
    found = "other"
    for i, frame in enumerate(frames):
        if frame in methods:
            found = methods[frame]
        if frame in calls and i + 1 < len(frames):
            _, method, desc = split(frames[i + 1])
            for callee, phase in calls[frame]:
                if callee == f"{method}:{desc}":
                    found = phase
    return found


def is_mod(label):
    return label not in ("minecraft", "jdk", "harness") and not label.startswith("loader:")


def in_roots(frames, side):
    roots = SERVER_ROOTS if side == "server" else CLIENT_ROOTS
    return any(f in roots for f in frames)


def attribute(parsed, table, side, mod_ids=()):
    """Per mod (innermost mod frame), the hook it was entered through, the tick or frame phase it ran in, and per
    entity and TileEntity type, over the samples inside tick or frame roots. Shares are fractions of those
    samples; allocation is a share of the in-root allocation and a rate over the recording."""
    total = 0
    mods, hooks, types, phase_total = Counter(), defaultdict(Counter), Counter(), Counter()
    mod_phases = defaultdict(Counter)
    rules = phase_rules(side)
    for count, _, frames in parsed["samples"]:
        if not in_roots(frames, side):
            continue
        total += count
        phase = phase_of(frames, rules)
        phase_total[phase] += count
        labels = [owner(f, table, mod_ids) for f in frames]
        mine = [i for i, label in enumerate(labels) if is_mod(label)]
        if mine:
            mod = labels[mine[-1]]
            mod_phases[mod][phase] += count
            outer = next(i for i in mine if labels[i] == mod)
            via = frames[outer] if MIXIN.match(split(frames[outer])[1]) else frames[outer - 1] if outer else "-"
            mods[mod] += count
            hooks[mod][via] += count
        for i, frame in enumerate(frames[:-1]):
            rule = TYPES[side].get(frame)
            cls, method, desc = split(frames[i + 1])
            if rule and f"{method}:{desc}" in rule[1]:
                types[(rule[0], cls, labels[i + 1])] += count
    alloc, alloc_total = Counter(), 0
    for weight, _, _, frames in parsed["allocs"]:
        if not in_roots(frames, side):
            continue
        alloc_total += weight
        labels = [owner(f, table, mod_ids) for f in frames]
        mine = [label for label in labels if is_mod(label)]
        alloc[mine[-1] if mine else "minecraft"] += weight
    share = (lambda n: n / total) if total else (lambda n: 0.0)
    seconds = parsed["durationMs"] / 1000 if parsed["durationMs"] else 0.0
    return {
        "samples": total,
        "mods": {m: {"share": share(n), "hooks": dict(hooks[m].most_common(5)),
                     "phases": {p: share(c) for p, c in mod_phases[m].items()}} for m, n in mods.items()},
        "phases": {p: share(c) for p, c in phase_total.items()},
        "allocMBpsByMod": {m: b / 1e6 / seconds for m, b in alloc.items()} if seconds else {},
        "types": [{"kind": k, "class": c, "owner": o, "share": share(n)}
                  for (k, c, o), n in types.most_common(40)],
        "allocByMod": {m: b / max(1, alloc_total) for m, b in alloc.items()},
        "gc": {"count": len(parsed["gc"]), "pauseMs": sum(p for _, p in parsed["gc"]),
               "maxPauseMs": max((p for _, p in parsed["gc"]), default=0.0)},
    }


def folded(parsed, table, side, mod_ids=(), names=None):
    """Brendan Gregg folded stacks of the in-root samples, each frame labelled `owner:Class.method`."""
    names = names or {}
    lines = Counter()
    for count, _, frames in parsed["samples"]:
        if not in_roots(frames, side):
            continue
        labels = []
        for frame in frames:
            cls, method, _ = split(frame)
            label = names.get(frame) or re.sub(r"0x[0-9a-f]+", "0x", f"{cls}.{method}")  # hidden-class ids
            labels.append(f"{owner(frame, table, mod_ids)}:{label}".replace(";", ","))
        lines[";".join(labels)] += count
    return "".join(f"{stack} {count}\n" for stack, count in sorted(lines.items()))
