"""The pack-doctor-report JSON: assembly, the baseline comparison and the per-author export."""

from hashlib import sha256
import json

from findings import CATEGORIES, SEVERITIES, link, verdict

FORMAT = "pack-doctor-report"


def build(pack, era, mods, checks, findings, costs=(), baseline=None):
    link(findings)
    for row in mods:
        row.update({"verdict": verdict(row["id"], findings),
                    "counts": {s: sum(f["mod"] == row["id"] and f["severity"] == s for f in findings) for s in SEVERITIES}})
    report = {
        "format": FORMAT,
        "version": 1,
        "pack": {"name": pack.name, "base": pack.base or "-", "era": era, "mods": len(mods)},
        "scope": None,
        "categories": [{"id": key, "title": title} for key, title in CATEGORIES.items()],
        "mods": mods,
        "checks": checks,
        "findings": findings,
        "fixed": [],
        "costs": list(costs),
        "baseline": None,
    }
    for item in findings:
        item["status"] = "new"
    if baseline is not None:
        compare(report, baseline)
    return report


def load(path):
    data = json.loads(path.read_text())
    if data.get("format") != FORMAT or data.get("version") != 1:
        raise ValueError(f"{path} is not a {FORMAT} 1 file")
    return data


def compare(report, baseline):
    """Mark each finding new or known against BASELINE, and list the baseline's findings that are gone."""
    earlier = {f["id"]: f for f in baseline["findings"]}
    current = {f["id"] for f in report["findings"]}
    for item in report["findings"]:
        item["status"] = "known" if item["id"] in earlier else "new"
    report["fixed"] = [dict(f, status="fixed", related=[]) for i, f in sorted(earlier.items()) if i not in current]
    text = json.dumps(baseline, sort_keys=True).encode()
    report["baseline"] = {"pack": baseline["pack"]["name"], "sha256": sha256(text).hexdigest(),
                          "findings": len(earlier)}


def for_author(report, name):
    """A copy that keeps only NAME's mods and their findings; nothing else stays in the data."""
    wanted = name.casefold()
    mods = [m for m in report["mods"] if any(a.casefold() == wanted for a in m["authors"])]
    if not mods:
        raise ValueError(f"no mod in the report names the author {name!r}")
    keep = {m["id"] for m in mods}
    findings = [dict(f) for f in report["findings"] if f["mod"] in keep]
    fixed = [dict(f) for f in report["fixed"] if f["mod"] in keep]
    ids = {f["id"] for f in findings}
    for item in findings:
        item["related"] = [r for r in item["related"] if r in ids]
    out = dict(report, mods=mods, findings=findings, fixed=fixed,
               costs=[c for c in report["costs"] if c["mod"] in keep], scope={"author": name})
    out["pack"] = dict(report["pack"], mods=len(mods))
    if report["baseline"]:
        out["baseline"] = {"pack": report["baseline"]["pack"]}
    return out
