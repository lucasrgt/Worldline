"""Findings, their stable ids, categories, severities and the per-mod verdict."""

from hashlib import sha256

CATEGORIES = {
    "render": "Render",
    "saves": "Save and NBT",
    "worldgen": "Worldgen",
    "registry": "Registry and IDs",
    "class-overlap": "Class overlap and mixins",
    "network": "Network and multiplayer",
    "recipes": "Recipes",
    "performance": "Performance",
    "crash": "Crash and boot",
    "dependencies": "Dependencies and Java level",
}
SEVERITIES = ("broken", "warning", "info")
PREFIX = {"registry": "REG", "class-overlap": "CLS", "dependencies": "DEP", "network": "NET", "recipes": "RCP",
          "performance": "PRF", "crash": "BOOT", "saves": "SAV", "worldgen": "GEN", "render": "RND"}


def finding(check, category, severity, mod, title, *, root, kind="static", cls="-", method="-", evidence=(),
            repro=None, fix="", mods=()):
    """One finding for one mod. ROOT names the cause; findings that share it are related across mods."""
    assert category in CATEGORIES and severity in SEVERITIES and kind in ("static", "runtime")
    digest = sha256("\0".join((check, mod, root)).encode()).hexdigest()[:10]
    return {
        "id": f"PD-{PREFIX[category]}-{digest}",
        "check": check,
        "kind": kind,
        "category": category,
        "severity": severity,
        "mod": mod,
        "mods": sorted(set(mods) | {mod}),
        "title": title,
        "class": cls,
        "method": method,
        "evidence": list(evidence),
        "repro": repro,
        "fix": fix,
        "root": sha256(root.encode()).hexdigest()[:16],
        "related": [],
    }


def link(findings):
    by_root = {}
    for item in findings:
        by_root.setdefault(item["root"], []).append(item["id"])
    for item in findings:
        item["related"] = sorted(i for i in by_root[item["root"]] if i != item["id"])
    findings.sort(key=lambda f: (SEVERITIES.index(f["severity"]), f["category"], f["mod"], f["id"]))
    return findings


def verdict(mod, findings):
    levels = {f["severity"] for f in findings if f["mod"] == mod}
    return "broken" if "broken" in levels else "warning" if "warning" in levels else "ok"


def split_site(site):
    """A bytecode site class#method(desc) as (class, method)."""
    if "#" in site:
        cls, method = site.split("#", 1)
        return cls.replace("/", "."), method
    return site, "-"
