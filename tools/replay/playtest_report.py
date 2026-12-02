"""Generate an offline Playtest report from repository runs and diagnostic evidence."""
import argparse
import base64
from collections import Counter, defaultdict
from hashlib import file_digest
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

from report_html import render
from report_inputs import check, contract, coverage, receipt, verify
from trace_diff import compare

HERE = Path(__file__).resolve().parent


def trace_run(values):
    game, variant, domain, case, baseline, candidate, expected, observed = values
    diff = compare(Path(expected), Path(observed))
    hashes = {}
    for side, path in (("expected", expected), ("observed", observed)):
        with open(path, "rb") as stream:
            hashes[side] = file_digest(stream, "sha256").hexdigest()
    return check((game, variant, domain), case, "passed" if diff["matched"] else "failed", "trace comparison",
                 "Observed traces match" if diff["matched"] else "Trace divergence",
                 expectedLabel=baseline, observedLabel=candidate, hashes=hashes, diff=diff)


def frame(values, scratch, images):
    game, variant, method, a, b = values
    if not re.fullmatch(r"[a-zA-Z_$][\w$]*(?:[.#][a-zA-Z_$][\w$]*)?", method):
        raise ValueError("a frame label must be a method name")
    result = subprocess.run(["java", "-Xmx1g", "-Djava.awt.headless=true", str(HERE / "ReportFrame.java"),
                             a, b, str(scratch)], capture_output=True, text=True)
    if result.returncode:
        raise ValueError(f"unable to decode render evidence: {result.stderr.strip()}")
    width, height, width2, height2, changed, peak = map(int, result.stdout.split())
    key = str(len(images))
    images[key] = {name: base64.b64encode((scratch / (name + ".png")).read_bytes()).decode("ascii")
                   for name in ("expected", "observed", "heat")}
    return check((game, variant, "render"), method, "failed" if changed else "passed", "render comparison",
                 f"{changed} pixels differ", frame=dict(id=key, expectedSize=[width, height],
                 observedSize=[width2, height2], changedPixels=changed, maxChannelDifference=peak))


def summary(checks):
    groups = defaultdict(Counter)
    for row in checks:
        groups[row["game"], row["variant"], row["domain"]][row["status"]] += 1
    return [dict(game=game, variant=variant, domain=domain, **{key: counts[key]
                 for key in ("passed", "failed", "skipped")})
            for (game, variant, domain), counts in sorted(groups.items())]


def junit(report):
    root = ET.Element("testsuites", name="Worldline Playtest")
    groups = defaultdict(list)
    for row in report["checks"]:
        groups[(row["game"], row["variant"], row["domain"])].append(row)
    for group, rows in sorted(groups.items()):
        suite = ET.SubElement(root, "testsuite", name="/".join(group))
        suite.set("tests", str(len(rows)))
        for state in ("failed", "skipped"):
            suite.set("failures" if state == "failed" else state, str(sum(r["status"] == state for r in rows)))
        for row in rows:
            node = ET.SubElement(suite, "testcase", name=row["case"], classname=".".join((*group, row["source"])))
            if "elapsedMs" in row:
                node.set("time", str(row["elapsedMs"] / 1000))
            if row["status"] == "failed":
                failure = ET.SubElement(node, "failure", message=row["detail"] or row["case"])
                if row.get("diff"):
                    first = row["diff"]["first"]
                    failure.text = f'tick {first["tick"]}, line {first["line"]}\n' + json.dumps(first["fields"])
            if row["status"] == "skipped":
                ET.SubElement(node, "skipped", message=row["detail"])
    for field in ("tests", "failures", "skipped"):
        root.set(field, str(sum(int(s.get(field)) for s in root)))
    ET.indent(root)
    return ET.tostring(root, encoding="utf-8", xml_declaration=True)


def write_report(directory, checks, images=None, coverage_rows=(), contracts=()):
    directory.mkdir(parents=True, exist_ok=True)
    report = {"schema": "worldline.playtest.report.v1", "summary": summary(checks), "checks": checks,
              "coverage": list(coverage_rows), "contracts": list(contracts)}
    files = {"report.json": (json.dumps(report, indent=2) + "\n").encode(),
             "junit.xml": junit(report), "index.html": render(report, images or {}).encode()}
    with tempfile.TemporaryDirectory(dir=directory) as tmp:
        pending = Path(tmp)
        for name, data in files.items():
            (pending / name).write_bytes(data)
        for name in files:
            (pending / name).replace(directory / name)


def main(argv=None):
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--out", type=Path, required=True)
    for key in ("verify", "receipt", "contract"):
        cli.add_argument("--" + key, type=Path, action="append", default=[])
    cli.add_argument("--trace", nargs=8, action="append", default=[],
                     metavar=("GAME", "VARIANT", "DOMAIN", "CASE", "BASELINE_LABEL", "CANDIDATE_LABEL", "BASELINE", "CANDIDATE"))
    cli.add_argument("--baseline-pin", nargs=5, action="append", default=[],
                     metavar=("GAME", "VARIANT", "DOMAIN", "CASE", "SHA256_FILE"))
    cli.add_argument("--frame", nargs=5, action="append", default=[],
                     metavar=("GAME", "VARIANT", "METHOD", "EXPECTED", "OBSERVED"))
    cli.add_argument("--coverage", nargs=2, action="append", default=[], metavar=("MOD", "MOD_JACOCO_XML"))
    args = cli.parse_args(argv)
    try:
        checks = [row for path in args.verify for row in verify(path)]
        checks.extend(row for path in args.receipt for row in receipt(path))
        checks.extend(trace_run(values) for values in args.trace)
        for game, variant, domain, case, path in args.baseline_pin:
            matches = [row for row in checks if "diff" in row and [row[k] for k in ("game", "variant", "domain", "case")]
                       == [game, variant, domain, case]]
            if len(matches) != 1:
                raise ValueError("a baseline pin must identify exactly one trace comparison")
            digest = Path(path).read_text().strip()
            if digest != matches[0]["hashes"]["expected"]:
                raise ValueError("baseline trace does not match its case pin")
            matches[0]["baselineCasePin"] = digest
        images = {}
        args.out.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=args.out) as tmp:
            scratch = Path(tmp)
            checks.extend(frame(values, scratch, images) for values in args.frame)
            if not checks:
                raise ValueError("supply at least one verification, receipt, trace or frame")
            write_report(args.out, checks, images, [coverage(*values) for values in args.coverage],
                         [contract(path) for path in args.contract])
        return 3 if any(row["status"] == "failed" for row in checks) else 0
    except (KeyError, OSError, ValueError, ET.ParseError) as error:
        cli.exit(2, f"playtest report: {error}\n")


if __name__ == "__main__":
    sys.exit(main())
