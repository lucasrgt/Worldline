"""Compare opt-in mid-update light against an official run and the frozen legacy projection."""
import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile

import run


def projection(trace, original, overlay):
    """Drop only the new records and restore the two headers whose bytes depend on them."""
    from hashlib import sha256
    sha = sha256()
    removed = 0
    with trace.open("rb") as lines:
        for number, line in enumerate(lines, 1):
            if number == 2:
                if line != b"script " + overlay.encode() + b"\n":
                    raise ValueError("official trace names the wrong diagnostic script")
                line = b"script " + original.encode() + b"\n"
            elif line.startswith(b"midlight "):
                if not re.fullmatch(rb"midlight -?\d+ -?\d+ \d+ -?\d+ (?:\d|1[0-5]) (?:\d|1[0-5])\n", line):
                    raise ValueError("invalid intermediate light sample")
                removed += 1
                continue
            elif line.startswith(b"end "):
                if line != f"end {number}\n".encode() or next(lines, None) is not None:
                    raise ValueError("incorrect trace length")
                sha.update(f"end {number - removed}\n".encode())
                return sha.hexdigest(), removed
            sha.update(line)
    raise ValueError("official trace has no terminator")


def observe(script, folder):
    original = script.read_bytes()
    magic, rest = original.split(b"\n", 1)
    if magic not in (b"lockstep-script 1", b"lockstep-script 2") or b"observe-light-updates " in original:
        raise ValueError("expected a vanilla Beta script with legacy observations")
    observed = magic + b"\nobserve-light-updates 1\n" + rest
    (folder / "observed.script").write_bytes(observed)
    pin = script.with_suffix(".sha256").read_text().strip()
    env = dict(os.environ, WORLDLINE_SENSITIVITY_DIR=str(folder), WORLDLINE_SENSITIVITY_MUTANT="light-order")
    cmd = ["java", "-Xmx1g", *run.ENTRY["lockstep"], "sensitivity-light-profile"]
    with (folder / "runner.log").open("w") as log:
        proc = subprocess.run(cmd, cwd=run.ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
    official = folder / "official/observation"
    legacy, count = projection(official, run.digest(original), run.digest(observed))
    if legacy != pin:
        raise ValueError(f"legacy projection {legacy} differs from frozen {pin}")
    row = dict(game="b1.7.3", domain="lockstep", case=script.stem, mutant="light-order", status="inconclusive",
               expected=run.digest(official.read_bytes()), reference=str(official), legacyPin=pin,
               originalScriptSha256=run.digest(original), diagnosticScriptSha256=run.digest(observed), samples=count)
    return run.classify(folder, row, proc.returncode)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--extra-script", action="append", default=[], type=Path,
                        help="another frozen first-party script and its adjacent .sha256 pin")
    parser.add_argument("--before", type=Path,
                        help="previous ordinary light-order Atlas JSON, checked against each pin")
    parser.add_argument("--case", action="append", help="select case names; default runs the entire corpus")
    args = parser.parse_args()
    base = run.ROOT / ".worldline/sensitivity"
    base.mkdir(parents=True, exist_ok=True)
    src = run.ROOT / "evidence/b1.7.3/vanilla/server-simulation"
    scripts = {p.stem: p for p in src.glob("*.script")}
    for script in args.extra_script:
        if script.stem in scripts:
            raise ValueError(f"duplicate case: {script.stem}")
        scripts[script.stem] = script.resolve(strict=True)
    names = sorted(scripts if args.case is None else set(args.case))
    if not names or set(names) - set(scripts):
        parser.error("unknown or empty selection")
    before = {}
    if args.before:
        rows = [r for r in json.loads(args.before.read_text())["cases"] if r["mutant"] == "light-order"]
        before = {r["case"]: r for r in rows}
        if len(rows) != len(before):
            parser.error("duplicate light-order case in the previous Atlas")
        for name in names:
            pin = scripts[name].with_suffix(".sha256").read_text().strip()
            old = before.get(name, {})
            if old.get("expected") != pin or old.get("control") != pin or old.get("status") == "inconclusive":
                parser.error("previous control is missing or disagrees with the frozen pin: " + name)
    output = Path(tempfile.mkdtemp(prefix="light-profile-", dir=base))
    run.build(output)
    results = []
    for name in names:
        folder = output / name
        folder.mkdir()
        for jar in ("hooks.jar", "lockstep-agent.jar"):
            (folder / jar).hardlink_to(output / jar)
        try:
            row = observe(scripts[name], folder)
        except (OSError, ValueError) as error:
            row = dict(game="b1.7.3", domain="lockstep", case=name, mutant="light-order",
                       status="inconclusive", reason=str(error))
        if before:
            row["previousStatus"] = before[name]["status"]
        results.append(row)
        run.write_atlas(output, results)
        print(name, row["status"], folder, flush=True)
    return int(any(r["status"] == "inconclusive" for r in results))


if __name__ == "__main__":
    raise SystemExit(main())
