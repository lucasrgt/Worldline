"""Build the first-party static fixtures: stand-in official classes, a stand-in loader and six small mods with a
known set of problems (an id collision, a base-class overlap, a Mixin overwrite clash, a Java 17 class, a vanilla
id, a missing dependency) and one ID shift between two versions of a mod."""

import json
import os
from pathlib import Path
import subprocess
import sys
from zipfile import ZipFile, ZipInfo

HERE = Path(__file__).resolve().parent / "fixtures"
MODS = {"alpha": "8", "alpha2": "8", "beta": "8", "gamma": "17", "mixa": "8", "mixb": "8"}


def javac(sources, out, classpath, release):
    out.mkdir(parents=True, exist_ok=True)
    tool = Path(os.environ["JAVA_HOME"], "bin/javac") if "JAVA_HOME" in os.environ else "javac"
    command = [str(tool), "-J-Xmx1g", "-nowarn", "--release", release, "-d", str(out)]
    if classpath:
        command += ["-cp", os.pathsep.join(map(str, classpath))]
    subprocess.run(command + [str(s) for s in sources], check=True, capture_output=True)


def jar(path, classes, extra=()):
    with ZipFile(path, "w") as archive:
        for item in sorted(p for p in classes.rglob("*.class")):
            archive.writestr(ZipInfo(item.relative_to(classes).as_posix()), item.read_bytes())
        for item in extra:
            archive.writestr(ZipInfo(item.name), item.read_bytes())
    return path


def build(out):
    """Write the fixture archives and manifests under OUT and return their paths."""
    out = Path(out)
    stubs, loader = out / "classes/stubs", out / "classes/loader"
    javac(sorted((HERE / "stubs").rglob("*.java")), stubs, [], "8")
    javac(sorted((HERE / "loader").glob("*.java")), loader, [stubs], "8")
    paths = {"vanilla": jar(out / "vanilla-server.jar", stubs), "loader": jar(out / "pd-loader.jar", loader)}
    for name, release in MODS.items():
        classes = out / "classes" / name
        javac(sorted((HERE / name).glob("*.java")), classes, [stubs, loader], release)
        paths[name] = jar(out / f"pd-{name}.jar", classes, sorted((HERE / name).glob("*.json")))
    loaders = [{"id": "pd-loader", "archive": paths["loader"].name}]

    def manifest(name, mods, config=None):
        body = {"name": name, "loaders": loaders, "config": config or {},
                "mods": [{"id": "pd-" + m, "archive": paths[k].name, "side": "server", "author": a}
                         for m, k, a in mods]}
        (out / f"{name}.json").write_text(json.dumps(body, indent=2) + "\n")
        return out / f"{name}.json"

    authors = {"alpha": "Fixture Author A", "beta": "Fixture Author B", "gamma": "Fixture Author A",
               "mixa": "Fixture Author A", "mixb": "Fixture Author B"}
    paths["pack"] = manifest("fixture-pack", [(m, m, authors[m]) for m in ("alpha", "beta", "gamma", "mixa", "mixb")])
    paths["old"] = manifest("fixture-old", [("alpha", "alpha", authors["alpha"])])
    paths["new"] = manifest("fixture-new", [("alpha", "alpha2", authors["alpha"])])
    paths["configured"] = manifest("fixture-configured", [("alpha", "alpha", authors["alpha"])],
                                   {"mod_PdAlpha.cfg": {"properties": {"blockId": "202"}}})
    return paths


def write_jarmod_pack(path, name, mods, config=None, agent="none"):
    body = {"name": name, "agent": agent, "config": config or {},
            "mods": [{"id": mid, "archive": arc.name, "side": "server", "install": inst}
                     for mid, arc, inst in mods]}
    path.write_text(json.dumps(body, indent=2) + "\n")
    return path


def sample(scratch):
    """Rewrite fixtures/report.json, the contract evidence of the report format, from the fixture pack."""
    from pack_doctor import main
    built = build(scratch)
    code = main(["check", str(built["pack"]), "--vanilla", str(built["vanilla"]), "--out", str(scratch / "report")])
    if code != 1:
        raise SystemExit("the fixture pack must report broken mods")
    (HERE / "report.json").write_bytes((scratch / "report/report.json").read_bytes())
    (HERE / "pack.json").write_bytes(built["pack"].read_bytes())
    main(["diff", str(built["old"]), str(built["new"]), "--vanilla", str(built["vanilla"]), "--out", str(scratch / "diff")])
    (HERE / "idmap.json").write_bytes((scratch / "diff/idmap.json").read_bytes())
    import heal
    from test_heal import MAP, world
    report = heal.heal(world(scratch / "world", 213, 12020, "ShiftTE"), MAP, scratch / "healed")
    (HERE / "heal.json").write_text(json.dumps(report, indent=2, sort_keys=True) + "\n")


if __name__ == "__main__":
    if sys.argv[1:2] == ["--sample"]:
        import tempfile
        with tempfile.TemporaryDirectory() as tmp:
            sample(Path(tmp))
    else:
        for key, value in build(Path(sys.argv[1])).items():
            print(key, value)
