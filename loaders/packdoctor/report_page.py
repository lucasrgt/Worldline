"""The self-contained report page: the report JSON, the stylesheet and the script inlined into one HTML file."""

from html import escape
import json
from pathlib import Path
import tempfile

PAGE = Path(__file__).resolve().parent / "page"


def html(report):
    data = json.dumps(report, sort_keys=True, ensure_ascii=True).replace("</", "<\\/")
    scope = report["scope"]
    title = f"Doctor · {report['pack']['name']}" + (f" · {scope['author']}" if scope else "")
    kind = "Optimization lab" if report.get("profile") else "Render health" if report.get("health") else "Checkup"
    subtitle = (f"Private report for {scope['author']}" if scope else kind) + \
        f" · {report['pack']['era']} · base {report['pack']['base']}"
    if report["baseline"]:
        subtitle += f" · compared with {report['baseline']['pack']}"
    return ("<!doctype html><html lang=\"en\"><head><meta charset=\"utf-8\">"
            "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">"
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; "
            "style-src 'unsafe-inline'; script-src 'unsafe-inline'\">"
            f"<title>{escape(title)}</title><style>{(PAGE / 'report.css').read_text()}</style></head><body>"
            f"<header><div class=\"wrap\"><div><small>Worldline Doctor</small><h1>{escape(report['pack']['name'])}"
            f"</h1><div>{escape(subtitle)}</div></div><button id=\"theme\" type=\"button\">Theme</button></div></header>"
            "<div class=\"wrap\"><main id=\"main\"><noscript>This report needs JavaScript; report.json holds the same "
            "data.</noscript></main></div>"
            f"<script type=\"application/json\" id=\"report-data\">{data}</script>"
            f"<script>{(PAGE / 'journey.js').read_text()}</script>"
            f"<script>{(PAGE / 'profile.js').read_text()}</script>"
            f"<script>{(PAGE / 'health.js').read_text()}</script>"
            f"<script>{(PAGE / 'report.js').read_text()}</script></body></html>\n")


def write(directory, report, stem="report"):
    """Write STEM.json and STEM.html into DIRECTORY together."""
    directory.mkdir(parents=True, exist_ok=True)
    files = {f"{stem}.json": json.dumps(report, indent=2, sort_keys=True, ensure_ascii=True) + "\n",
             f"{stem}.html": html(report)}
    with tempfile.TemporaryDirectory(dir=directory) as tmp:
        for name, text in files.items():
            (Path(tmp) / name).write_text(text)
        for name in files:
            (Path(tmp) / name).replace(directory / name)
    return directory / f"{stem}.html"
