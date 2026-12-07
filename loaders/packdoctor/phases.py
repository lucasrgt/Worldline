"""Per-phase cost of server ticks and client frames: the phase clock agent's rules, its build, and its records.

Rules name the official Beta 1.7.3 classes (feather names in the comments). Every phase is exclusive: a light
update inside an entity's tick counts as lighting. `other` is the rest of the tick or frame root."""

from hashlib import sha256
import subprocess
from pathlib import Path

from facts import ROOT

HERE = Path(__file__).resolve().parent
BUILD = ROOT / "local/pack-doctor/phaseclock"

SERVER_ROOTS = [("OfficialLockstepWorlds", "tickWorld", "()V", "open"),
                ("OfficialLockstepWorlds", "tickTail", "()V", "close")]
SERVER = {
    "mod-hooks": [("LockstepLoaderHooks", "tick", "(Ljava/lang/Object;)V"),
                  ("LockstepLoaderHooks", "tickEnd", "(Ljava/lang/Object;)V")],
    "entities": [("dj", "e", "()V"),  # World.tickEntities (loop bookkeeping)
                 ("dj", "a", "(Llq;Z)V"), ("dp", "a", "(Llq;Z)V")],  # World.tickEntity
    "tile-entities": [("dj", "e", "()V", "jh", "g_", "()V")],  # BlockEntity.tick call in tickEntities
    "scheduled-ticks": [("dj", "a", "(Z)Z"), ("dp", "a", "(Z)Z")],  # World.doScheduledTicks
    "block-ticks": [("dj", "j", "()V"), ("dp", "j", "()V")],  # World.tickChunks (random ticks)
    "chunk-generation": [("pk", "b", "(II)Lhi;"), ("pk", "c", "(II)Lhi;"),  # OverworldChunkGenerator.getChunk
                         ("ka", "b", "(II)Lhi;"), ("ka", "c", "(II)Lhi;")],  # NetherChunkGenerator.getChunk
    "population": [("he", "a", "(Lbl;II)V")],  # ServerChunkCache.populateChunk
    "lighting": [("dj", "f", "()Z"), ("dp", "f", "()Z"),  # World.doLightUpdates
                 ("lv", "a", "(Ldj;)V")],  # LightUpdate.run
    "network": [("fc", "b", "()V"),  # PlayerManager.tick
                ("nl", "a", "()V"),  # EntityTracker.tick
                ("ha", "a", "()V"),  # ServerPlayNetworkHandler.tick
                ("jl", "b", "()V")],  # Connection.tick
    "saves": [("he", "b", "(Lhi;)V"), ("he", "a", "(Lhi;)V"),  # ServerChunkCache.saveChunk, saveEntities
              ("he", "e", "(II)Lhi;"),  # ServerChunkCache.loadChunkFromStorage
              ("dj", "a", "(ZLpj;)V"), ("dp", "a", "(ZLpj;)V")],  # World.save
}

CLIENT_ROOTS = [("px", "b", "(F)V", "close"),  # GameRenderer.render
                ("EntityRendererProxy", "b", "(F)V", "close")]  # ModLoader's GameRenderer subclass
CLIENT = {
    "world": [("n", "a", "(Lls;ID)I"),  # WorldRenderer.render (chunk layers)
              ("n", "a", "(F)V"), ("n", "b", "(F)V"), ("n", "c", "(F)V")],  # sky, clouds, fancy clouds
    "chunk-rebuild": [("n", "a", "(Lls;Z)Z")],  # WorldRenderer.compileChunks
    "entities": [("n", "a", "(Lbt;Lyn;F)V"),  # WorldRenderer.renderEntities (loop bookkeeping)
                 ("th", "a", "(Lsn;F)V"), ("th", "a", "(Lsn;DDDFF)V")],  # EntityRenderDispatcher.render
    "tesr": [("ll", "a", "(Low;F)V"), ("ll", "a", "(Low;DDDF)V")],  # BlockEntityRenderDispatcher.render
    "particles": [("dn", "a", "(Lsn;F)V"), ("dn", "b", "(Lsn;F)V")],  # ParticleManager.render, renderLit
    "gui": [("uq", "a", "(FZII)V")],  # GameGui.render
}


# Marks tie records to ticks: the client lockstep counts Minecraft.runTick (official `Minecraft.k`), the Mesa
# journey driver counts its own journey steps.
MARKS = {"server": [], "client": [("net/minecraft/client/Minecraft", "k", "()V")],
         "render": [("PackJourneyMain", "step", "(I)V")]}


def phase_names(side):
    return ["other"] + list(SERVER if side == "server" else CLIENT)


def tick_of_records(parsed, last_tick):
    """The tick of each record from its mark count, aligned so the last record falls on LAST_TICK (the client
    lockstep's boot may run ticks of its own before the script's first). [] without marks."""
    marks = parsed.get("marks") or []
    if not marks:
        return []
    offset = last_tick - marks[-1]
    return [m + offset for m in marks]


