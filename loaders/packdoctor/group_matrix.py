"""Combinatorial group testing for single-mod, pairwise, and group runtime regressions in O(log N) pools."""

from hashlib import sha1
import json
import math

from checkup import check
from findings import finding, split_site
import runtime_checks
import scripts

FORMAT = "pack-doctor-matrix"


def bit_pools(ids):
    """Return 2*ceil(log2(N)) deterministic bit-slice pool definitions covering N >= 2 mods."""
    n = len(ids)
    if n < 2:
        return []
    bits = max(1, math.ceil(math.log2(n)))
    pools = []
    for b in range(bits):
        ones = [ids[i] for i in range(n) if (i >> b) & 1]
        zeros = [ids[i] for i in range(n) if not ((i >> b) & 1)]
        if zeros:
            pools.append((f"pool-b{b}-0", zeros))
        if ones:
            pools.append((f"pool-b{b}-1", ones))
    return pools


def _probe(eval_fn, subset, label, cache, runs, closure_fn):
    closed = tuple(sorted(closure_fn(subset)))
    key = frozenset(closed)
    if key not in cache:
        res = eval_fn(closed, label)
        passed, detail = res if isinstance(res, tuple) else (bool(res), "ok" if res else "failed")
        cache[key] = (passed, detail, closed)
        runs.append({
            "label": label, "requested": list(subset), "closed": list(closed),
            "passed": bool(passed), "detail": detail,
        })
    return cache[key]


def _minimal_witness(failing, eval_fn, cache, runs, closure_fn, max_steps=64):
    """Isolate one minimal failing subset W <= failing in |W| * ceil(log2(|failing|)) runs."""
    empty_ok, _, _ = _probe(eval_fn, (), "matrix-base", cache, runs, closure_fn)
    if not empty_ok:
        return ()
    fixed = []
    universe = list(failing)
    for _ in range(max_steps):
        if not universe:
            break
        ok, _, _ = _probe(eval_fn, fixed, "matrix-check", cache, runs, closure_fn)
        if not ok:
            break
        lo, hi = 1, len(universe)
        while lo < hi:
            mid = (lo + hi) // 2
            m_ok, _, _ = _probe(eval_fn, fixed + universe[:mid], "matrix-bisect", cache, runs, closure_fn)
            if m_ok:
                lo = mid + 1
            else:
                hi = mid
        essential = universe[lo - 1]
        fixed.append(essential)
        universe = universe[:lo - 1]
    # Confirm 1-minimality cleanly by dropping any redundant item pulled by transitive dependencies.
    witness = list(dict.fromkeys(fixed))
    for item in list(witness):
        rest = [x for x in witness if x != item]
        r_ok, _, _ = _probe(eval_fn, rest, "matrix-prune", cache, runs, closure_fn)
        if not r_ok:
            witness = rest
    return tuple(sorted(witness))


def _drop_with_dependents(mods, target, closure_fn):
    return tuple(x for x in mods if x != target and target not in closure_fn([x]))


