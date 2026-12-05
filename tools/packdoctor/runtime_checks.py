"""Readings of official runs: whether a run booted and why not, smoke exceptions, the save/load round trip,
crafting and furnace conflicts, and the cost samples group testing compares."""

from collections import defaultdict
import math
import re
from statistics import median

from findings import finding
import nbt

FRAME = re.compile(r"^\s+at ([\w$.]+)\.([\w$<>]+)\(")
THROWN = re.compile(r"^(?:Exception in thread \"[^\"]*\" |Caused by: )?([\w$.]+(?:Exception|Error))\b(.*)$")
THRESHOLDS = {"tickMs": 0.5, "rssMb": 48.0, "bootMs": 1500.0}


HARNESS = re.compile(r"^(?:Caused by: |Exception in thread \"[^\"]*\" )?([\w$.]+(?:Exception|Error)[^\n]*)\n\s+at "
                     r"((?:Lockstep|ServerLockstep|OfficialLockstep|PackOfficialTrial|"
                     r"Clientstep|ClientLockstep|PackClientTrial)[\w$.]*)\.", re.M)
ANY_THROWN = re.compile(r"^(?:Caused by: |Exception in thread \"[^\"]*\" )?[\w$.]+(?:Exception|Error)[^\n]*", re.M)


def harness_problem(trial):
    """The harness's own refusal of a run (a script it rejects, an agent refusal), which is not a pack crash."""
    text = trial.log_text()  # the driver log always ends with "lockstep twin failed" when the game fails
    refused = re.search(r"(?:LOCKSTEP|CLIENTSTEP)_AGENT_REFUSED .*", text)
    if refused:
        return refused[0]
    if any(line.startswith("setup ") for line in trial.lines("setup ")):
        return None
    # Only the innermost exception determines whether the harness itself refused vs wrapped a mod crash.
    blocks = list(ANY_THROWN.finditer(text))
    if not blocks:
        return None
    tail = text[blocks[-1].start():]
    match = HARNESS.match(tail)
    return match[1] if match else None


def booted(trial):
    return trial.returncode == 0 and any(line.startswith("end ") for line in trial.lines("end "))


def owners(facts):
    table = {}
    for mod, units in facts.items():
        for unit in units:
            for name in unit["classes"]:
                table.setdefault(name.replace("/", "."), mod)
            for row in unit["overrides"]:
                table.setdefault(row["class"].replace("/", "."), mod)
    return table


def throws(text, facts):
    """Each thrown exception in TEXT: (exception class, message, owning mod, class, method)."""
    found, owner, current = [], owners(facts), None
    for line in text.splitlines():
        thrown = THROWN.match(line.strip()) if not line.startswith("\t") and not line.startswith("    at") else None
        if thrown:
            current = [thrown[1], thrown[2].strip(": ").strip()[:200], "-", "-", "-"]
            found.append(current)
            continue
        frame = FRAME.match(line)
        if frame and current is not None and current[2] == "-" and frame[1] in owner:
            current[2:] = [owner[frame[1]], frame[1], frame[2]]
    return [tuple(item) for item in found]


def cause(trial, facts):
    rows = throws(trial.log_text() + "\n" + (trial.directory / "driver.log").read_text(errors="replace"), facts)
    attributed = [r for r in rows if r[2] != "-"]
    return (attributed or rows or [("no exception", "", "-", "-", "-")])[-1]


