"""Static shaped crafting recipe conflict and wildcard-shadow checks across mods and official recipes."""

from collections import defaultdict
from hashlib import sha1
import json

from findings import finding, split_site
from pack_input import Pack
import registry

WILDCARD = -1


def shaped_conflicts(pack, facts, vanilla=None):
    """Detect duplicate, horizontally mirrored, or wildcard-shadowed shaped crafting recipes."""
    target = registry.era([u for units in facts.values() for u in units])
    v_units = registry.vanilla_facts(target, vanilla)
    v_holders = _vanilla_holders(v_units)
    recipes = _collect_vanilla_recipes(v_units, v_holders)
    for mod in pack.mods:
        if mod.loader:
            continue
        units = facts.get(mod.id, [])
        resolver = registry.Resolver(pack, mod.id, units)
        for unit in units:
            for raw in unit.get("shapedRecipes", ()):
                entry = _parse_recipe(mod.id, unit["unit"], raw, resolver, v_holders)
                if entry is not None:
                    recipes.append(entry)
    return _evaluate(recipes)


def _vanilla_holders(units):
    resolver = registry.Resolver(Pack("vanilla", [], [], {}), "minecraft", units)
    out = {}
    for unit in units:
        for field, claim in unit.get("holders", {}).items():
            num, _ = resolver.resolve(claim["value"])
            if num is not None:
                out[field] = num + (256 if claim["kind"] == "item" else 0)
    return out


def _collect_vanilla_recipes(units, v_holders):
    resolver = registry.Resolver(Pack("vanilla", [], [], {}), "minecraft", units)
    out = []
    for unit in units:
        for raw in unit.get("shapedRecipes", ()):
            entry = _parse_recipe("minecraft", unit["unit"], raw, resolver, v_holders)
            if entry is not None:
                out.append(entry)
    return out


def _resolve_ref(ref, resolver, v_holders):
    if not ref:
        return None
    dmg = int(ref.get("damage", 0))
    if dmg == 32767:
        dmg = WILDCARD
    if "id" in ref:
        num, _ = resolver.resolve(ref["id"])
        key = num if num is not None else "expr:" + json.dumps(ref["id"], sort_keys=True)
        return (key, dmg)
    if "field" in ref:
        field = ref["field"]
        if field in resolver.holders:
            held = resolver.holders[field]
            num, _ = resolver.resolve(held["value"])
            if num is not None:
                return (num + (256 if held["kind"] == "item" else 0), dmg)
        if field in v_holders:
            return (v_holders[field], dmg)
        return ("field:" + field, dmg)
    if "value" in ref:
        num, _ = resolver.resolve(ref["value"])
        if num is not None:
            return (num + (256 if ref.get("kind") == "item" else 0), dmg)
        return ("key:" + ref.get("key", "?"), dmg)
    return None


def _trim_grid(rows, mapping):
    width = max((len(r) for r in rows), default=0)
    if width == 0:
        return None
    grid = []
    for row in rows:
        cells = []
        for ch in row.ljust(width):
            if ch == " ":
                cells.append(None)
            elif ch in mapping:
                cells.append(mapping[ch])
            else:
                return None
        grid.append(cells)
    while grid and all(c is None for c in grid[0]):
        grid.pop(0)
    while grid and all(c is None for c in grid[-1]):
        grid.pop()
    if not grid:
        return None
    left = min(i for r in grid for i, c in enumerate(r) if c is not None)
    right = max(i for r in grid for i, c in enumerate(r) if c is not None)
    return tuple(tuple(r[left:right + 1]) for r in grid)


def _mirror(grid):
    return tuple(tuple(reversed(row)) for row in grid)


def _parse_recipe(mod_id, unit_id, raw, resolver, v_holders):
    mapping = {}
    for ch, ref in raw.get("key", {}).items():
        cell = _resolve_ref(ref, resolver, v_holders)
        if cell is None or len(ch) != 1:
            return None
        mapping[ch] = cell
    grid = _trim_grid(raw.get("rows", ()), mapping)
    if not grid:
        return None
    mirror = _mirror(grid)
    canonical = min(_grid_key(grid), _grid_key(mirror))
    items = tuple(sorted(str(c[0]) for row in grid for c in row if c is not None))
    return {
        "mod": mod_id, "unit": unit_id, "site": raw.get("site", "-"), "owner": raw.get("owner", "-"),
        "rows": raw.get("rows", ()), "grid": grid, "mirror": mirror,
        "dims": (len(grid), len(grid[0])), "items": items,
        "output": _resolve_ref(raw.get("output"), resolver, v_holders),
        "canonical": canonical, "pattern_sig": _grid_key(_shape_only(grid), _shape_only(mirror)),
    }


def _shape_only(grid):
    return tuple(tuple(None if c is None else (c[0], 0) for c in row) for row in grid)


def _grid_key(grid, alt=None):
    base = tuple(tuple(("", 0) if c is None else (str(c[0]), c[1]) for c in row) for row in grid)
    if alt is not None:
        other = tuple(tuple(("", 0) if c is None else (str(c[0]), c[1]) for c in row) for row in alt)
        base = min(base, other)
    return base


