---
title: Pack Doctor
description: The pack checkup commands, what each check detects, and the pack manifest, report, ID map and heal report formats.
status: draft
since: 2.0
---

# Pack Doctor

Pack Doctor checks a mod pack before players meet its problems. It lives in `tools/packdoctor/` and
runs with Python 3.11 or later and JDK 21. Every input, run directory and report stays in the
ignored `local/pack-doctor/` tree. The [guide](../guides/pack-doctor.md) walks through a checkup and a
private report to a mod author.

## Commands

| Command | Output | Exit code |
| --- | --- | --- |
| `pack-doctor check PACK [--base V] [--client PACK] [--java N] [--baseline REPORT] [--suppressions FILE] [--runtime] [--ticks N]` | `reports/<pack>/report.json` and `report.html` | 1 when an unsuppressed mod is broken |
| `pack-doctor report REPORT --author NAME` | `authors/report-<name>.json` and `.html` beside REPORT | 2 when no mod names the author |
| `pack-doctor triage REPORT --suppressions FILE [--out DIR]` | updated `report.json` and `report.html` | 0 |
| `pack-doctor diff OLD NEW [--base V] [--suppressions FILE] [--minimize WORLD]` | `diffs/<old>-vs-<new>/diff.json`, `diff.html` and `idmap.json` | 1 when an id moved or vanished |
| `pack-doctor heal WORLD --from OLD --to NEW [--map IDMAP] [--out DIR]` | `DIR/world` and `DIR/heal.json` | 3 when some ids could not be mapped |
| `pack-doctor integrity OLD NEW --base V [--out DIR]` | `integrity.html`, `idmap.json`, `heal.json` and the run directories | 1 when the proof fails |

`--base` names the Worldline variant whose loaders the pack runs on; a manifest's `base` does the same.
`--java` is the Java feature release the pack runs on (default 8). `--vanilla JAR` replaces the official
JARs with a stand-in, which only the first-party fixtures use.

## Static checks

The static checks read the archives with `ModScan pack-facts` (`tools/harness/modscan/tool/PackFacts*.java`),
which reuses ModScan's archive walker and inventory and adds call sites, class file majors and Mixin
injectors. Facts are cached under `local/pack-doctor/cache/` by archive digest.

| Check | Category | Detects |
| --- | --- | --- |
| `registry.<kind>-collision` | registry, network, recipes | two effective registrations with one block, item, entity, TileEntity, packet or ModLoaderMP entity id, or a mod id equal to an official one; two mods smelting one input (warning) |
| `registry.<kind>-range` | registry, network | an id outside the game's array (blocks 1–255 or 1–31999 with Block ID Expansion, items 256–31999, packets 0–255) |
| `class-overlap.base-class` | class-overlap | official classes replaced by more than one non-loader archive: broken when two mods ship different bytes, warning when a mod replaces a loader's copy |
| `class-overlap.duplicate-class` | class-overlap | the same non-official class in more than one non-loader archive: broken when `mods/` defeats a jar-mod or multiple `mods/` differ under `jarmod-agent`, warning when differing in jar-mod/classpath order, info when bytes match |
| `class-overlap.mixin-target` | class-overlap | one target method changed by Mixins of more than one mod: broken for two `@Overwrite`s or an overwrite and an injector, warning for `@Redirect`s, info for stacked injectors |
| `dependencies.missing`, `dependencies.order` | dependencies | a declared dependency (manifest, `fabric.mod.json`, `mcmod.info`, loader API calls) no archive provides; a mod before its dependency; `isModLoaded` probes are info |
| `dependencies.java-level` | dependencies | a class file newer than the pack's Java |
| `network.side-agreement` | network | with `--client`, a mod whose client and server archives assign different ids |

Ids are effective ids: a literal, a static constant, or an `MLProp` or mod config entry (`config/<mod class>.cfg`, `.properties`, `.props`), followed by `IDResolverknownIDs.properties` and `IDResolver.txt` remapping when present. Vanilla registrations carried inside replaced official `Block` and `Item` classes and registrations inside overwritten class copies are excluded, using `jarmod-agent` precedence (`mods/` over jar-mods when unique; fallback to the game jar or first `mods/` on conflict) or last-jar-mod-wins order. Collisions with official ids need the official JAR under `local/`.

Each mod gets a tier: `verified` when an evidence PIN binds its archive digest, `surface covered` when
the local mod-surface census (`local/reports/**/mod-side-classification.tsv` or `per-mod-surfaces.tsv`)
saw it and every vanilla surface it touches has evidence, and `unverified` otherwise.

## Runtime checks

`--runtime` runs the pack on the official server JAR through the server lockstep harness
(`PackOfficialTrial.java`, `runtime_trial.py`). The pack's archives and configs replace the base variant's
mods; each run has its own directory and its own world. The agent allows every hazard of the pack's
archives, because these runs are diagnostics, never evidence. On a ModLoaderMP base the first-party
inspector mod (`probe/mod_WorldlinePackInspector.java`) joins every run and prints tick times, heap use and
the crafting and furnace tables to the twin log.

