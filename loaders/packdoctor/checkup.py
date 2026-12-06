"""The static checkup of one pack: facts, every static check, mod summaries and the check list."""

from pathlib import Path

import dependency_checks
from classmap import block_array_limit, resolve_classes
from facts import pack_facts
from findings import finding, split_site
import recipe_checks
from registry import pack_tables
import static_checks

STATIC_CHECKS = [
    ("registry", "registry", "Block, item, entity and TileEntity id tables"),
    ("network-ids", "network", "Packet and ModLoaderMP entity ids"),
    ("smelting", "recipes", "Furnace inputs registered by more than one mod"),
    ("shaped-recipes", "recipes", "Shaped crafting grid patterns and ingredients"),
    ("base-classes", "class-overlap", "Official classes replaced by more than one archive"),
    ("mixins", "class-overlap", "Mixin methods changed by more than one mod"),
    ("dependencies", "dependencies", "Missing dependencies and load order"),
    ("java-level", "dependencies", "Class file level against the pack's Java"),
    ("tiers", "dependencies", "Mod-surface tier from the census and evidence PINs"),
]


def agreement(server_tables, client_tables):
    """Client and server archives of one mod must assign the same ids."""
    out = []
    for mod, rows in sorted(server_tables.items()):
        other = {(r["kind"], r["key"]): r for r in client_tables.get(mod, [])}
        for row in rows:
            twin = other.get((row["kind"], row["key"]))
            if twin is None or twin["id"] == row["id"] or row["kind"] == "tile":
                continue
            cls, method = split_site(row["site"])
            out.append(finding("network.side-agreement", "network", "broken", mod,
                               f"{row['kind']} {row['key']} is {row['id']} on the server and {twin['id']} on the client",
                               root=f"agree:{mod}:{row['kind']}:{row['key']}", cls=cls, method=method,
                               evidence=[f"server: {row['how']}", f"client: {twin['how']}"],
                               repro={"steps": ["Join the server with the client pack and place or spawn it: the client "
                                                "shows another block, item or entity."]},
                               fix="Give the client and the server the same config values."))
    return out


def mod_rows(pack, facts, tiers, findings):
    rows = []
    for mod in pack.mods:
        if mod.loader:
            continue
        units = facts.get(mod.id, [])
        top = units[0] if units else {}
        authors = [mod.author] if mod.author else sorted({a for u in units for a in u["authors"]})
        major = max((u["java"]["max"] for u in units), default=0)
        rows.append({"id": mod.id, "authors": authors, "archive": Path(mod.archive).name, "sha256": mod.sha256,
                     "version": top.get("version", "-"), "format": top.get("format", "-"),
                     "loader": top.get("loader", "-"), "side": mod.side or top.get("side", "-"),
                     "java": dependency_checks.java_level(major), **tiers[mod.id]})
    return rows


def check(ident, category, title, kind="static", status="ran", detail=""):
    return {"id": ident, "kind": kind, "category": category, "title": title, "status": status, "detail": detail}


LOADERS = {"ModLoader", "ModLoaderMp", "Forge", "fabricloader", "stationapi"}
SUPPORT = {"loader", "runtime-lib", "bundled-lib", "loader-module", "agent", "resource-pack", "asset-patch"}


def mark_providers(pack, facts):
    """Pure loaders, runtime libraries, agents, and asset packs provide for mods and are not checked as mods;
    patch archives and API mods with entrypoints or own classes stay checked."""
    for mod in pack.mods:
        units = facts.get(mod.id, [])
        if mod.loader or not units:
            continue
        top = [u for u in units if not u["parent"]]
        provides = {p for u in top for p in u["provides"]}
        has_entry = any(p.startswith(("mod:", "forge:")) for p in provides)
        has_classes = any(u["classes"] or u["overrides"] for u in units)
        if all(u["role"] in SUPPORT for u in top) or (provides & LOADERS and not has_entry) or not has_classes:
            mod.loader = True


def java_default(pack, facts):
    """Fabric and StationAPI packs run on Java 17; ModLoader, Forge and mixed packs on Java 8."""
    tops = [u for m in pack.mods if not m.loader for u in facts.get(m.id, []) if not u["parent"]]
    return 61 if tops and all(u["format"].startswith(("fabric", "stationapi")) for u in tops) else 52


def run(pack, java=None, client=None, vanilla=None):
    """(findings, mods, checks, era) for PACK; CLIENT is the client pack of the same mods."""
    facts = pack_facts(pack, vanilla)
    mark_providers(pack, facts)
    java = java or java_default(pack, facts)
    classmap = resolve_classes(pack, facts)
    block_limit = block_array_limit(pack, classmap)
    tables, vanilla_rows, target = pack_tables(pack, facts, vanilla, classmap)
    findings = static_checks.registry(tables, vanilla_rows, block_limit)
    findings += recipe_checks.shaped_conflicts(pack, facts, vanilla)
    findings += static_checks.overlaps(pack, facts, classmap)
    findings += static_checks.mixins(pack, facts)
    findings += dependency_checks.dependencies(pack, facts)
    findings += dependency_checks.java(pack, facts, java)
    checks = [check(c, cat, t) for c, cat, t in STATIC_CHECKS]
    if not vanilla_rows:
        checks[0]["detail"] = "official JAR absent: collisions with vanilla ids are not checked"
    elif block_limit is not None:
        checks[0]["detail"] = f"block ids 1..{block_limit}"
    if client is not None:
        client_facts = pack_facts(client, vanilla)
        mark_providers(client, client_facts)
        client_map = resolve_classes(client, client_facts)
        findings += agreement(tables, pack_tables(client, client_facts, vanilla, client_map)[0])
        checks.append(check("side-agreement", "network", "Client and server archives assign the same ids"))
    tiers = dependency_checks.tiers(pack)
    return findings, mod_rows(pack, facts, tiers, findings), checks, target
