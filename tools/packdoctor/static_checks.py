"""Checks that read the archives only: ID tables, class overwrites, Mixin targets, dependencies and Java level."""

from collections import defaultdict

from findings import finding, split_site

KIND_CATEGORY = {"block": "registry", "item": "registry", "entity": "registry", "tile": "registry",
                 "packet": "network", "entity-mp": "network", "smelting": "recipes"}
KIND_LABEL = {"block": "block", "item": "item", "entity": "entity", "tile": "TileEntity", "packet": "packet",
              "entity-mp": "ModLoaderMP entity", "smelting": "furnace input"}
IMPACT = {
    "block": "Beta throws 'Slot already occupied' from the Block constructor, so the game does not start.",
    "item": "The later Item replaces the earlier one in Item.itemsList; saved stacks turn into the other mod's item.",
    "entity": "EntityList maps the id to the later class; saved entities of one mod load as the other's.",
    "tile": "TileEntity.addMapping throws on a duplicate id, so the game does not start.",
    "packet": "Packet.addIdClassMapping throws on a duplicate id, so the game does not start.",
    "entity-mp": "Clients spawn the wrong entity for one of the mods.",
    "smelting": "The later AddSmelting call replaces the earlier furnace recipe.",
}
SEVERE = {"smelting": "warning"}
LIMITS = {"block": (1, 255), "item": (256, 31999), "packet": (0, 255), "entity-mp": (1, 255)}


def registry(tables, vanilla):
    """Collisions between mods, with the official JAR, and ids outside the game's arrays."""
    out = []
    groups = defaultdict(list)
    for rows in tables.values():
        for row in rows:
            if row["id"] is not None:
                groups[(row["kind"], row["id"])].append(row)
            elif row["kind"] == "tile":
                groups[("tile", row["key"])].append(row)
    taken = {(r["kind"], r["id"] if r["kind"] != "tile" else r["key"]) for r in vanilla}
    for (kind, ident), rows in sorted(groups.items(), key=lambda item: str(item[0])):
        label = KIND_LABEL[kind]
        mods = sorted({r["mod"] for r in rows})
        vanilla_hit = (kind, ident) in taken
        if len(rows) < 2 and not vanilla_hit:
            continue
        severity = SEVERE.get(kind, "broken")
        root = f"{kind}:{ident}"
        owners = ", ".join(f'{r["mod"]} ({r["key"]}, {r["how"]})' for r in rows)
        for row in rows:
            others = [m for m in mods if m != row["mod"]] + (["minecraft"] if vanilla_hit else [])
            cls, method = split_site(row["site"])
            title = (f"{label} id {ident} is also used by the official game" if vanilla_hit and len(rows) < 2
                     else f"{label} id {ident} is claimed {len(rows) + vanilla_hit} times")
            out.append(finding(
                f"registry.{kind}-collision", KIND_CATEGORY[kind], severity, row["mod"], title, root=root,
                cls=cls, method=method, mods=mods,
                evidence=[f"claims: {owners}" + ("; official JAR" if vanilla_hit else ""), IMPACT[kind]],
                repro={"mods": sorted(set(mods)), "steps": [
                    f"Install only {', '.join(sorted(set(mods)))} with this pack's config files.",
                    "Run pack-doctor check on that pack: the collision is reported again."]},
                fix=fix(row, label, ident, others)))
    for rows in tables.values():
        for row in rows:
            low, high = LIMITS.get(row["kind"], (None, None))
            if row["id"] is None or low is None or low <= row["id"] <= high:
                continue
            cls, method = split_site(row["site"])
            out.append(finding(f"registry.{row['kind']}-range", KIND_CATEGORY[row["kind"]], "broken", row["mod"],
                               f"{KIND_LABEL[row['kind']]} id {row['id']} is outside {low}..{high}",
                               root=f"range:{row['mod']}:{row['kind']}:{row['key']}", cls=cls, method=method,
                               evidence=[f"{row['key']}: {row['how']}", "The game's id arrays end at the limit."],
                               fix=f"Choose an id between {low} and {high}."))
    return out