def boot_findings(trial, culprits, facts):
    kind, message, mod, cls, method = cause(trial, facts)
    details = [line.strip(" \t-") for line in trial.log_text().splitlines()
               if re.match(r"^\s+- ", line) and ("requires" in line or "missing" in line or "Install" in line)][:4]
    out = []
    for name in culprits:
        out.append(finding("runtime.boot", "crash", "broken", name, f"the pack does not boot: {kind}",
                           root=f"boot:{kind}:{cls}:{method}", kind="runtime", cls=cls, method=method,
                           mods=culprits, evidence=[f"{kind}: {message}" if message else kind,
                                                    f"thrown under {mod}" if mod != "-" else "no mod frame",
                                                    *details, f"twin log: {trial.log}"],
                           repro={"mods": culprits, "steps": [f"Boot the official server with only "
                                                              f"{', '.join(culprits)} on the same loader."]},
                           fix="Fix the exception at the class and method shown; the other mods only need to be "
                               "present for it."))
    return out


def smoke_findings(trial, facts, registry):
    out = []
    if not booted(trial):
        kind, message, mod, cls, method = cause(trial, facts)
        target = mod if mod != "-" else "pack"
        return [finding("runtime.smoke", "crash", "broken", target, f"the dimension smoke stops: {kind}",
                        root=f"smoke:{kind}:{cls}", kind="runtime", cls=cls, method=method,
                        evidence=[f"{kind}: {message}", f"twin log: {trial.log}"],
                        repro={"steps": ["Place each mod block in the overworld and the nether, spawn each mod "
                                         "entity, hand out each mod item."], "script": str(trial.directory / "run.script")},
                        fix="Fix the exception at the class and method shown.")]
    for kind, message, mod, cls, method in throws(trial.log_text(), facts):
        if mod == "-":
            continue
        out.append(finding("runtime.smoke-exception", "crash", "warning", mod, f"throws {kind} during the smoke",
                           root=f"smokex:{kind}:{cls}:{method}", kind="runtime", cls=cls, method=method,
                           evidence=[f"{kind}: {message}", "the server kept running"],
                           repro={"steps": ["Run the smoke script."], "script": str(trial.directory / "run.script")},
                           fix="Handle the case at the class and method shown."))
    return out


def setup_lines(trial):
    lines = []
    for line in trial.lines():
        if line.startswith("t "):
            break
        lines.append(line)
    return lines


def round_trip(world, reload, registry):
    """Saved NBT of every mod tile entity and entity against the compound the reloaded game writes back."""
    tiles = {r["key"]: r["ns"] for r in registry if r["kind"] == "tile" and r["ns"] != "minecraft"}
    entities = {r["key"]: r["ns"] for r in registry if r["kind"] == "entity" and r["ns"] != "minecraft"}
    saved_tiles, saved_entities = defaultdict(list), defaultdict(list)
    for _, path in nbt.regions(world):
        for _, (_, root) in nbt.Region(path).chunks.items():
            level = root.value["Level"].value
            for tag in level["TileEntities"].value:
                name = tag.value["id"].value
                if name in tiles:
                    cell = tuple(tag.value[k].value for k in ("x", "y", "z"))
                    saved_tiles[cell].append((name, nbt.trace_hash(tag)))
            for tag in level["Entities"].value:
                name = tag.value["id"].value
                if name in entities:
                    body = nbt.Tag(nbt.COMPOUND, {k: v for k, v in tag.value.items() if k != "id"})
                    x, _, z = (math.floor(p.value) for p in tag.value["Pos"].value)
                    saved_entities[name].append((x >> 4, z >> 4, nbt.trace_hash(body)))
    loaded_tiles, loaded_entities = defaultdict(list), defaultdict(list)
    chunks = {tuple(map(int, line.split()[1:3])) for line in reload.lines("h ")}
    for cell in [c for c in saved_tiles if (c[0] >> 4, c[2] >> 4) not in chunks]:
        del saved_tiles[cell]  # outside the reload's preload: never loaded, so nothing to compare
    for line in setup_lines(reload):
        parts = line.split()
        if parts[0] == "te" and len(parts) == 6:
            loaded_tiles[tuple(map(int, parts[1:4]))].append((parts[4], parts[5]))
        elif parts[0] == "e" and "nbt=" in line:
            loaded_entities[parts[2]].append(re.search(r"nbt=([0-9a-f]{16})", line)[1])
    out = []
    reported = set()
    for cell, saved in sorted(saved_tiles.items()):
        for name, digest in saved:
            if (name, digest) not in loaded_tiles.get(cell, []) and name not in reported:
                reported.add(name)
                out.append(trip(tiles[name], "TileEntity", name, cell, loaded_tiles.get(cell)))
    for name, rows in sorted(saved_entities.items()):
        digests = [digest for cx, cz, digest in rows if (cx, cz) in chunks]
        if sorted(digests) != sorted(loaded_entities.get(name, [])):
            out.append(trip(entities[name], "entity", name, None, loaded_entities.get(name)))
    return out


