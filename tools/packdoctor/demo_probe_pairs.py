"""Run pack-doctor check deterministically across pairs of first-party Pack Doctor probe mods."""

import argparse
import json
from pathlib import Path
import shutil
import sys

from facts import ROOT
from pack_doctor import main as doctor

DEFAULT_OUT = ROOT / "local/pack-doctor/probe-pairs"


def pair(name, base, mods, expected_exit, expected_checks, *, client=None, shared_id=None):
    return {
        "name": name,
        "base": base,
        "mods": list(mods),
        "client": list(client) if client else None,
        "shared_id": shared_id,
        "expected_exit": expected_exit,
        "expected_checks": sorted(tuple(item) for item in expected_checks),
    }


PAIRS = [
    pair(
        "ml-block-collision",
        "modloadermp",
        ("worldline-probe-pd-ml-collision-a-server", "worldline-probe-pd-ml-collision-b-server"),
        1,
        [("registry.block-collision", "broken")],
    ),
    pair(
        "ml-jarmod-base-overlap",
        "modloadermp",
        ("worldline-probe-pd-ml-jarmod-base-a-server", "worldline-probe-pd-ml-jarmod-base-b-server"),
        1,
        [("class-overlap.base-class", "broken")],
    ),
    pair(
        "mlmp-block-collision",
        "modloadermp",
        ("worldline-probe-pd-mlmp-collision-a-server", "worldline-probe-pd-mlmp-collision-b-server"),
        1,
        [("registry.block-collision", "broken")],
    ),
    pair(
        "mlmp-item-collision",
        "modloadermp",
        ("worldline-probe-pd-mlmp-collision-a-server", "worldline-probe-pd-mlmp-collision-item-b-server"),
        1,
        [("registry.item-collision", "broken")],
    ),
    pair(
        "mlmp-base-overlap",
        "modloadermp",
        ("worldline-probe-pd-mlmp-jarmod-base-a-server", "worldline-probe-pd-mlmp-jarmod-base-b-server"),
        1,
        [("class-overlap.base-class", "broken")],
    ),
    pair(
        "mlmp-side-mismatch",
        "modloadermp",
        ("worldline-probe-pd-mlmp-mismatch-server",),
        1,
        [("network.side-agreement", "broken")],
        client=("worldline-probe-pd-mlmp-mismatch-client",),
        shared_id="worldline-pd-mlmp-mismatch",
    ),
    pair(
        "stationapi-mixin-overwrite",
        "stationapi",
        ("worldline-probe-pd-stationapi-mixin-a", "worldline-probe-pd-stationapi-mixin-b"),
        1,
        [("class-overlap.mixin-target", "broken")],
    ),
    pair(
        "stationapi-mixin-inject",
        "stationapi",
        ("worldline-probe-pd-stationapi-mixin-inject-a", "worldline-probe-pd-stationapi-mixin-inject-b"),
        0,
        [("class-overlap.mixin-target", "info")],
    ),
    pair(
        "stationapi-load-order",
        "stationapi",
        ("worldline-probe-pd-stationapi-order-dep", "worldline-probe-pd-stationapi-order-core"),
        0,
        [("dependencies.order", "warning")],
    ),
    pair(
        "stationapi-order-clean",
        "stationapi",
        ("worldline-probe-pd-stationapi-order-core", "worldline-probe-pd-stationapi-order-dep"),
        0,
        [],
    ),
    pair(
        "forge125-duplicate-class",
        "forge-1.2.5",
        ("worldline-probe-pd-forge125-dupclass-a-server", "worldline-probe-pd-forge125-dupclass-b-server"),
        0,
        [("class-overlap.duplicate-class", "warning")],
    ),
]


def _mod_entry(ident, source, side="", use_path=False):
    entry = {"id": ident, "author": "Worldline"}
    if side:
        entry["side"] = side
    entry["archive" if use_path else "descriptor"] = str(source)
    return entry


def write_pair_manifests(spec, directory, *, use_paths=False):
    directory.mkdir(parents=True, exist_ok=True)
    shared = spec.get("shared_id")
    server_side = "server" if spec["client"] else ""
    server_mods = [
        _mod_entry(shared or str(mod), mod, server_side, use_path=use_paths)
        for mod in spec["mods"]
    ]
    server_body = {"name": spec["name"], "mods": server_mods}
    if spec["base"]:
        server_body["base"] = spec["base"]
    server_path = directory / f"{spec['name']}.json"
    server_path.write_text(json.dumps(server_body, indent=2) + "\n")
    client_path = None
    if spec["client"]:
        client_mods = [
            _mod_entry(shared or str(mod), mod, "client", use_path=use_paths)
            for mod in spec["client"]
        ]
        client_body = {"name": f"{spec['name']}-client", "mods": client_mods}
        client_path = directory / f"{spec['name']}-client.json"
        client_path.write_text(json.dumps(client_body, indent=2) + "\n")
    return server_path, client_path


def run_pairs(pairs, out_dir, *, vanilla=None, use_paths=False):
    out_dir = Path(out_dir).resolve()
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    results = []
    ok = True
    for spec in pairs:
        run_dir = out_dir / spec["name"]
        server_manifest, client_manifest = write_pair_manifests(
            spec, run_dir / "manifests", use_paths=use_paths)
        report_dir = run_dir / "report"
        argv = ["check", str(server_manifest), "--out", str(report_dir)]
        if client_manifest is not None:
            argv += ["--client", str(client_manifest)]
        if vanilla:
            argv += ["--vanilla", str(vanilla)]
        exit_code = doctor(argv)
        report = json.loads((report_dir / "report.json").read_text())
        actual = sorted({(f["check"], f["severity"]) for f in report["findings"]})
        matched = exit_code == spec["expected_exit"] and actual == spec["expected_checks"]
        if not matched:
            ok = False
        row = {
            "name": spec["name"],
            "exit": exit_code,
            "expected_exit": spec["expected_exit"],
            "checks": [list(c) for c in actual],
            "expected_checks": [list(c) for c in spec["expected_checks"]],
            "matched": matched,
        }
        results.append(row)
        print(f"{spec['name']}: {'PASS' if matched else 'FAIL'} exit={exit_code} checks={actual}")
    summary = {"passed": ok, "pairs": results}
    (out_dir / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    return 0 if ok else 1, summary


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", default=str(DEFAULT_OUT), help="output directory (default: local/pack-doctor/probe-pairs)")
    parser.add_argument("--pair", action="append", default=[], help="run only matching pair name(s)")
    parser.add_argument("--vanilla", help="optional stand-in official JAR")
    args = parser.parse_args(argv)
    selected = PAIRS
    if args.pair:
        wanted = set(args.pair)
        selected = [spec for spec in PAIRS if spec["name"] in wanted]
        unknown = sorted(wanted - {spec["name"] for spec in selected})
        if unknown:
            raise SystemExit(f"unknown probe pair(s): {', '.join(unknown)}")
    code, _ = run_pairs(selected, Path(args.out), vanilla=args.vanilla)
    return code


if __name__ == "__main__":
    sys.exit(main())