def fix(row, label, ident, others):
    users = f" ({', '.join(others)} also {'uses' if len(others) == 1 else 'use'} {ident})" if others else ""
    if row["kind"] == "tile":
        return f"Give {row['key']} a TileEntity id string unique to the mod, such as one prefixed with its name{users}."
    where = ("; read it from an MLProp or config entry so packs can move it" if row["how"] == "literal"
             else "; change the config entry in the pack")
    return f"Move {row['key']} to a free {label} id{users}{where}."


def overlaps(pack, facts):
    """Archives that replace the same official class (the ModLoader base-edit conflict) or ship the same class."""
    out = []
    order = {name: index for index, name in enumerate(pack.order)}
    owners = defaultdict(list)
    shipped = defaultdict(list)
    for mod in pack.mods:
        for unit in facts.get(mod.id, []):
            for row in unit["overrides"]:
                owners[row["class"]].append((mod, row["sha256"]))
            for name in unit["classes"]:
                shipped[name].append(mod)
    for cls, rows in sorted(owners.items()):
        mods = sorted({m.id for m, _ in rows if not m.loader})
        if len({m.id for m, _ in rows}) < 2 or not mods:
            continue
        rows.sort(key=lambda r: order.get(r[0].id, 0))
        winner = rows[-1][0].id
        different = len({digest for _, digest in rows}) > 1
        loader_only = sum(not m.loader for m, _ in rows) < 2
        severity = "info" if not different else "warning" if loader_only else "broken"
        names = ", ".join(f"{m.id}{' (loader)' if m.loader else ''}" for m, _ in rows)
        for mod in mods:
            out.append(finding(
                "class-overlap.base-class", "class-overlap", severity, mod,
                f"replaces official class {cls} that {len(rows) - 1} other archive(s) also replace",
                root=f"base:{cls}", cls=cls.replace("/", "."), mods=[m.id for m, _ in rows],
                evidence=[f"replaced by: {names}", f"install order makes {winner} win",
                          "different bytes" if different else "identical bytes"],
                repro={"mods": [m.id for m, _ in rows], "steps": ["Install the listed archives in pack order.",
                       f"Only {winner}'s copy of {cls} survives; the others' edits to it are lost."]},
                fix=("Merge the edits into one copy, or move the change to a ModLoader hook or Mixin instead of "
                     "a base-class edit." if different else "No action needed: the copies are the same.")))
    for name, mods in sorted(shipped.items()):
        ids = sorted({m.id for m in mods if not m.loader})
        if len(ids) < 2:
            continue
        for mod in ids:
            out.append(finding("class-overlap.duplicate-class", "class-overlap", "warning", mod,
                               f"ships class {name} that {len(ids) - 1} other mod(s) ship too", root=f"dup:{name}",
                               cls=name.replace("/", "."), mods=ids, evidence=[f"shipped by: {', '.join(ids)}"],
                               fix="Move the class into the mod's own package, or depend on one shared library."))
    return out


def mixins(pack, facts):
    """Mixin targets several mods change: overwrites collide; injections into one method stack."""
    out = []
    methods = defaultdict(list)
    for mod in pack.mods:
        for unit in facts.get(mod.id, []):
            for row in unit["mixins"]:
                if row["kind"] != "class":
                    methods[(row["target"], row["method"])].append((mod.id, row))
    for (target, method), rows in sorted(methods.items()):
        mods = sorted({m for m, _ in rows})
        if len(mods) < 2:
            continue
        kinds = {r["kind"] for _, r in rows}
        overwrites = sum(r["kind"] == "overwrite" for _, r in rows)
        severity = ("broken" if overwrites >= 2 or (overwrites and len(kinds) > 1)
                    else "warning" if "redirect" in kinds else "info")
        for mod, row in rows:
            out.append(finding("class-overlap.mixin-target", "class-overlap", severity, mod,
                               f"{row['kind']} on {target.replace('/', '.')}#{method} shared with "
                               f"{len(mods) - 1} other mod(s)", root=f"mixin:{target}#{method}",
                               cls=row["mixin"].split("#")[0].replace("/", "."), method=row["mixin"].split("#")[-1],
                               mods=mods, evidence=[f"{m}: {r['kind']}" for m, r in rows],
                               fix="Replace the @Overwrite with an injector, or agree on one owner of the method."
                               if overwrites else "Check that the injections still compose when both mods load."))
    return out