def analyze(ids, eval_fn, closure_fn=None):
    """Run combinatorial pooling on IDS using EVAL_FN(closed_tuple, label) -> (passed, detail).
    Returns a behavior matrix dict isolating singletons, pairs, and group defects in sublinear runs."""
    ids = list(ids)
    closure_fn = closure_fn or (lambda s: set(s))
    cache, runs = {}, []
    if not ids:
        return _build_matrix(ids, [], [], [], [], runs)
    full_ok, full_detail, full_closed = _probe(eval_fn, ids, "matrix-full", cache, runs, closure_fn)
    pool_records = []
    for label, subset in bit_pools(ids):
        ok, detail, closed = _probe(eval_fn, subset, label, cache, runs, closure_fn)
        pool_records.append({
            "label": label, "requested": subset, "closed": list(closed), "passed": bool(ok), "detail": detail,
        })
    passing_union = set()
    for p in pool_records:
        if p["passed"]:
            passing_union.update(p["closed"])
    singles, pairs, groups = set(), set(), set()

    def record_witness(w):
        if len(w) == 1:
            singles.add(w[0])
        elif len(w) == 2:
            pairs.add(tuple(sorted(w)))
        elif len(w) >= 3:
            groups.add(tuple(sorted(w)))

    # Stage 2a: confirm any candidate never seen in a passing pool (catches all singletons in O(1) runs).
    for mid in ids:
        if mid not in passing_union:
            ok, _, closed = _probe(eval_fn, [mid], f"matrix-single-{mid}", cache, runs, closure_fn)
            if not ok:
                deps = [d for d in closed if d != mid]
                deps_ok = True if not deps else _probe(eval_fn, deps, "matrix-deps", cache, runs, closure_fn)[0]
                if deps_ok:
                    record_witness((mid,))

    # Stage 2b: peel failing sets using smallest unexplained pool / failing intersection / full remainder.
    pending = []
    rem_full = tuple(x for x in full_closed if not any(s in closure_fn([x]) for s in singles))
    if not rem_full or (not full_ok and _probe(eval_fn, rem_full, "matrix-rem", cache, runs, closure_fn)[0]):
        failing_pools = [p for p in pool_records if not p["passed"]]
    else:
        failing_pools = [p for p in pool_records if not p["passed"]]
        if len(failing_pools) >= 2:
            common = sorted(set.intersection(*(set(p["closed"]) for p in failing_pools)) - singles)
            if len(common) >= 2:
                pending.append(tuple(common))
        pending.append(rem_full)
    if not failing_pools and not pending and not full_ok:
        pending.append(rem_full)

    visited_seeds = set()
    while pending:
        seed = pending.pop(0)
        reduced = tuple(x for x in seed if not any(s in closure_fn([x]) for s in singles))
        if not reduced or reduced in visited_seeds:
            continue
        visited_seeds.add(reduced)
        rset = set(reduced)
        covered = [w for w in (pairs | groups) if set(w) <= rset]
        if covered:
            for member in covered[0]:
                branch = _drop_with_dependents(reduced, member, closure_fn)
                if branch and branch not in visited_seeds:
                    b_ok, _, _ = _probe(eval_fn, branch, "matrix-peel", cache, runs, closure_fn)
                    if not b_ok and len(pairs) + len(groups) < len(ids):
                        pending.append(branch)
            continue
        s_ok, _, _ = _probe(eval_fn, reduced, "matrix-seed", cache, runs, closure_fn)
        if s_ok:
            continue
        witness = _minimal_witness(reduced, eval_fn, cache, runs, closure_fn)
        if not witness:
            continue
        record_witness(witness)
        if len(witness) >= 2:
            for member in witness:
                branch = _drop_with_dependents(reduced, member, closure_fn)
                if branch and branch not in visited_seeds:
                    b_ok, _, _ = _probe(eval_fn, branch, "matrix-peel", cache, runs, closure_fn)
                    if not b_ok and len(pairs) + len(groups) < len(ids):
                        pending.append(branch)
        elif len(witness) == 1 and witness[0] not in singles:
            singles.add(witness[0])
            branch = _drop_with_dependents(reduced, witness[0], closure_fn)
            if branch:
                pending.append(branch)
    return _build_matrix(
        ids, pool_records, sorted(singles), sorted(pairs), sorted(groups), runs,
    )


def _build_matrix(ids, pools, singles, pairs, groups, runs):
    n = len(ids)
    pair_count = n * (n - 1) // 2
    run_count = len(runs)
    # Build per-mod behavior summary across runs
    outcomes = {}
    for mid in ids:
        if mid in singles:
            outcomes[mid] = "single-fail"
        elif any(mid in p for p in pairs):
            outcomes[mid] = "pair-fail"
        elif any(mid in g for g in groups):
            outcomes[mid] = "group-fail"
        else:
            outcomes[mid] = "ok"
    return {
        "format": FORMAT, "version": 1, "mods": ids,
        "modCount": n, "pairCount": pair_count, "poolCount": len(pools), "runCount": run_count,
        "sublinearRatio": round(run_count / pair_count, 3) if pair_count else 1.0,
        "pools": pools, "runs": runs,
        "isolatedSingles": [[m] for m in singles],
        "isolatedPairs": [list(p) for p in pairs],
        "isolatedGroups": [list(g) for g in groups],
        "outcomes": outcomes,
    }


