"""Runtime checks on the official server through the lockstep harness: boot and crash triage, a smoke in each
dimension, the TileEntity and entity save/load round trip, recipe and furnace conflicts, and per-mod tick, memory
and worldgen cost found by group testing."""

from pathlib import Path
import tempfile

from checkup import check
from doctor import minimize
from facts import ROOT, pack_facts
import runtime_checks
import runtime_trial
import scripts

from probes import INSPECTOR
import probes


class Runner:
    """Every official run of one checkup, each in its own directory, with results kept by mod set."""

    def __init__(self, pack, facts, out, ticks, inspect=True):
        self.pack, self.facts, self.out, self.ticks = pack, facts, out, ticks
        self.inspector = probes.inspector(pack.base, out) if inspect and "modloadermp" in pack.base else None
        if self.inspector:
            pack.mods.append(self.inspector)
        self.overlays = {m.id for m in pack.mods if any(u["overrides"] for u in facts.get(m.id, []))}
        self.cache = {}
        self.count = 0

    def closure(self, ids):
        chosen, pending = set(), list(ids)
        while pending:
            name = pending.pop()
            if name not in chosen:
                chosen.add(name)
                pending.extend(self.pack.mod(name).requires)
        return chosen

    def trial(self, ids, script, label, world=None):
        ids = self.closure(ids) | ({INSPECTOR} if self.inspector else set())
        key = (frozenset(ids), script, str(world))
        if key not in self.cache:
            self.count += 1
            pack = runtime_trial.as_pack(self.pack, ids)
            for name in pack["mods"]:
                pack["mods"][name]["overlay"] = name in self.overlays
            directory = self.out / f"{self.count:03d}-{label}"
            self.cache[key] = runtime_trial.run(self.pack.base, pack, directory, script, world)
            print(f"  run {self.count} {label}: rc={self.cache[key].returncode} "
                  f"{self.cache[key].seconds:.0f}s {len(ids)} mods", flush=True)
        return self.cache[key]


def mods_of(pack):
    return [m.id for m in pack.mods if not m.loader and m.id != INSPECTOR]


def run(pack, mods, args):
    """(findings, checks, costs) of the runtime checks."""
    if not pack.base:
        raise ValueError("runtime checks need --base VARIANT (the loader the pack runs on)")
    facts = pack_facts(pack)
    root = Path(tempfile.mkdtemp(prefix="runtime-", dir=ROOT / "local/pack-doctor"))
    runner = Runner(pack, facts, root, args.ticks)
    ids = mods_of(pack)
    head = scripts.header(pack.base, args.ticks)
    findings, checks = [], []
    boot = runner.trial(ids, scripts.Inputs().script(head), "boot")
    refused = runtime_checks.harness_problem(boot)
    if refused:
        raise RuntimeError(f"the harness refused the run, not the pack: {refused} (see {boot.log})")
    if not runtime_checks.booted(boot):
        if getattr(args, "matrix", False) and len(ids) >= 2:
            import group_matrix
            matrix, m_findings, m_checks = group_matrix.run_server_matrix(runner, ids, head)
            args._matrix_data = matrix
            findings += m_findings
            checks += m_checks
            if m_findings:
                checks.append(check("boot", "crash", "Boot the pack on the official server", "runtime", "ran",
                                    f"the pack does not boot; {runner.count} runs isolated problems via group testing"))
                return findings, checks, []
        culprits = triage(runner, ids, head, boot)
        findings += runtime_checks.boot_findings(boot, culprits, facts)
        checks.append(check("boot", "crash", "Boot the pack on the official server", "runtime", "ran",
                            f"the pack does not boot; {runner.count} runs isolated {', '.join(culprits)}"))
        return findings, checks, []
    checks.append(check("boot", "crash", "Boot the pack on the official server", "runtime"))
    registry = scripts.registry(boot.lines("r "))
    args._server_registry = registry
    if getattr(args, "matrix", False) and len(ids) >= 2:
        import group_matrix
        matrix, m_findings, m_checks = group_matrix.run_server_matrix(runner, ids, head, registry)
        args._matrix_data = matrix
        findings += m_findings
        checks += m_checks
    if getattr(args, "client", None):
        from pack_input import load_pack
        from registry import pack_tables
        client = load_pack(args.client)
        findings += runtime_checks.agreement(registry, pack_tables(client, pack_facts(client))[0])
        checks.append(check("runtime-side-agreement", "network", "Server registry against the client pack",
                            "runtime"))
    smoke, world = smoke_run(runner, ids, head, registry)
    findings += runtime_checks.smoke_findings(smoke, facts, registry)
    checks.append(check("dimension-smoke", "crash", "Place, spawn and tick every mod entry in the overworld and the "
                        "nether", "runtime"))
    reload = runner.trial(ids, scripts.Inputs().script(scripts.header(pack.base, 2)), "reload", world)
    findings += runtime_checks.round_trip(world, reload, registry)
    checks.append(check("round-trip", "saves", "TileEntity and entity NBT survives save and load", "runtime"))
    if runner.inspector:
        findings += runtime_checks.recipes(boot, registry, facts)
        checks.append(check("recipes", "recipes", "Crafting and furnace tables", "runtime"))
        costs = cost_search(runner, ids, head, findings)
        checks.append(check("cost", "performance", "Tick time, memory and worldgen per mod by group testing",
                            "runtime", "ran", f"{runner.count} official runs in this checkup"))
    else:
        costs = []
        for ident, category in (("recipes", "recipes"), ("cost", "performance")):
            checks.append(check(ident, category, "Needs the ModLoaderMP inspector", "runtime", "skipped",
                                "the base variant is not ModLoaderMP"))
    return findings, checks, costs


