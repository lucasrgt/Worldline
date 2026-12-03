"""Dependencies, load order, the Java level each archive needs and each mod's mod-surface tier."""

import csv
from pathlib import Path
import re

from facts import ROOT
from findings import finding

APIS = ("ModLoader", "ModLoaderMp", "Forge", "PlayerAPI", "ShockAhPI", "GuiAPI", "IDResolver", "OverrideAPI",
        "CodeChickenCore")
BUILTIN = {"fabric:minecraft", "fabric:java", "fabric:fabricloader", "fabric:fabric-loader"}
JAVA = {45: "1.1", 46: "1.2", 47: "1.3", 48: "1.4", 49: "5", 50: "6", 51: "7", 52: "8"}


def java_level(major):
    return JAVA.get(major, str(major - 44)) if major else "-"


def provided(pack, facts):
    names = {}
    for mod in pack.mods:
        for unit in facts.get(mod.id, []):
            for item in unit["provides"]:
                names.setdefault(item, mod.id)
                if not item.startswith(("mod:", "forge:")) and ":" not in item:
                    names.setdefault("fabric:" + item, mod.id)
        names.setdefault("pack:" + mod.id, mod.id)
    return names


def dependencies(pack, facts):
    out = []
    names = provided(pack, facts)
    rank = {name: index for index, name in enumerate(pack.order)}
    for kind, mod, detail in pack.problems:
        out.append(finding(f"dependencies.{kind}", "dependencies", "warning", mod or "pack", detail,
                           root=f"problem:{kind}:{mod}:{detail}", fix="Correct the pack manifest."))
    for mod in pack.mods:
        if mod.loader:
            continue
        wanted = {("pack:" + r, "manifest") for r in mod.requires}
        for unit in facts.get(mod.id, []):
            wanted |= {(r, "metadata") for r in unit["requires"] if r not in BUILTIN}
            for dep in unit["dependencies"]:
                if dep in APIS:
                    wanted.add((dep, "bytecode"))
                elif dep.startswith("mod:"):
                    wanted.add(("mod:" + dep[4:].rsplit(".", 1)[-1], "isModLoaded"))
        for name, source in sorted(wanted):
            provider = names.get(name)
            label = name.split(":", 1)[-1]
            if provider is None:
                soft = source == "isModLoaded"
                out.append(finding(
                    "dependencies.missing", "dependencies", "info" if soft else "broken", mod.id,
                    f"{'optional ' if soft else ''}dependency {label} is not in the pack", root=f"dep:{mod.id}:{name}",
                    evidence=[f"declared by {source}"],
                    fix=f"Add {label} to the pack." if not soft else "Nothing to do unless the integration is wanted."))
            elif provider != mod.id and source != "isModLoaded" and rank.get(provider, -1) > rank.get(mod.id, -1):
                out.append(finding("dependencies.order", "dependencies", "warning", mod.id,
                                   f"loads before its dependency {provider}", root=f"order:{mod.id}:{provider}",
                                   evidence=[f"pack order puts {mod.id} at {rank[mod.id] + 1} and {provider} at "
                                             f"{rank[provider] + 1}"],
                                   fix=f"Move {mod.id} after {provider} in the pack order."))
    return out


def java(pack, facts, runtime_major):
    out = []
    for mod in pack.mods:
        units = facts.get(mod.id, [])
        if mod.loader or not units:
            continue
        top = max(units, key=lambda u: u["java"]["max"])
        major = top["java"]["max"]
        mixed = sorted({int(k) for u in units for k in u["java"]["counts"]})
        if major > runtime_major:
            out.append(finding("dependencies.java-level", "dependencies", "broken", mod.id,
                               f"needs Java {java_level(major)}, the pack runs Java {java_level(runtime_major)}",
                               root=f"java:{mod.id}", cls=top["java"]["class"].replace("/", "."),
                               evidence=[f"class file major {major} in {top['java']['class']}",
                                         "majors in the archive: " + ", ".join(map(str, mixed))],
                               repro={"steps": [f"Start the pack on Java {java_level(runtime_major)}: the class fails "
                                                "with UnsupportedClassVersionError."]},
                               fix=f"Build with --release {java_level(runtime_major)}, or ship the pack with "
                                   f"Java {java_level(major)}."))
    return out


def census_rows():
    """(by sha256, by archive name): (total, uncovered) per mod from the local census reports."""
    by_sha, by_name = {}, {}
    reports = ROOT / "local/reports"
    for path in sorted(reports.rglob("mod-side-classification.tsv")) if reports.is_dir() else []:
        with path.open(newline="") as src:
            for row in csv.DictReader(src, delimiter="\t"):
                by_sha.setdefault(row["sha256"], (int(row["total_surfaces"]), int(row["uncovered_surfaces"])))
    for path in sorted(reports.rglob("per-mod-surfaces.tsv")) if reports.is_dir() else []:
        counts = {}
        with path.open(newline="") as src:
            for row in csv.DictReader(src, delimiter="\t"):
                names = row.get("archives") or row.get("mods") or ""
                for name in filter(None, names.split(";")):
                    total, uncovered = counts.get(name, (0, 0))
                    counts[name] = (total + 1, uncovered + row["evidence_status"].startswith("uncovered"))
        for name, value in counts.items():
            by_name.setdefault(name, value)
    return by_sha, by_name


def pinned():
    digests = set()
    for pin in (ROOT / "evidence").rglob("PIN"):
        for line in pin.read_text().splitlines():
            match = re.fullmatch(r"(?:mod|loader)\.\d+=[^@]+@([0-9a-f]{64})", line)
            if match:
                digests.add(match[1])
    return digests


def tiers(pack):
    """verified: an evidence PIN binds the archive; surface covered: every vanilla surface it touches has
    evidence; unverified otherwise (or when no local census saw it)."""
    by_sha, by_name = census_rows()
    pins = pinned()
    result = {}
    for mod in pack.mods:
        census = by_sha.get(mod.sha256) or by_name.get(Path(mod.archive).name)
        if mod.sha256 in pins:
            result[mod.id] = {"tier": "verified", "detail": "an evidence PIN binds this archive"}
        elif census and census[1] == 0:
            result[mod.id] = {"tier": "surface covered", "detail": f"{census[0]} vanilla surfaces, all with evidence"}
        elif census:
            result[mod.id] = {"tier": "unverified", "detail": f"{census[1]} of {census[0]} vanilla surfaces lack "
                                                              "evidence"}
        else:
            result[mod.id] = {"tier": "unverified", "detail": "not in the local mod-surface census"}
    return result
