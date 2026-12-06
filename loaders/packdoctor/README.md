# Doctor

The Doctor (`worldline doctor`) checks a Beta 1.7.3 or 1.2.5 mod or mod pack and writes one report a pack maintainer can read and
send on, mod by mod, to the mod's author. It also diffs two versions of a pack, carries worlds across an
ID change, and finds the smallest pack change behind an observed difference. Inputs, run directories and
reports stay in the ignored `local/pack-doctor/` tree.

Use Python 3.11 or later and JDK 21, from the repository root.

| Command | What it does |
| --- | --- |
| `worldline doctor check TARGET` | Static checks; `--runtime`, `--matrix`, `--client-runtime`, `--render` add server and client checks |
| `worldline doctor report REPORT --author NAME` | One author's private copy of a report |
| `worldline doctor diff OLD NEW` | Registry, class and config diff, and the id map for heal |
| `worldline doctor heal WORLD` | Rewrites a copy of a world using `--from`/`--to`, `--map`, and `--meta-map` |
| `worldline doctor integrity OLD NEW --base VARIANT` | Corpus world across the two packs, healed and proven |
| `worldline doctor profile A B --base VARIANT` | Optimization lab: behaviour identity and cost of two builds; `--phases`, `--flame`, `--journey client`, `--baseline` |
| `doctor.py OLD NEW WORLD ACTION --observer ...` | The minimizer: the smallest change that reproduces an observation |

`worldline doctor` (the Java CLI) and the `loaders/packdoctor/pack-doctor` alias run `pack_doctor.py`; the target (one mod archive, a folder or a manifest) sets the scope. The [Doctor reference](../../docs/reference/pack-doctor.md)
lists every check and format; the [guide](../../docs/guides/pack-doctor.md) walks through a checkup and a
private report.

## Packs

A pack is a directory of archives (with an optional `config/` tree next to them), or a manifest:

```json
{
  "name": "my-pack",
  "base": "modloadermp+probe",
  "mods": [{"id": "example", "archive": "mods/example.jar", "author": "Example Author", "requires": []}],
  "config": {"mod_Example.cfg": {"properties": {"blockId": "210"}}}
}
```

Archive paths are relative to the manifest. `base` names the Worldline variant whose loaders the pack runs
on; its loader archives join the static checks as providers, and the runtime checks start on it. `loaders`
lists loader archives directly instead. A mod names its archive, or with `descriptor` the `loaders/mods/` descriptor that pins it under
`local/mods/`, as the first-party probes are. A mod can pin an expected `sha256`, a `side` (`client` or
`server`) and an `author`, which the per-author export uses; without one, the archive's own
`fabric.mod.json` or `mcmod.info` authors count. `order` overrides the order of the `mods` array. Use
`{"file": "config/example.cfg"}` for a config compared as a whole file.

## The minimizer

```sh
python3 loaders/packdoctor/doctor.py old.json new.json WORLD ACTION --observer /absolute/path/to/observer
python3 loaders/packdoctor/demo_probe.py /path/to/beta-world
```

The minimizer tries dependency-valid combinations of archive, setting and order changes and checks smaller
combinations to prove minimum cardinality; `--one-minimal` stops at a 1-minimal set. `demo_probe.py` builds
a dependent first-party probe and shows `probeBlockId` moving the observed block from 210 to 211.
`worldline doctor diff --minimize WORLD` hands the first moved id to the minimizer. [Observer protocol](OBSERVER.md)

## Tests and demos

`python3 loaders/packdoctor/run_tests.py JAVA_HOME` runs every test; the gate runs it as its `pack-doctor`
step. The tests build first-party fixtures (`fixtures.py`) and never need the official JARs.
`python3 loaders/packdoctor/fixtures.py --sample` rewrites the contract evidence under `fixtures/`.
`python3 loaders/packdoctor/demo_pack.py` runs the runtime checks, the diff and world integrity on the
ModLoaderMP probe with two builds of the first-party ID-shift probe; it needs the official server JAR and
the variant's loader under `local/`.
`python3 loaders/packdoctor/demo_probe_pairs.py` runs `pack-doctor check` across deterministic pairs of the
first-party `worldline-probe-pd-*` probes (`loaders/mods/`) covering collisions, base edits, duplicate
classes, Mixin conflicts, load order, and side mismatches; it uses the local probe and loader archives.