def triage(runner, ids, head, boot):
    """The smallest mod set that still fails to boot with the same cause (ddmin, then 1-minimal)."""
    cause = runtime_checks.cause(boot, runner.facts)
    script = scripts.Inputs().script(head)

    def fails(selection):
        trial = runner.trial([ids[i] for i in selection], script, "triage")
        if runtime_checks.harness_problem(trial):
            raise RuntimeError(f"the harness refused a triage run: {runtime_checks.harness_problem(trial)}")
        return not runtime_checks.booted(trial) and runtime_checks.cause(trial, runner.facts) == cause

    return [ids[i] for i in minimize(len(ids), fails, prove_smallest=False)]


def smoke_run(runner, ids, head, registry):
    """Every mod block placed in both dimensions, every mod entity spawned, every mod item given, saved."""
    mine = [r for r in registry if r["ns"] in ids]
    inputs = scripts.Inputs()
    blocks = [r for r in mine if r["kind"] == "block"]
    inputs.place([(2 * i, 4, f"{r['ns']}:{r['key']}", 0) for i, r in enumerate(blocks)])
    inputs.place([(2 * i, 4, f"{r['ns']}:{r['key']}", 0) for i, r in enumerate(blocks)], nether=True)
    entities = [f"{r['ns']}:{r['key']}" for r in mine if r["kind"] == "entity"]
    inputs.spawn(entities)
    inputs.spawn(entities, nether=True)
    items = [r["id"] for r in mine if r["kind"] == "item" and r["id"] is not None]
    if items:
        inputs.give(items)
    else:
        inputs.login()
    inputs.tick = max(inputs.tick + 10, runner.ticks - 6)
    inputs.save()
    head = [line for line in head if not line.startswith("ticks ")] + [f"ticks {inputs.tick + 1}"]
    trial = runner.trial(ids, inputs.script(head), "smoke")
    return trial, trial.directory / "world"


def cost_search(runner, ids, head, findings):
    """Group testing: measure the inspector alone, then the pack, splitting every group that costs time, memory
    or worldgen output until single mods remain."""
    script = scripts.Inputs().script(head)
    base = runtime_checks.measure(runner.trial([], script, "cost-base"))
    costs = []

    def visit(group):
        trial = runner.trial(group, script, "cost")
        sample = runtime_checks.measure(trial)
        if not runtime_checks.costly(sample, base):
            return
        if len(group) == 1:
            costs.append(runtime_checks.cost_row(group[0], sample, base, runner.count))
            findings.extend(runtime_checks.cost_findings(group[0], sample, base))
            return
        half = len(group) // 2
        visit(group[:half])
        visit(group[half:])

    visit(list(ids))
    return costs
