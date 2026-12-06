"""The pack-doctor-report JSON: assembly, baseline comparison, triage suppressions and per-author export."""

from hashlib import sha256
import json

from findings import CATEGORIES, SEVERITIES, link, verdict
import triage

FORMAT = "pack-doctor-report"


def build(pack, era, mods, checks, findings, costs=(), baseline=None, rules=()):
    link(findings)
    for item in findings:
        item.update({"status": "new", "triage": "untriaged", "note": ""})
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
        "suppressed": [],
        "fixed": [],
        "costs": list(costs),
        "baseline": None,
    }
    if rules:
        triage.apply_rules(report, rules)
    if baseline is not None:
        compare(report, baseline)
    return report


def apply_triage(report, rules):
    return triage.apply_rules(report, rules)


def load(path):
    data = json.loads(path.read_text())
    if data.get("format") != FORMAT or data.get("version") != 1:
        raise ValueError(f"{path} is not a {FORMAT} 1 file")
    data.setdefault("suppressed", [])
    return data


def compare(report, baseline):
    """Mark each finding new or known against BASELINE, and list the baseline's findings that are gone."""
    earlier = {f["id"]: f for f in baseline.get("findings", []) + baseline.get("suppressed", [])}
    current = {f["id"] for f in report["findings"] + report.get("suppressed", [])}
    for item in report["findings"] + report.get("suppressed", []):
        item["status"] = "known" if item["id"] in earlier else "new"
    report["fixed"] = [
        dict(f, status="fixed", related=[], triage=f.get("triage", "untriaged"), note=f.get("note", ""))
        for i, f in sorted(earlier.items()) if i not in current
    ]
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
    suppressed = [dict(f) for f in report.get("suppressed", []) if f["mod"] in keep]
    fixed = [dict(f) for f in report["fixed"] if f["mod"] in keep]
    ids = {f["id"] for f in findings}
    sup_ids = {f["id"] for f in suppressed}
    for item in findings:
        item["related"] = [r for r in item["related"] if r in ids]
    for item in suppressed:
        item["related"] = [r for r in item["related"] if r in sup_ids]
    out = dict(report, mods=mods, findings=findings, suppressed=suppressed, fixed=fixed,
               costs=[c for c in report["costs"] if c["mod"] in keep], scope={"author": name})
    if report.get("profile"):
        import profile_report
        out["profile"] = profile_report.for_author(report["profile"], keep)
    if report.get("health"):
        import health_verdict
        out["health"] = health_verdict.for_author(report["health"], keep)
    out["pack"] = dict(report["pack"], mods=len(mods))
    if report["baseline"]:
        out["baseline"] = {"pack": report["baseline"]["pack"]}
    return out