def run_server_matrix(runner, ids, head, registry=None):
    """Execute combinatorial pooling against official server runner and return (matrix, findings, checks)."""
    boot_script = scripts.Inputs().script(head)
    detail_map = {}

    def eval_fn(closed, label):
        t = runner.trial(closed, boot_script, label)
        if runtime_checks.harness_problem(t):
            raise RuntimeError(f"harness refused matrix run: {runtime_checks.harness_problem(t)}")
        if not runtime_checks.booted(t):
            exc, msg, culprit, cls, method = runtime_checks.cause(t, runner.facts)
            reason = f"boot failed: {exc or 'crash'} {msg}".strip()
            detail_map[frozenset(closed)] = (reason, t, culprit, cls, method)
            return False, reason
        if runner.inspector and registry is not None:
            r_rows = scripts.registry(t.lines("r ")) or registry
            r_finds = runtime_checks.recipes(t, r_rows, runner.facts)
            if r_finds:
                reason = f"runtime recipe conflict: {r_finds[0]['title']}"
                detail_map[frozenset(closed)] = (reason, t, r_finds[0]["mod"], r_finds[0]["class"], r_finds[0]["method"])
                return False, reason
        return True, "booted ok"

    matrix = analyze(ids, eval_fn, runner.closure)
    findings = matrix_findings(matrix, detail_map, runner.closure, runner.facts)
    detail = (f"{matrix['runCount']} pooled runs vs {matrix['pairCount']} possible pairs; "
              f"{len(matrix['isolatedSingles'])} single(s), {len(matrix['isolatedPairs'])} pair(s), "
              f"{len(matrix['isolatedGroups'])} group(s) isolated")
    checks = [check("group-matrix", "crash", "Pair and group behaviour matrix by combinatorial pooling",
                    "runtime", "ran", detail)]
    return matrix, findings, checks


def matrix_findings(matrix, detail_map, closure_fn, facts=None):
    out = []
    for (single,) in matrix["isolatedSingles"]:
        key = frozenset(closure_fn([single]))
        reason, t, _, cls, method = detail_map.get(key, ("failed standalone runtime check", None, single, "-", "-"))
        if t is not None:
            _, _, _, caused_cls, caused_method = runtime_checks.cause(t, facts or {})
            if caused_cls != "-":
                cls, method = caused_cls, caused_method
        out.append(finding(
            "runtime.boot", "crash", "broken", single, f"isolated single-mod regression: {reason}",
            root=f"matrix:single:{single}", kind="runtime", cls=cls, method=method, mods=[single],
            evidence=[reason, "Isolated by combinatorial group testing across bit-slice pools."],
            repro={"mods": [single], "steps": [f"Run only {single} (with its dependencies) on the base variant."]},
            fix=f"Inspect {single} for the exception or missing requirement above."))
    for pair in matrix["isolatedPairs"]:
        a, b = sorted(pair)
        key = frozenset(closure_fn(pair))
        reason = detail_map[key][0] if key in detail_map else "mods pass alone but fail when combined"
        root = "matrix:pair:" + sha1(f"{a}\0{b}".encode()).hexdigest()[:10]
        for mod in (a, b):
            other = b if mod == a else a
            out.append(finding(
                "runtime.pair-regression", "crash", "broken", mod,
                f"pair regression with {other}: {reason}",
                root=root, kind="runtime", mods=[a, b],
                evidence=[f"{a} passes in isolation, {b} passes in isolation, together: {reason}"],
                repro={"mods": [a, b], "steps": [f"Run {a} and {b} together: {reason}."]},
                fix=f"Resolve the conflicting registration, class edit, or recipe between {a} and {b}."))
    for group in matrix["isolatedGroups"]:
        mods = sorted(group)
        key = frozenset(closure_fn(mods))
        reason = detail_map[key][0] if key in detail_map else "group fails only when all members are present"
        root = "matrix:group:" + sha1("\0".join(mods).encode()).hexdigest()[:10]
        for mod in mods:
            out.append(finding(
                "runtime.group-regression", "crash", "broken", mod,
                f"group regression ({len(mods)} mods): {reason}",
                root=root, kind="runtime", mods=mods,
                evidence=[f"Minimal failing group {', '.join(mods)}: {reason}"],
                repro={"mods": mods, "steps": [f"Boot {', '.join(mods)} together."]},
                fix="Separate or patch the interacting mods in this minimal group."))
    return out
