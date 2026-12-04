"""Client runtime checks through ClientLockstep: boot, triage, scripted smoke, and optional Mesa render."""

from pathlib import Path
import tempfile

from checkup import check
import client_render
import client_trial
from doctor import minimize
from facts import ROOT, pack_facts
from findings import finding
import runtime_checks
import scripts


def _mods_of(pack):
    return [m.id for m in pack.mods if not m.loader]


def _client_runner(pack, facts, out, ticks):
    overlays = {m.id for m in pack.mods if any(u.get("overrides") for u in facts.get(m.id, []))}
    cache, count = {}, 0

    class ClientRunner:
        def closure(self, ids):
            chosen, pending = set(), list(ids)
            while pending:
                name = pending.pop()
                if name not in chosen:
                    chosen.add(name)
                    pending.extend(pack.mod(name).requires)
            return chosen

        def trial(self, ids, script, label):
            nonlocal count
            closed = self.closure(ids)
            key = (frozenset(closed), script)
            if key not in cache:
                count += 1
                chosen = [m for m in pack.mods if m.id in closed and not m.loader]
                as_pack = {"mods": {m.id: {"archive": str(m.archive), "sha256": m.sha256,
                                           "requires": m.requires, "overlay": m.id in overlays}
                                    for m in chosen},
                           "order": [m.id for m in chosen], "config": pack.config}
                cache[key] = client_trial.run(pack.base, as_pack, out / f"{count:03d}-{label}", script)
                print(f"  client run {count} {label}: rc={cache[key].returncode} "
                      f"{cache[key].seconds:.0f}s {len(closed)} mods", flush=True)
            return cache[key]

    return ClientRunner(), lambda: count


def smoke_script(base, registry, ids, ticks, game=None):
    """Build a client-script 2 smoke touching registered mod blocks, items, entities, and frame rendering."""
    head = client_trial.header(base, ticks, game)
    mine = [r for r in registry if r["ns"] in ids]
    ops = [
        "@ 0 fill -4 22 -4 4 23 4 1 0",
        "@ 0 fill -4 24 -4 4 28 4 0 0",
        "@ 0 tp 0.5 24 0.5",
        "@ 0 look 0.0 20.0",
    ]
    blocks = [r for r in mine if r["kind"] == "block"]
    for i, r in enumerate(blocks[:16]):
        ops.append(f"@ 0 set {2 * (i % 4) - 3} 24 {2 * (i // 4) + 1} {r['ns']}:{r['key']} 0")
    items = [r for r in mine if r["kind"] == "item" and r["id"] is not None]
    for slot, r in enumerate(items[:9]):
        ops.append(f"@ 0 give {slot} {r['ns']}:{r['key']} 1 0")
    entities = [f"{r['ns']}:{r['key']}" for r in mine if r["kind"] == "entity"]
    for i, ent in enumerate(entities[:8]):
        ops.append(f"@ 0 spawn {ent} {2 * i - 2} 24 -2")
    ops.append("@ 2 key h1 down")
    ops.append("@ 3 key h1 up")
    return "\n".join(head + ops) + "\n"


def _client_booted(trial, expected_ticks):
    if trial.returncode != 0:
        return False
    t_lines = trial.lines("t ")
    if not t_lines:
        return False
    return int(t_lines[-1].split()[1]) >= max(1, expected_ticks - 1)


def _agreement(server_rows, client_rows):
    """Compare live server vs client registry rows across non-minecraft namespaces."""
    srv = {(r["ns"], r["kind"], r["class"]): r for r in server_rows if r["ns"] != "minecraft"}
    cli = {(r["ns"], r["kind"], r["class"]): r for r in client_rows if r["ns"] != "minecraft"}
    out = []
    for key, s_row in sorted(srv.items()):
        c_row = cli.get(key)
        if c_row is None or s_row["id"] == c_row["id"] or s_row["kind"] == "tile":
            continue
        out.append(finding(
            "runtime.client-agreement", "network", "broken", s_row["ns"],
            f"live {s_row['kind']} {s_row['key']} is {s_row['id']} on server and {c_row['id']} on client",
            root=f"live-agree:{s_row['ns']}:{s_row['kind']}:{s_row['class']}", kind="runtime",
            evidence=[f"server trace id={s_row['id']}", f"client trace id={c_row['id']}"],
            repro={"mods": [s_row["ns"]], "steps": ["Boot server and client packs: live registry lines disagree."]},
            fix="Align the block/item config ids between server and client packs."))
    return out