def trip(mod, label, name, cell, loaded):
    where = f" at {' '.join(map(str, cell))}" if cell else ""
    return finding("runtime.round-trip", "saves", "warning", mod, f"{label} {name} changes across save and load",
                   root=f"trip:{label}:{name}", kind="runtime", cls=name,
                   method="readFromNBT / writeToNBT",
                   evidence=[f"the compound saved{where} differs from the one the reloaded game writes back",
                             "missing after reload" if not loaded else "loaded back with other values"],
                   repro={"steps": [f"Place or spawn {name}, save, restart the server and save again: compare the "
                                    "two compounds."]},
                   fix="Write every field readFromNBT reads, with the same key and tag type.")


def recipes(trial, registry, facts):
    owner = {(r["kind"] == "item" or r["id"] < 256, r["id"]): r["ns"] for r in registry
             if r["kind"] in ("block", "item") and r["id"] is not None}

    def ns(stack):
        ident = int(stack.split(":")[0])
        return owner.get((True, ident), "minecraft")

    grids = defaultdict(set)
    furnace = {}
    for line in trial.log_text().splitlines():
        parts = line.split()
        if line.startswith("PACKDOCTOR recipe ") and len(parts) == 5:
            grids[(parts[2], parts[3])].add(parts[4])
        elif line.startswith("PACKDOCTOR furnace ") and len(parts) == 4:
            furnace[int(parts[2])] = parts[3]
    out = []
    for (shape, grid), outputs in sorted(grids.items()):
        if len(outputs) < 2:
            continue
        mods = sorted({ns(o) for o in outputs} - {"minecraft"})
        for mod in mods:
            out.append(finding("runtime.recipe-conflict", "recipes", "warning", mod,
                               f"{shape} recipe {grid} has {len(outputs)} outputs", root=f"recipe:{shape}:{grid}",
                               kind="runtime", mods=mods, evidence=["outputs: " + ", ".join(sorted(outputs)),
                                                                    "CraftingManager uses the first match only"],
                               repro={"steps": [f"Lay out {grid} in a crafting grid: one output is unreachable."]},
                               fix="Change the pattern, or drop the duplicate recipe."))
    claims = defaultdict(set)
    for mod, units in facts.items():
        for unit in units:
            for claim in unit["claims"]:
                if claim["kind"] == "smelting" and "literal" in claim["value"]:
                    claims[int(claim["value"]["literal"])].add(mod)
    for item, mods in sorted(claims.items()):
        result = furnace.get(item)
        if result and ns(result) not in mods | {"minecraft"}:
            for mod in sorted(mods):
                out.append(finding("runtime.furnace-replaced", "recipes", "warning", mod,
                                   f"furnace input {item} smelts into another mod's item", root=f"furnace:{item}",
                                   kind="runtime", evidence=[f"runtime result {result} belongs to {ns(result)}"],
                                   fix="Pick an input no other mod smelts."))
    return out


