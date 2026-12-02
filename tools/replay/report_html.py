"""Accessible HTML presentation. The finished file contains every style and frame."""
from collections import Counter
from html import escape
from pathlib import Path


def h(value):
    return escape(str(value), quote=True) if value is not None else "—"


def table(headings, rows):
    head = "".join(f'<th scope="col">{h(label)}</th>' for label in headings)
    body = "".join("<tr>" + "".join(f"<td>{cell}</td>" for cell in row) + "</tr>" for row in rows)
    return f'<div class="scroll"><table><thead><tr>{head}</tr></thead><tbody>{body}</tbody></table></div>'


def badge(value):
    return f'<span class="badge {h(value)}">{h(value.capitalize())}</span>'


def section(name, title, content):
    return f'<section id="{name}" aria-labelledby="h-{name}"><h2 id="h-{name}">{h(title)}</h2>{content}</section>'


def identity(row):
    return " / ".join(h(row[k]) for k in ("game", "variant", "domain"))


def divergences(checks):
    cards = []
    for row in checks:
        if "diff" not in row or row["diff"]["matched"]:
            continue
        diff = row["diff"]
        first = diff["first"]
        position = f'Line {first["line"]}' if first["tick"] is None else f'Tick {first["tick"]} · line {first["line"]}'
        rows = [[h(key), h(values["expected"]), h(values["observed"])] for key, values in first["fields"].items()]
        parts = [f'<article><div class="eyeline">{identity(row)}</div><h3>{h(row["case"])}</h3>',
                 f'<p class="position">{h(position)}</p>',
                 table(["Field", row["expectedLabel"], row["observedLabel"]], rows), '<div class="pair">']
        if "baselineCasePin" in row:
            parts.insert(-1, '<p>Baseline matches the frozen case digest.</p>')
        for side, label in (("expected", row["expectedLabel"]), ("observed", row["observedLabel"])):
            lines = first[side + "Context"]
            snippet = "\n".join(f'{line["line"]:6d}  {h(line["text"])}' for line in lines)
            parts.append(f'<div><h4>{h(label)}</h4><pre>{snippet or "—"}</pre>'
                         f'<small>SHA-256</small><code class="hash">{row["hashes"][side]}</code></div>')
        parts.append('</div><details><summary>Propagation · ' + h(diff["differingRows"]) + ' differing rows</summary>')
        subjects = [[h(kind), h(name), h(item["firstTick"]), h(item["lastTick"]), h(item["count"])]
                    for kind, group in diff["propagation"].items() for name, item in group.items()]
        if subjects:
            parts.append(table(["Kind", "Subject", "First tick", "Last tick", "Rows"], subjects))
        parts.append("</details></article>")
        cards.append("".join(parts))
    return "".join(cards) or "<p>No trace divergences recorded.</p>"


def frames(checks, images):
    cards = []
    for row in checks:
        if "frame" not in row:
            continue
        frame = row["frame"]
        counts = f'{frame["changedPixels"]:,} differing pixels · maximum channel difference {frame["maxChannelDifference"]}/255'
        card = [f'<article><div class="eyeline">{identity(row)}</div><h3>{h(row["case"])}</h3><p>{h(counts)}</p><div class="frames">']
        for key, label in (("expected", "Expected"), ("observed", "Observed"), ("heat", "Pixel difference")):
            image = images[frame["id"]][key]
            size = frame.get(key + "Size")
            legend = label + (" · " + " × ".join(map(str, size)) if size else "")
            card.append(f'<figure><img alt="{h(label)} — {h(row["case"])}" src="data:image/png;base64,{image}">'
                        f'<figcaption>{h(legend)}</figcaption></figure>')
        card.append('</div></article>')
        cards.append("".join(card))
    return "".join(cards) or "<p>No frame pairs supplied.</p>"


def render(report, images):
    checks = report["checks"]
    counts = Counter(row["status"] for row in checks)
    totals = "".join(f'<div class="stat"><strong>{counts[key]}</strong><span>{h(key.capitalize())}</span></div>'
                     for key in ("passed", "failed", "skipped"))
    rollup = [[h(row[k]) for k in ("game", "variant", "domain", "passed", "failed", "skipped")]
              for row in report["summary"]]
    details = []
    for row in checks:
        proof = ""
        if "caseSha256" in row or "evidenceSha256" in row:
            proof = '<details><summary>Receipt</summary>'
            for key, label in (("commit", "Commit"), ("evidenceSha256", "Evidence SHA-256"), ("caseSha256", "Case SHA-256")):
                if key in row:
                    proof += f'<small>{label}</small><code class="hash">{h(row[key])}</code>'
            proof += "</details>"
        details.append([identity(row), h(row["case"]), badge(row["status"]), h(row["source"]), h(row["detail"]) + proof])
    summary = '<div class="stats">' + totals + '</div>' + table(["Game", "Variant", "Domain", "Passed", "Failed", "Skipped"], rollup)
    cases = table(["Scope", "Case", "Status", "Source", "Observation"], details)
    cov = [[h(mod["mod"]), h(name.lower()), h(data["covered"]), h(data["total"]),
            h(f'{100 * data["covered"] / data["total"]:.1f}%') if data["total"] else "—"]
           for mod in report["coverage"] for name, data in mod["counters"].items()]
    coverage = table(["Mod", "Counter", "Covered", "Total", "Coverage"], cov) if cov else "<p>No per-mod JaCoCo report supplied.</p>"
    declared = [[h(row[key]) for key in ("id", "scenario", "subject", "expect", "observe")] for row in report["contracts"]]
    contracts = table(["Contract", "Scenario", "Subject", "Expectation", "Projections"], declared) if declared else "<p>No Playtest contracts supplied.</p>"
    sections = [("summary", "Run summary", summary), ("diff", "Trace divergences", divergences(checks)),
                ("frames", "Render frames", frames(checks, images)), ("coverage", "Mod coverage", coverage),
                ("contracts", "Contract declarations", contracts), ("checks", "Verification records", cases)]
    navigation = "".join(f'<a href="#{ident}">{h(title)}</a>' for ident, title, _ in sections)
    body = "".join(section(*item) for item in sections)
    css = Path(__file__).with_suffix(".css").read_text()
    return ('<!doctype html><html lang="en"><head><meta charset="utf-8">'
            '<meta name="viewport" content="width=device-width, initial-scale=1">'
            '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; style-src \'unsafe-inline\'; img-src data:">'
            '<title>Worldline · Playtest report</title><style>' + css + '</style></head><body>'
            '<a class="skip" href="#summary">Skip to results</a><header><div class="wrap"><span>Worldline</span>'
            '<h1>Playtest report</h1></div></header><div class="wrap"><nav aria-label="Report sections">' + navigation +
            '</nav><main>' + body + '</main></div></body></html>\n')