def run(pack, args, server_registry=None):
    """Run ClientLockstep boot, triage, scripted smoke (render frames), agreement, and optional Mesa render."""
    base = getattr(args, "client_base", None) or pack.base
    if not base:
        raise ValueError("client runtime checks need --base or --client-base VARIANT")
    if pack.base != base:
        from pack_input import Pack
        pack = Pack(pack.name, pack.mods, pack.order, pack.config, base)
    facts = pack_facts(pack)
    root = Path(tempfile.mkdtemp(prefix="client-runtime-", dir=ROOT / "local/pack-doctor"))
    ticks = getattr(args, "ticks", 40)
    runner, get_count = _client_runner(pack, facts, root, ticks)
    ids = _mods_of(pack)
    findings, checks = [], []

    boot_ticks = 4
    boot_script = "\n".join(client_trial.header(base, boot_ticks)) + "\n"
    boot = runner.trial(ids, boot_script, "boot")
    refused = runtime_checks.harness_problem(boot)
    if refused:
        raise RuntimeError(f"client harness refused the run: {refused} (see {boot.log})")
    if not _client_booted(boot, boot_ticks):
        cause = runtime_checks.cause(boot, facts)

        def fails(sel):
            t = runner.trial([ids[i] for i in sel], boot_script, "triage")
            return not _client_booted(t, boot_ticks) and runtime_checks.cause(t, facts) == cause

        culprits = [ids[i] for i in minimize(len(ids), fails, prove_smallest=False)]
        if not culprits:
            culprits = ids or [pack.name]
        exc, msg, mod_name, cls, method = cause
        for mod in culprits:
            findings.append(finding(
                "runtime.client-boot", "crash", "broken", mod,
                f"client does not boot: {exc or 'exit ' + str(boot.returncode)} {msg}".strip(),
                root=f"client-boot:{mod}", kind="runtime", cls=cls, method=method, mods=culprits,
                evidence=boot.log_text().splitlines()[-12:],
                repro={"mods": culprits, "steps": [f"Run ClientLockstep on {base} with {', '.join(culprits)}."]},
                fix="Inspect the client exception and ensure client/universal jars and configs match the base."))
        checks.append(check("client-boot", "crash", "Boot pack on the official client through ClientLockstep",
                            "runtime", "ran", f"client boot failed; isolated {', '.join(culprits)}"))
        return findings, checks

    checks.append(check("client-boot", "crash", "Boot pack on the official client through ClientLockstep",
                        "runtime", "ran", f"{boot_ticks} ticks ok ({get_count()} run)"))
    client_rows = scripts.registry(boot.lines("r "))
    if server_registry:
        agree = _agreement(server_registry, client_rows)
        findings += agree
        checks.append(check("client-agreement", "network", "Live client vs server registry agreement",
                            "runtime", "ran", f"{len(agree)} mismatch(es)"))

    smoke_s = smoke_script(base, client_rows, ids, max(16, ticks))
    smoke = runner.trial(ids, smoke_s, "smoke")
    if not _client_booted(smoke, max(16, ticks)):
        exc, msg, mod_name, cls, method = runtime_checks.cause(smoke, facts)
        findings.append(finding(
            "runtime.client-smoke", "crash", "broken", mod_name if mod_name != "-" else pack.name,
            f"client smoke failed: {exc or 'exit ' + str(smoke.returncode)} {msg}".strip(),
            root="client-smoke", kind="runtime", cls=cls, method=method,
            evidence=smoke.log_text().splitlines()[-12:],
            fix="Check mod rendering, tile-entity rendering, or tick exceptions under ClientLockstep."))
        checks.append(check("client-smoke", "crash", "Scripted client smoke with rendered frames",
                            "runtime", "failed"))
    else:
        checks.append(check("client-smoke", "crash", "Scripted client smoke with rendered frames",
                            "runtime", "ran", f"{max(16, ticks)} rendered frames ok"))

    if getattr(args, "render", False):
        mod_block_ids = [r["id"] for r in client_rows if r["ns"] in ids and r["kind"] == "block" and r["id"]]
        r_findings, r_checks, _ = client_render.run(pack, base, root / "render", mod_block_ids, facts)
        findings += r_findings
        checks += r_checks
    else:
        checks.append(check("client-render", "render", "Offscreen Mesa scene rendering",
                            "runtime", "skipped", "pass --render to render Mesa offscreen scenes"))
    return findings, checks