def measure(trial):
    ticks, heap, boot_ms = [], 0, None
    for line in trial.log_text().splitlines():
        parts = line.split()
        if line.startswith("PACKDOCTOR tick ") and int(parts[2]) > 5:
            ticks.append(int(parts[3]) / 1e6)
        elif line.startswith("PACKDOCTOR heap-mb "):
            heap = max(heap, int(parts[2]))
        elif line.startswith("PACKDOCTOR boot-ms "):
            boot_ms = int(parts[2])
    chunks = {tuple(line.split()[1:3]): line.split()[3] for line in trial.lines("h ")}
    return {"ok": booted(trial), "tickMs": median(ticks) if ticks else 0.0, "ticks": ticks, "rssMb": trial.rss_mb,
            "heapMb": heap, "bootMs": boot_ms or 0, "chunks": chunks}


def changed_chunks(sample, base):
    return sum(sample["chunks"].get(k) != v for k, v in base["chunks"].items())


def costly(sample, base):
    if not sample["ok"]:
        return False
    return (changed_chunks(sample, base) > 0
            or any(sample[k] - base[k] > limit for k, limit in THRESHOLDS.items()))


def cost_row(mod, sample, base, runs):
    return {"mod": mod, "method": "group testing", "runs": runs,
            "tickMs": round(sample["tickMs"] - base["tickMs"], 3), "rssMb": round(sample["rssMb"] - base["rssMb"], 1),
            "worldgenMs": round(sample["bootMs"] - base["bootMs"], 1)}


def cost_findings(mod, sample, base):
    out = []
    tick = sample["tickMs"] - base["tickMs"]
    if tick > THRESHOLDS["tickMs"]:
        out.append(finding("runtime.tick-cost", "performance", "warning" if tick > 5 else "info", mod,
                           f"adds {tick:.2f} ms to the median tick", root=f"tick:{mod}", kind="runtime",
                           evidence=[f"median tick {sample['tickMs']:.2f} ms against {base['tickMs']:.2f} ms without "
                                     "the mod", "found by group testing on the official server"],
                           fix="Profile the mod's tick hooks and tile entities."))
    changed = changed_chunks(sample, base)
    if changed:
        out.append(finding("runtime.worldgen", "worldgen", "info", mod,
                           f"changes {changed} of {len(base['chunks'])} preloaded chunks",
                           root=f"gen:{mod}", kind="runtime",
                           evidence=[f"setup takes {sample['bootMs'] - base['bootMs']:+.0f} ms against the same seed "
                                     "without the mod"], fix="Expected for a worldgen mod; listed for cost review."))
    if sample["rssMb"] - base["rssMb"] > THRESHOLDS["rssMb"]:
        out.append(finding("runtime.memory", "performance", "info", mod,
                           f"adds {sample['rssMb'] - base['rssMb']:.0f} MB of peak RSS", root=f"rss:{mod}",
                           kind="runtime", evidence=[f"heap {sample['heapMb']} MB against {base['heapMb']} MB"],
                           fix="Check caches and static collections the mod keeps."))
    return out


def agreement(registry, client_tables):
    """The server's runtime ids against the client pack's static ids for the same mod classes."""
    server = {(r["kind"], r["class"].rsplit("/", 1)[-1]): r for r in registry if r["ns"] != "minecraft"}
    out = []
    for mod, rows in sorted(client_tables.items()):
        for row in rows:
            twin = server.get((row["kind"], row["type"].rsplit("/", 1)[-1]))
            if twin is None or row["id"] is None or twin["id"] == row["id"]:
                continue
            out.append(finding("runtime.side-agreement", "network", "broken", mod,
                               f"{row['kind']} {row['type']} is {twin['id']} on the server and {row['id']} on the client",
                               root=f"rsagree:{mod}:{row['kind']}:{row['type']}", kind="runtime", cls=row["type"],
                               evidence=[f"server registry line r {twin['kind']} {twin['id']} {twin['ns']}:{twin['key']}",
                                         f"client: {row['how']}"],
                               repro={"steps": ["Join the server with the client pack and look at the entry: the client "
                                                "shows another one."]},
                               fix="Give the client and the server the same config values."))
    return out