def config(side, out, runtime):
    """The agent's `phaseclock 1` file for SIDE ("server", "client" or "render", the Mesa journey)."""
    roots, table = (SERVER_ROOTS, SERVER) if side == "server" else (CLIENT_ROOTS, CLIENT)
    lines = ["phaseclock 1", f"runtime {runtime}", f"out {out}"]
    lines += [f"mark {c} {n} {d}" for c, n, d in MARKS[side]]
    lines += [f"phase {name}" for name in table]
    lines += [f"root {c} {n} {d} {kind}" for c, n, d, kind in roots]
    for name, rules in table.items():
        for rule in rules:
            kind = "call" if len(rule) == 6 else "method"
            lines.append(" ".join((kind, *rule, name)))
    return "\n".join(lines) + "\n"


def build(root=BUILD):
    """(agent jar, runtime jar), compiled once per source under ROOT (local/pack-doctor/phaseclock)."""
    sources = [HERE / "PhaseClockHooks.java", HERE / "PhaseClockAgent.java"]
    key = sha256(b"".join(p.read_bytes() for p in sources)).hexdigest()[:16]
    out = Path(root) / key
    agent, runtime = out / "phaseclock-agent.jar", out / "phaseclock-runtime.jar"
    if agent.is_file() and runtime.is_file():
        return agent, runtime
    classes = out / "classes"
    export = ["--add-exports", "java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED"]
    subprocess.run(["javac", "-J-Xmx1g", "-nowarn", *export, "-d", str(classes), *map(str, sources)], check=True)
    manifest = out / "MANIFEST.MF"
    manifest.write_text("Premain-Class: PhaseClockStart\n")
    subprocess.run(["jar", "--create", "--file", str(runtime), "-C", str(classes), "PhaseClockHooks.class"],
                   check=True)
    agent_classes = [arg for path in sorted(classes.glob("PhaseClock*.class")) if path.name != "PhaseClockHooks.class"
                     for arg in ("-C", str(classes), path.name)]
    subprocess.run(["jar", "--create", "--file", str(agent), "--manifest", str(manifest), *agent_classes],
                   check=True)
    return agent, runtime


def agent_option(side, directory):
    """The -javaagent option that records SIDE's phases into DIRECTORY/phases.txt."""
    agent, runtime = build()
    conf = Path(directory) / "phaseclock.conf"
    conf.write_text(config(side, Path(directory) / "phases.txt", runtime))
    return f"-javaagent:{agent}={conf}"


def parse(text, skip=5):
    """{'phases': [...], 'matched': {phase: n}, 'records': [[alloc, gcCount, gcMs, ns...], ...], 'marks': [...]}
    from a phases.txt; the first SKIP records (warm-up) are dropped. With mark rules ('marked N' line, N rules
    that matched a method), 'marks' holds each record's mark count, else it is empty."""
    lines = text.splitlines()
    if not lines or lines[0] != "phaseclock-out 1":
        raise ValueError("not a phaseclock-out 1 file")
    phases, matched, records, marks, marked = [], {}, [], [], None
    for line in lines[1:]:
        kind, _, rest = line.partition(" ")
        if kind == "phases":
            phases = rest.split()
        elif kind == "matched":
            name, count = rest.split()
            matched[name] = int(count)
        elif kind == "marked":
            marked = int(rest)
        elif kind == "r":
            values = [int(v) for v in rest.split()]
            if len(values) != len(phases) + (3 if marked is None else 4):
                raise ValueError("record width does not match the phases line")
            if marked is not None:
                marks.append(values.pop())
            records.append(values)
    return {"phases": phases, "matched": matched, "records": records[skip:], "marks": marks[skip:],
            "marked": marked}


def p99(values):
    ordered = sorted(values)
    return ordered[min(len(ordered) - 1, int(0.99 * len(ordered)))] if ordered else 0.0


def summarize(parsed):
    """Per-phase mean and p99 (ms per record), the record total, allocation (KB per record) and GC pressure."""
    records = parsed["records"]
    count = max(1, len(records))
    out = {"records": len(records), "phases": {}, "unmatched": []}
    for index, name in enumerate(parsed["phases"]):
        values = [r[3 + index] / 1e6 for r in records]
        out["phases"][name] = {"meanMs": sum(values) / count, "p99Ms": p99(values)}
        if parsed["matched"].get(name, 1) == 0:
            out["unmatched"].append(name)
    totals = [sum(r[3:]) / 1e6 for r in records]
    out["total"] = {"meanMs": sum(totals) / count, "p99Ms": p99(totals)}
    out["allocKbPerRecord"] = sum(r[0] for r in records) / 1024 / count
    out["gcPer1000"] = 1000 * sum(r[1] for r in records) / count
    out["gcMsPer1000"] = 1000 * sum(r[2] for r in records) / count
    return out