| Check | Category | Detects |
| --- | --- | --- |
| `runtime.boot` | crash | a pack that does not boot, with the exception, the first mod frame and the smallest mod set that still fails (ddmin) |
| `runtime.smoke`, `runtime.smoke-exception` | crash | every mod block placed in the overworld and the nether, every mod entity spawned, every mod item given: a run that stops, or exceptions thrown under a mod |
| `runtime.round-trip` | saves | a mod TileEntity or entity whose saved compound differs from the one the reloaded game writes back (canonical NBT hash, as in the trace's `te` and `nbt=` values) |
| `runtime.recipe-conflict`, `runtime.furnace-replaced` | recipes | one crafting pattern with several outputs; a mod's furnace input that smelts into another mod's item |
| `runtime.tick-cost`, `runtime.memory`, `runtime.worldgen` | performance, worldgen | the median tick time, peak RSS and setup time a mod adds, and the preloaded chunks it changes, against the same seed without it |

Costs are found by group testing: one run of the inspector alone, then the whole pack, then each half of
every group that costs more than the thresholds (0.5 ms per tick, 48 MB of RSS, 1.5 s of setup, or any
changed chunk) until single mods remain. The report's `costs` lists each charged mod and the run count.

## World integrity and healing

`pack-doctor diff` pairs registrations by mod, kind and class or name and writes `idmap.json`: the moved
block and item ids, and the registrations the new pack lacks. `pack-doctor integrity` pairs the
registry lines of an official boot of each pack by class instead, which also maps renamed TileEntity and
entity ids. It then:

1. builds a corpus world on OLD: every mod block in all 16 metadata values, every mod item and block item
   given to op players and shift-clicked into chests, every mod entity spawned, saved with `save-all`;
2. loads and saves it on NEW, and reports every NBT value that differs per chunk, tile entity, entity and
   slot, and every saved id that names another registration on NEW;
3. heals a copy with the id map, builds the same corpus on NEW, loads, ticks and saves both on NEW, and
   compares them value by value (chunk `LastUpdate` and `level.dat` `LastPlayed` and `SizeOnDisk`
   aside).

`pack-doctor heal` rewrites block cells, falling blocks, item stacks in chunks, tile entities, entities,
`level.dat` and player files, and TileEntity and entity ids. It always writes a copy and never guesses:
ids of registrations the new pack lacks are counted and left as they are.

## Report format (`pack-doctor-report 1`)

`pack-doctor check` writes `report.json` and a `report.html` that embeds it with its stylesheet and script.
The schema is [`contracts/formats/pack-doctor-report.format`](../../contracts/formats/pack-doctor-report.format);
its evidence is the report of the first-party fixture pack, `tools/packdoctor/fixtures/report.json`.

| Member | Content |
| --- | --- |
| `format`, `version` | `pack-doctor-report` and `1` |
| `pack` | name, base variant, era and mod count |
| `scope` | `null`, or `{"author": NAME}` in a per-author export |
| `categories` | the ten categories with their titles |
| `mods` | id, authors, archive name, SHA-256, version, format, loader, side, Java level, tier and tier detail, verdict and counts per severity |
| `checks` | every check that ran: id, static or runtime, category, title, status and detail |
| `findings` | the open unsuppressed findings |
| `suppressed` | findings suppressed by `--suppressions` or `pack-doctor triage` |
| `fixed` | the baseline's findings that are gone, with status `fixed` |
| `costs` | per-mod tick, memory and worldgen cost from the runtime checks |
| `baseline` | `null`, or the baseline pack's name, digest and finding count |

A finding has an `id` (`PD-<CATEGORY>-<10 hex>`, stable across runs because it hashes the check,
the mod and the cause), `check`, `kind` (`static` or `runtime`), `category`, `severity` (`broken`,
`warning` or `info`), `mod` and every mod involved in `mods`, `title`, `class` and `method`,
`evidence` lines, `repro` (steps, and a command or script when one exists, or `null`), `fix`,
`root` (the cause digest it shares with related findings), `related` ids, `status` (`new`,
`known` or `fixed`), `triage` (`untriaged`, `confirmed`, `review` or `suppressed`), and `note`.
Reports carry names, ids and repro steps only, never game or decompiled code.

The per-author export keeps the mods that name the author and their findings, prunes `related` to those
findings, and keeps only the baseline's pack name.

## ID map format (`pack-doctor-idmap 1`)

[`contracts/formats/pack-doctor-idmap.format`](../../contracts/formats/pack-doctor-idmap.format):
`from`, `to`, `source` (`static` or `runtime`), `blocks` and `items` (old numeric id to new), `entities`
and `tiles` (old name to new), and `unmapped` (kind, id, key and mod of each registration the new pack
lacks). Ids the map does not name keep their value.

## Heal report format (`pack-doctor-heal 1`)

[`contracts/formats/pack-doctor-heal.format`](../../contracts/formats/pack-doctor-heal.format): the
world, `from` and `to`, `changed` counts per rewrite (`blocks`, `falling blocks`, `stacks`, `tiles`,
`entities`), `unmapped` counts per id, up to 50 `samples` with their place, and the `healed` folder.

## Pack manifest format (`pack-doctor-pack 1`)

[`contracts/formats/pack-doctor-pack.format`](../../contracts/formats/pack-doctor-pack.format): `name`,
`base`, `agent` (`jarmod-agent` or `none`), `loaders` (id and archive), `mods` (id, an archive or the
`descriptor` under `artifacts/mods/` that pins one in `local/mods/`, optional `sha256`, `requires`,
`author`, `side` and `install`), `order`, and `config` (a relative file name to `properties` or a `file`).
The minimizer reads the same manifest; it ignores `author`, `side` and `install`, and its packs carry
their loaders in the observer.
