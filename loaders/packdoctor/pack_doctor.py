"""Worldline Doctor: check a mod or a pack (one archive, a folder or a manifest), export a private report per
author, diff two builds, run the runtime checks on the official JAR, heal a world across an ID change, A/B two
builds in the optimization lab, and check render health (GL errors, stack leaks, render exceptions). Every output
stays under local/pack-doctor/."""

import argparse
import os
from pathlib import Path
import re
import sys

from facts import ROOT
from pack_input import load_pack
import report_data
import report_page
import triage

LOCAL = ROOT / "local/pack-doctor"


def slug(text):
    return re.sub(r"[^A-Za-z0-9_.-]+", "-", text).strip("-") or "pack"


def out_dir(args, *parts):
    return Path(args.out).resolve() if args.out else LOCAL.joinpath(*map(slug, parts))


def cmd_check(args):
    import checkup
    pack = load_pack(args.pack, args.base)
    client = load_pack(args.client, args.base) if args.client else None
    vanilla = (Path(args.vanilla).resolve(),) * 2 if args.vanilla else None
    findings, mods, checks, era = checkup.run(pack, args.java + 44 if args.java else None, client, vanilla)
    costs = []
    server_registry = None
    if args.runtime:
        import runtime
        extra, extra_checks, costs = runtime.run(pack, facts_mods(mods), args)
        findings += extra
        checks += extra_checks
        server_registry = getattr(args, "_server_registry", None)
    if getattr(args, "client_runtime", False):
        import client_runtime
        target = client if client else pack
        c_findings, c_checks = client_runtime.run(target, args, server_registry)
        findings += c_findings
        checks += c_checks
    baseline = report_data.load(Path(args.baseline)) if args.baseline else None
    rules = triage.load_rules(args.suppressions) if args.suppressions else ()
    report = report_data.build(pack, era, mods, checks, findings, costs, baseline, rules)
    out = out_dir(args, "reports", pack.name)
    page = report_page.write(out, report)
    if getattr(args, "_matrix_data", None) is not None:
        import json
        (out / "matrix.json").write_text(json.dumps(args._matrix_data, indent=2, sort_keys=True) + "\n")
    counts = {s: sum(f["severity"] == s for f in report["findings"]) for s in ("broken", "warning", "info")}
    sup = len(report["suppressed"])
    tail = f", {sup} suppressed" if sup else ""
    print(f"{len(mods)} mods; {counts['broken']} broken, {counts['warning']} warning, {counts['info']} info{tail}; {page}")
    return 1 if counts["broken"] else 0


def facts_mods(mods):
    return {m["id"]: m for m in mods}


def cmd_report(args):
    report = report_data.load(Path(args.report))
    scoped = report_data.for_author(report, args.author)
    directory = Path(args.out).resolve() if args.out else Path(args.report).resolve().parent / "authors"
    page = report_page.write(directory, scoped, "report-" + slug(args.author))
    print(f"{len(scoped['mods'])} mods, {len(scoped['findings'])} findings for {args.author}; {page}")
    return 0


def cmd_triage(args):
    report_path = Path(args.report).resolve()
    report = report_data.load(report_path)
    rules = triage.load_rules(args.suppressions) if args.suppressions else ()
    report_data.apply_triage(report, rules)
    directory = Path(args.out).resolve() if args.out else report_path.parent
    stem = report_path.stem if args.out is None else "report"
    page = report_page.write(directory, report, stem)
    counts = {s: sum(f["severity"] == s for f in report["findings"]) for s in ("broken", "warning", "info")}
    print(f"{counts['broken']} broken, {counts['warning']} warning, {counts['info']} info, "
          f"{len(report['suppressed'])} suppressed; {page}")
    return 0


def cmd_diff(args):
    import pack_diff
    return pack_diff.main(args)


def cmd_heal(args):
    import heal
    return heal.main(args)


def cmd_integrity(args):
    import integrity
    return integrity.main(args)


