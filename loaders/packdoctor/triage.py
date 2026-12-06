"""Load and apply structured triage notes and finding suppressions."""

import fnmatch
import json
from pathlib import Path

from findings import SEVERITIES, link, verdict

DISPOSITIONS = ("untriaged", "confirmed", "review", "suppressed")
ACTION_MAP = {"suppress": "suppressed", "suppressed": "suppressed", "confirm": "confirmed",
              "confirmed": "confirmed", "review": "review", "untriaged": "untriaged"}
MATCH_KEYS = {"id", "root", "check", "mod", "mods", "category", "severity", "class", "title", "titleContains"}
RULE_KEYS = MATCH_KEYS | {"triage", "action", "note", "reason"}


def load_rules(paths):
    """Parse one or more JSON suppression/triage files into normalized rule dicts."""
    rules = []
    for raw_path in paths:
        path = Path(raw_path).resolve(strict=True)
        body = json.loads(path.read_text())
        if isinstance(body, dict):
            for key in ("rules", "entries", "suppressions"):
                if key in body:
                    items = body[key]
                    break
            else:
                raise ValueError(f"{path}: expected a JSON array or object with rules/entries/suppressions")
        elif isinstance(body, list):
            items = body
        else:
            raise ValueError(f"{path}: expected a JSON array or object")
        for idx, item in enumerate(items):
            if not isinstance(item, dict):
                raise ValueError(f"{path}: rule {idx} must be an object")
            unknown = set(item) - RULE_KEYS
            if unknown:
                raise ValueError(f"{path}: rule {idx} has unknown fields {sorted(unknown)}")
            if not (set(item) & MATCH_KEYS):
                raise ValueError(f"{path}: rule {idx} must specify at least one match key")
            if "triage" in item:
                disp = item["triage"]
                if disp not in DISPOSITIONS:
                    raise ValueError(f"{path}: rule {idx} has invalid triage {disp!r}")
            elif "action" in item:
                act = str(item["action"]).lower()
                if act not in ACTION_MAP:
                    raise ValueError(f"{path}: rule {idx} has invalid action {item['action']!r}")
                disp = ACTION_MAP[act]
            else:
                disp = "suppressed"
            note = str(item.get("note") if item.get("note") is not None else item.get("reason", "")).strip()
            rule = {k: item[k] for k in MATCH_KEYS if k in item}
            rule["triage"] = disp
            rule["note"] = note
            rules.append(rule)
    return rules


def match_pattern(actual, pattern):
    if isinstance(pattern, (list, tuple, set)):
        return any(match_pattern(actual, p) for p in pattern)
    text = str(pattern)
    return fnmatch.fnmatchcase(actual, text) if ("*" in text or "?" in text) else actual == text


def matches(finding, rule):
    for key in MATCH_KEYS:
        if key not in rule:
            continue
        pat = rule[key]
        if key == "mods":
            if not any(match_pattern(m, pat) for m in finding.get("mods", ())):
                return False
        elif key == "titleContains":
            if str(pat).casefold() not in finding.get("title", "").casefold():
                return False
        else:
            if not match_pattern(finding.get(key, ""), pat):
                return False
    return True


def apply_rules(report, rules):
    """Apply RULES to REPORT in-place: update triage/note, move suppressed findings, refresh counts/verdicts."""
    combined = [dict(f) for f in report.get("findings", [])] + [dict(f) for f in report.get("suppressed", [])]
    seen_ids = set()
    all_findings = []
    for item in combined:
        if item["id"] in seen_ids:
            continue
        seen_ids.add(item["id"])
        item.setdefault("triage", "untriaged")
        item.setdefault("note", "")
        for rule in rules:
            if matches(item, rule):
                item["triage"] = rule["triage"]
                if rule["note"]:
                    item["note"] = rule["note"]
        all_findings.append(item)

    open_items = [f for f in all_findings if f["triage"] != "suppressed"]
    suppressed_items = [f for f in all_findings if f["triage"] == "suppressed"]
    link(open_items)
    link(suppressed_items)
    report["findings"] = open_items
    report["suppressed"] = suppressed_items
    for row in report.get("mods", []):
        row.update({
            "verdict": verdict(row["id"], open_items),
            "counts": {s: sum(f["mod"] == row["id"] and f["severity"] == s for f in open_items) for s in SEVERITIES},
        })
    return report