def _align(g1, g2):
    """Return None if disjoint, 'exact' if identical, or 'shadow' if wildcard -1 overlaps specific damage."""
    shadow = False
    for r1, r2 in zip(g1, g2):
        for c1, c2 in zip(r1, r2):
            if (c1 is None) != (c2 is None):
                return None
            if c1 is None:
                continue
            if str(c1[0]) != str(c2[0]):
                return None
            if c1[1] != c2[1]:
                if WILDCARD in (c1[1], c2[1]):
                    shadow = True
                else:
                    return None
    return "shadow" if shadow else "exact"


def _match(r1, r2):
    direct = _align(r1["grid"], r2["grid"])
    if direct is not None:
        return direct, False
    mirrored = _align(r1["grid"], r2["mirror"])
    if mirrored is not None:
        return mirrored, True
    return None, False


def _fmt_cell(cell):
    key, dmg = cell
    return f"{key}:*" if dmg == WILDCARD else (str(key) if dmg == 0 else f"{key}:{dmg}")


def _fmt_recipe(entry):
    grid_text = " / ".join(repr(r) for r in entry["rows"])
    out = _fmt_cell(entry["output"]) if entry["output"] else "?"
    return f"{entry['mod']} ({grid_text} -> {out} at {entry['site']})"


def _evaluate(recipes):
    buckets = defaultdict(list)
    for rec in recipes:
        buckets[(rec["dims"], rec["items"])].append(rec)
    hits_by_mod_rec = defaultdict(list)
    for group in buckets.values():
        if len(group) < 2:
            continue
        for i, r1 in enumerate(group):
            for r2 in group[i + 1:]:
                if r1["mod"] == r2["mod"]:
                    continue
                if r1["mod"] == "minecraft" and r2["mod"] == "minecraft":
                    continue
                kind, mirrored = _match(r1, r2)
                if kind is None:
                    continue
                hits_by_mod_rec[id(r1)].append((r1, r2, kind, mirrored))
                hits_by_mod_rec[id(r2)].append((r2, r1, kind, mirrored))
    return _emit_findings(hits_by_mod_rec)


def _emit_findings(hits_by_mod_rec):
    out = []
    seen = set()
    for entries in hits_by_mod_rec.values():
        rec = entries[0][0]
        if rec["mod"] == "minecraft":
            continue
        exact_partners = [e for e in entries if e[2] == "exact"]
        shadow_partners = [e for e in entries if e[2] == "shadow"]
        if exact_partners:
            key = ("exact", rec["mod"], rec["site"], rec["canonical"])
            if key not in seen:
                seen.add(key)
                out.append(_build_finding(rec, exact_partners, "exact"))
        if shadow_partners:
            key = ("shadow", rec["mod"], rec["site"], rec["pattern_sig"])
            if key not in seen:
                seen.add(key)
                out.append(_build_finding(rec, shadow_partners, "shadow"))
    return sorted(out, key=lambda f: (f["mod"], f["check"], f["root"]))


def _build_finding(rec, partners, kind):
    cls, method = split_site(rec["site"])
    mods = sorted({rec["mod"], *(p[1]["mod"] for p in partners if p[1]["mod"] != "minecraft")})
    vanilla = any(p[1]["mod"] == "minecraft" for p in partners)
    mirrored = any(p[3] for p in partners)
    others = [p[1] for p in partners]
    check_id = "recipes.shaped-conflict" if kind == "exact" else "recipes.shaped-shadow"
    digest = sha1(json.dumps(rec["canonical"] if kind == "exact" else rec["pattern_sig"]).encode()).hexdigest()[:10]
    root = f"shaped:{digest}" if kind == "exact" else f"shaped-shadow:{digest}"
    pattern = " / ".join(rec["rows"])
    if kind == "exact":
        title = ("shaped recipe overrides official crafting pattern" if vanilla and len(mods) == 1
                 else f"shaped recipe {pattern!r} collides across {len(mods)} mods")
        note = "The later registered recipe shadows earlier outputs for the same crafting grid"
        if mirrored:
            note += " (including horizontal mirror symmetry)"
    else:
        title = ("shaped recipe shadows or is shadowed by official wildcard pattern" if vanilla and len(mods) == 1
                 else f"shaped recipe {pattern!r} shares a wildcard-shadowed pattern")
        note = "A bare Block or wildcard (-1) ingredient overlaps a subtype-specific ItemStack on the same grid"
    evidence = [f"this recipe: {_fmt_recipe(rec)}"]
    evidence += [f"conflicts with: {_fmt_recipe(o)}" for o in sorted(others, key=lambda x: (x["mod"], x["site"]))]
    evidence.append(note + ".")
    return finding(
        check_id, "recipes", "warning", rec["mod"], title, root=root, cls=cls, method=method, mods=mods,
        evidence=evidence,
        repro={"mods": mods, "steps": [
            f"Install {' and '.join(mods)} together and craft pattern {' / '.join(rec['rows'])}.",
            "Only the winning recipe's output stack is craftable."]},
        fix="Change the crafting grid pattern or substitute a distinct ingredient/subtype in one of the recipes.")