def cmd_profile(args):
    import lab_run

    def base_report(pack):
        import checkup
        findings, mods, checks, era = checkup.run(pack)
        return report_data.build(pack, era, mods, checks, findings)

    return lab_run.run(args, out_dir, base_report)


def cmd_health(args):
    import health_run
    return health_run.main(args, out_dir)


def parser(prog="worldline doctor"):
    cli = argparse.ArgumentParser(prog=prog, description=__doc__)
    sub = cli.add_subparsers(dest="command", required=True)
    check = sub.add_parser("check", help="static checks, and runtime checks with --runtime")
    check.add_argument("pack", metavar="TARGET", help="one mod archive, a folder of archives or a pack manifest")
    check.add_argument("--base", default="", help="Worldline variant whose loaders the pack runs on")
    check.add_argument("--client", help="the client pack of the same mods, for id agreement")
    check.add_argument("--java", type=int, help="Java feature release the pack runs on (default 17 for Fabric "
                       "and StationAPI packs, else 8)")
    check.add_argument("--baseline", help="an earlier report.json to mark findings new, known or fixed")
    check.add_argument("--suppressions", action="append", default=[],
                       help="JSON file of suppression rules and triage notes")
    check.add_argument("--runtime", action="store_true", help="also run the runtime checks on the official JAR")
    check.add_argument("--client-runtime", action="store_true", help="run ClientLockstep boot and scripted smoke")
    check.add_argument("--client-base", help="client base variant when different from --base")
    check.add_argument("--render", action="store_true", help="render offscreen Mesa scenes with client mods")
    check.add_argument("--matrix", action="store_true", help="pool subsets via group testing to isolate single/pair regressions")
    check.add_argument("--ticks", type=int, default=60, help="ticks per runtime smoke (default 60)")
    check.add_argument("--vanilla", help="a stand-in official JAR for both sides (first-party fixtures)")
    check.add_argument("--out", help="output directory")
    check.set_defaults(run=cmd_check)
    report = sub.add_parser("report", help="export one author's private report from a report.json")
    report.add_argument("report")
    report.add_argument("--author", required=True)
    report.add_argument("--out")
    report.set_defaults(run=cmd_report)
    triage_cmd = sub.add_parser("triage", help="apply suppressions and triage notes to a report.json")
    triage_cmd.add_argument("report")
    triage_cmd.add_argument("--suppressions", action="append", default=[], required=True,
                            help="JSON file of suppression rules and triage notes")
    triage_cmd.add_argument("--out")
    triage_cmd.set_defaults(run=cmd_triage)
    diff = sub.add_parser("diff", help="registry, class and config diff of two packs")
    diff.add_argument("old")
    diff.add_argument("new")
    diff.add_argument("--base", default="")
    diff.add_argument("--suppressions", action="append", default=[],
                      help="JSON file of suppression rules and triage notes")
    diff.add_argument("--minimize", metavar="WORLD", help="minimize the first moved id on this world")
    diff.add_argument("--vanilla", help="a stand-in official JAR for both sides (first-party fixtures)")
    diff.add_argument("--out")
    diff.set_defaults(run=cmd_diff)
    heal = sub.add_parser("heal", help="rewrite a copy of WORLD from OLD's ids to NEW's")
    heal.add_argument("world")
    heal.add_argument("--from", dest="old")
    heal.add_argument("--to", dest="new")
    heal.add_argument("--base", default="")
    heal.add_argument("--map", help="registry map JSON written by diff or integrity instead of static tables")
    heal.add_argument("--meta-map", help="JSON metadata map (blockMeta/itemMeta 'id:meta' -> 'newId:newMeta')")
    heal.add_argument("--out")
    heal.set_defaults(run=cmd_heal)
    integrity = sub.add_parser("integrity", help="corpus world on OLD, loaded on NEW, healed and proven")
    integrity.add_argument("old")
    integrity.add_argument("new")
    integrity.add_argument("--base", required=True)
    integrity.add_argument("--meta-map", help="JSON metadata map applied alongside runtime ID mappings")
    integrity.add_argument("--out")
    integrity.set_defaults(run=cmd_integrity)
    profile = sub.add_parser("profile", help="optimization lab: A/B two builds, behaviour identity and cost")
    profile.add_argument("a", nargs="?", help="build A (the baseline): a mod archive, a folder or a manifest")
    profile.add_argument("b", nargs="?", help="build B (the candidate)")
    profile.add_argument("--lab", help="a declarative lab file (worldline-lab 1) instead of the arguments")
    profile.add_argument("--base", default="", help="Worldline variant whose loaders both builds run on")
    profile.add_argument("--rounds", type=int, default=2, help="A,B,B,A rounds (default 2)")
    profile.add_argument("--ticks", type=int, default=200, help="ticks per run (default 200)")
    profile.add_argument("--script", help="a lockstep script to run instead of the default smoke or journey")
    profile.add_argument("--activation", default="", help="regex every B run's log must contain")
    profile.add_argument("--journey", choices=("server", "client", "render"), default="server",
                         help="official server ticks, or the ten-phase camera journey through the client "
                         "lockstep or on headless Mesa")
    profile.add_argument("--scene", help="render journey: a render-scene file to fly around instead of the arena")
    profile.add_argument("--focus", help="render journey: the point the camera circles, as 'X Y Z'")
    profile.add_argument("--phases", action="store_true", help="time each tick or frame phase (phase clock)")
    profile.add_argument("--flame", action="store_true", help="JFR sampling: mods, types, GC and flame graphs")
    profile.add_argument("--baseline", help="an earlier profile.json (or its directory): mark each metric "
                         "better, worse or same")
    profile.add_argument("--out", help="output directory")
    profile.set_defaults(run=cmd_profile)
    health = sub.add_parser("health", help="render health: GL errors, stack leaks and render exceptions per frame")
    health.add_argument("target", nargs="?", help="a mod archive, a folder or a manifest (headless Mesa journey)")
    health.add_argument("--base", default="", help="Worldline variant whose jar-mod loaders the pack runs on")
    health.add_argument("--frames", type=int, default=60, help="journey frames, spread over its phases (default 60)")
    health.add_argument("--deep", action="store_true", help="also bracket every mod hook site with a depth check")
    health.add_argument("--prove", action="store_true", help="one more run with every probe off: same frame hashes")
    health.add_argument("--scene", help="a render-scene file to fly around instead of the arena")
    health.add_argument("--focus", help="the point the camera circles, as 'X Y Z'")
    health.add_argument("--attach", metavar="DIR", help="print the JVM options that record into DIR for any launch")
    health.add_argument("--java", help="--attach: the java the game runs on (default the game JDK)")
    health.add_argument("--base-jar", help="--attach: the base game JAR (default the official b1.7.3 client)")
    health.add_argument("--skip", action="append", default=[], help="--attach: a class or package/ deep mode leaves alone")
    health.add_argument("--limit", type=int, default=0, help="--attach: stop probing after N frames")
    health.add_argument("--read", metavar="DIR", help="judge the records an attached run wrote into DIR")
    health.add_argument("--mods", action="append", default=[],
                        help="--read: a mods or jarmods folder, to name the mod behind each culprit (repeatable)")
    health.add_argument("--name", help="--read: the pack name for the report")
    health.add_argument("--self-test", action="store_true", help="the synthetic faulty renderer on Mesa")
    health.add_argument("--out", help="output directory")
    health.set_defaults(run=cmd_health)
    return cli


def main(argv=None, prog=None):
    prog = prog or os.environ.get("WORLDLINE_DOCTOR_PROG") or "worldline doctor"
    args = parser(prog).parse_args(argv)
    try:
        return args.run(args)
    except (OSError, ValueError, RuntimeError, KeyError) as error:
        print(f"{prog}: {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    sys.exit(main())
