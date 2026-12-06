---
title: Doctor
description: The worldline doctor commands, what each check detects, the optimization lab, the render health check, and the pack manifest, report, ID map and heal report formats.
status: draft
since: 2.0
---

# Doctor

The Doctor checks one mod or a whole pack before players meet its problems, and compares two builds
of a mod in its optimization lab. It lives in `loaders/packdoctor/` and runs with Python 3.11 or later
and JDK 21. `worldline doctor SUBCOMMAND` runs it from a Worldline checkout (or the checkout named by
`WORLDLINE_HOME`); `loaders/packdoctor/pack-doctor` is the older alias with the same subcommands. The
target decides the scope: one mod archive (`.jar`, `.zip`, `.litemod`), a folder of archives or an
instance, or a pack manifest. Every input, run directory and report stays in the ignored
`local/pack-doctor/` tree. The [guide](../guides/pack-doctor.md) walks through a checkup and a
private report to a mod author.

## Commands

| Command | Output | Exit code |
| --- | --- | --- |
| `worldline doctor check TARGET [--base V] [--client PACK] [--java N] [--baseline REPORT] [--suppressions FILE] [--runtime] [--matrix] [--client-runtime] [--client-base V] [--render] [--ticks N]` | `reports/<pack>/report.json`, `report.html`, and `matrix.json` with `--matrix` | 1 when an unsuppressed mod is broken |
| `worldline doctor report REPORT --author NAME` | `authors/report-<name>.json` and `.html` beside REPORT | 2 when no mod names the author |
| `worldline doctor triage REPORT --suppressions FILE [--out DIR]` | updated `report.json` and `report.html` | 0 |
| `worldline doctor diff OLD NEW [--base V] [--suppressions FILE] [--minimize WORLD]` | `diffs/<old>-vs-<new>/diff.json`, `diff.html` and `idmap.json` | 1 when an id moved or vanished |
| `worldline doctor heal WORLD [--from OLD --to NEW] [--map IDMAP] [--meta-map MAP] [--out DIR]` | `DIR/world` and `DIR/heal.json` | 3 when some ids could not be mapped |
| `worldline doctor integrity OLD NEW --base V [--meta-map MAP] [--out DIR]` | `integrity.html`, `idmap.json`, `heal.json` and the run directories | 1 when the proof fails |
| `worldline doctor health TARGET --base V [--frames N] [--deep] [--prove] [--scene FILE] [--focus 'X Y Z']`, `health --attach DIR [--deep] [--java JAVA] [--base-jar JAR] [--skip CLASS] [--limit N]`, `health --read DIR [--mods DIR]...`, or `health --self-test` | `health/<target>/report.json`, `report.html` and the run directories; `--attach` prints JVM options | 1 when a run is not clean or the pixel proof fails |
| `worldline doctor profile A B --base V [--rounds N] [--ticks N] [--script FILE] [--activation RE] [--journey server\|client\|render] [--scene FILE] [--focus 'X Y Z'] [--phases] [--flame] [--baseline PROFILE]`, or `profile --lab FILE` | `profile/<lab>/report.json`, `report.html`, `profile.json`, `flame-a.svg` and `flame-b.svg` with their `.folded` stacks | 1 when a run failed |

`--base` names the Worldline variant whose loaders the pack runs on; a manifest's `base` does the same.
`--java` is the Java feature release the pack runs on (default 8). `--vanilla JAR` replaces the official
JARs with a stand-in, which only the first-party fixtures use. ModScan coordinates concurrent runs on its
shared compile directory with an exclusive file lock (`.worldline/modscan/.lock`) and atomic directory
replacement.

## Static checks

The static checks read the archives with `ModScan pack-facts` (`census/mod-surface/modscan/tool/PackFacts*.java`),
which reuses ModScan's archive walker and inventory and adds call sites, class file majors and Mixin
injectors. Facts are cached under `local/pack-doctor/cache/` by archive digest.

| Check | Category | Detects |
| --- | --- | --- |
| `registry.<kind>-collision` | registry, network, recipes | two effective registrations with one block, item, entity, TileEntity, packet or ModLoaderMP entity id, or a mod id equal to an official one; two mods smelting one input (warning) |
| `registry.<kind>-range` | registry, network | an id outside the game's array (blocks 1–255 or 1–31999 with Block ID Expansion, items 256–31999, packets 0–255) |
| `recipes.shaped-conflict`, `recipes.shaped-shadow` | recipes | trimmed and horizontally mirrored shaped crafting grid conflicts across mods and official recipes; `shaped-shadow` flags wildcard (`-1`) ingredients overlapping subtype-specific `ItemStack`s |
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
| `runtime.pair-regression`, `runtime.group-regression` | crash | failing mod pairs and minimal multi-mod groups isolated across subsets by `--matrix` |
| `runtime.client-boot`, `runtime.client-smoke`, `runtime.client-agreement`, `runtime.client-render` | crash, network, render | client boot triage via `ClientLockstep`, scripted smoke frames, live client-vs-server registry agreement, and headless Mesa offscreen scene rendering with `--render` |

Costs are found by group testing: one run of the inspector alone, then the whole pack, then each half of
every group that costs more than the thresholds (0.5 ms per tick, 48 MB of RSS, 1.5 s of setup, or any
changed chunk) until single mods remain. The report's `costs` lists each charged mod and the run count.
With `--matrix`, `group_matrix.py` pools subsets across `2 * ceil(log2 N)` bit-slice pools, bisects
failing witnesses, peels interacting defects with transitive dependency closure, and writes `matrix.json`.
`--client-runtime` runs client packs (`--client` or the main pack on `--client-base` / `--base`) through
`ClientLockstep` (`PackClientTrial.java`) for boot, registry extraction, and a scripted render-frame smoke;
`--render` adds headless Mesa offscreen EGL checks (`PackRenderTrial.java`) over GUI, terrain, closeup,
and mod-block scenes.

## World integrity and healing

`worldline doctor diff` pairs registrations by mod, kind and class or name and writes `idmap.json`: the moved
block and item ids, and the registrations the new pack lacks. `worldline doctor integrity` pairs the
registry lines of an official boot of each pack by class instead, which also maps renamed TileEntity and
entity ids. It then:

1. builds a corpus world on OLD: each mod block in metadata values 0 through 15, curated stable vanilla
   blocks and metadata variants (stone, cobble, planks, logs, cloth, slabs, stairs, netherrack, glowstone),
   items and block items collected into player inventories and chests, and mod entities spawned before `save-all`;
2. loads and saves it on NEW, and reports every NBT value that differs per chunk, tile entity, entity and
   slot, and every saved id that names another registration on NEW;
3. heals a copy with the id map (and optional `--meta-map`), builds the same corpus on NEW, loads, ticks
   and saves both on NEW, and compares them value by value (chunk `LastUpdate` and `level.dat` `LastPlayed`
   and `SizeOnDisk` aside).

`worldline doctor heal` rewrites block cells, block `Data` nibbles via `blockMeta`, falling blocks, item stacks
and `Damage` fields via `itemMeta`, `level.dat` and player files, and TileEntity and entity ids. `--from`
and `--to` are optional when `--map` or `--meta-map` is given. It always writes a copy and never guesses:
ids of registrations the new pack lacks are counted and left as they are.

## Report format (`pack-doctor-report 1`)

`worldline doctor check`, `worldline doctor profile` and `worldline doctor health` write `report.json` and a `report.html` that embeds it with its stylesheet and script.
The schema is [`contracts/formats/pack-doctor-report.format`](../../contracts/formats/pack-doctor-report.format);
its evidence is the report of the first-party fixture pack, `loaders/packdoctor/fixtures/report.json`.

| Member | Content |
| --- | --- |
| `format`, `version` | `pack-doctor-report` and `1` |
| `pack` | name, base variant, era and mod count |
| `scope` | `null`, or `{"author": NAME}` in a per-author export |
| `categories` | the ten categories with their titles |
| `mods` | id, authors, archive name, SHA-256, version, format, loader, side, Java level, tier and tier detail, verdict and counts per severity |
| `checks` | every check that ran: id, static or runtime, category, title, status and detail |
| `findings` | the open unsuppressed findings |
| `suppressed` | findings suppressed by `--suppressions` or `worldline doctor triage` |
| `fixed` | the baseline's findings that are gone, with status `fixed` |
| `costs` | per-mod tick, memory and worldgen cost from the runtime checks |
| `baseline` | `null`, or the baseline pack's name, digest and finding count |
| `profile` | only in a `profile` report: `lab`, `verdict`, `metrics`, `mods`, `modPhases`, `types`, `gc`, `journey` and `flame` (Optimization lab) |
| `health` | in a `health` report and a `profile` report of a render journey: `runs` (per probe: `label`, `verdicts`, `frames`, `gl`, `unmatched`, `leaks`, `errors`, `throws`, `uneven`, `firstSite`, `phases` and `culprits`) and `proof` ([Render health](#render-health)) |

A finding has an `id` (`PD-<CATEGORY>-<10 hex>`, stable across runs because it hashes the check,
the mod and the cause), `check`, `kind` (`static` or `runtime`), `category`, `severity` (`broken`,
`warning` or `info`), `mod` and every mod involved in `mods`, `title`, `class` and `method`,
`evidence` lines, `repro` (steps, and a command or script when one exists, or `null`), `fix`,
`root` (the cause digest it shares with related findings), `related` ids, `status` (`new`,
`known` or `fixed`), `triage` (`untriaged`, `confirmed`, `review` or `suppressed`), and `note`.
Reports carry names, ids and repro steps only, never game or decompiled code.

The per-author export keeps the mods that name the author and their findings, prunes `related` to those
findings, and keeps only the baseline's pack name. In a `profile` it keeps the author's rows in `mods`
and `modPhases`, drops `types` rows owned by other mods, and relabels other mods' frames in the flame
graphs `other-mod`. The frame journey names no mod and stays as it is. In `health` it keeps the author's
culprits, exceptions and first uneven hook site, drops the uneven exits and the error sites, and keeps
the counts per phase and per stack.

## Optimization lab

`worldline doctor profile` runs build A and build B with the same script in counterbalanced rounds
(A, B, B, A) and judges behaviour and cost (the [guide](../guides/pack-doctor.md#compare-two-builds-optimization-lab)
shows a run). Behaviour compares trace hashes without the lines that name the build (`script`, `mod`).
Every metric is judged over the rounds: `robust` when every round moves the same way, the median change
is more than twice the noise and there are two or more rounds; the noise is the larger of the median
spread between the two runs of one build in one round and the spread of one build's round medians across
rounds; `contextual` when the direction holds otherwise; `inconclusive` when it
does not; `negligible` when both sides are under 0.01 ms (or zero, for counts).

`--phases` adds the phase clock, a Java agent (`PhaseClockAgent.java`, `PhaseClockHooks.java`) that wraps
named official methods and call sites with static calls and records, per server tick or client frame,
the exclusive wall time of each phase, the game thread's allocated bytes and the collectors' counts.
Time outside every phase is `other`; with it on, the tick verdict uses the time inside the tick roots,
without the harness work between ticks. The rules are in `phases.py`; a rule that matched no method
is printed. With `--phases` or `--flame` one more run of A without them must give A's trace hash
(`instrumentation: neutral`).

| Server phase | Official method or call site |
| --- | --- |
| `mod-hooks` | the loader's run-loop hooks (`OnTickInGame`) |
| `entities` | `World.tickEntities` bookkeeping and `World.tickEntity` |
| `tile-entities` | the `BlockEntity.tick` call inside `World.tickEntities` |
| `scheduled-ticks`, `block-ticks` | `World.doScheduledTicks`, `World.tickChunks` |
| `chunk-generation`, `population` | the generators' `getChunk`, `ServerChunkCache.populateChunk` |
| `lighting` | `World.doLightUpdates`, `LightUpdate.run` |
| `network` | `PlayerManager.tick`, `EntityTracker.tick`, the play handler's and connection's ticks |
| `saves` | chunk saves, chunk reads from disk and `World.save` |

| Client phase | Official method |
| --- | --- |
| `world` | `WorldRenderer.render` (chunk layers), sky and clouds |
| `chunk-rebuild` | `WorldRenderer.compileChunks` |
| `entities`, `tesr` | `WorldRenderer.renderEntities` and the entity dispatcher; the BlockEntity renderer dispatcher |
| `particles`, `gui` | `ParticleManager.render` and `renderLit`; `GameGui.render` |

Metrics are `phase.<name>.meanMs` and `.p99Ms` per tick or frame, `total.meanMs` and `.p99Ms`,
`allocKbPerRecord`, `gcPer1000` and `gcMsPer1000`. `--baseline` compares build B of each metric with
build B of an earlier `profile.json` and marks it `better`, `worse` or `same` (the change must exceed
twice the larger noise and the floor); runs on different machines or days add drift the noise does not
measure.

`--flame` records JFR (execution samples every 2 ms with `DebugNonSafepoints`, allocation samples and
GC pauses). Samples inside the tick or frame roots go to the mod whose archive holds the innermost mod
frame, or to the mod named in a Mixin handler (`handler$...$modid$...`), with the frame it was entered
through, and to the innermost phase on the stack under the phase clock's rules (`modPhases`: share of
all in-root samples per mod and phase). Allocation is a share of the in-root allocation and a rate
in MB/s over the recording (`allocMBps`); the class a `World.tickEntities` or `World.tickEntity` call runs gives the TileEntity and
entity type (time in a shared superclass stays with that superclass). Official frames carry Feather names
when the pinned Calamus and Feather mappings are in `local/mappings`. Flame graphs are SVG, coloured by
owner (the game, the JDK, the harness, loaders, one hue per mod), drawn by
`worldline.profiling.FlameGraph` with no external tool, with the folded stacks beside them.

### Frame journey

`--journey client` and `--journey render` fly `worldline.profiling.CameraJourney`: ten phases of 40
ticks, one frame per tick, around a focus point. The camera's pose is set on every tick, so no frame
depends on physics.

| Journey phase | Camera |
| --- | --- |
| `static` | still, 12 blocks from the focus, looking at it |
| `yaw`, `pitch` | a full turn; a sweep from 70 degrees up to 70 degrees down |
| `strafe`, `dolly` | sideways across the focus; from twice the distance in to 0.4 of it and back |
| `orbit`, `vertical-scan` | a circle around the focus; up 12 blocks and back down |
| `occlusion` | sideways at ground level behind a wall between camera and focus |
| `chunk-teleports` | four hops 256 blocks away and back home |
| `recovery` | home, with a small sway |

The default arena (stone floor, four mobs, a spawner, two signs, a furnace, a chest, torches in rain
and the wall) is built at tick 1; a `render` lab may replace it with `scene` (a `render-scene 1`
file) and `focus` (`X Y Z`, the point the camera circles).

| Journey | Driver | Frame time | Behaviour |
| --- | --- | --- | --- |
| `client` | the client lockstep with `render frames`; GL calls go to its stand-in | the phase clock's frame | trace hash; JFR is refused (the lockstep fails closed on threads it did not start) |
| `render` | `PackJourneyMain` on headless Mesa llvmpipe (EGL, no window) | game tick, frame and `glFinish` | SHA-256 of every frame's pixels, read after the timed part |

The phase clock always runs on a journey. A `mark` rule ties each record to a tick: the lockstep
marks `Minecraft.runTick`, the Mesa driver marks its own journey steps. `JourneyFrames` then reports,
per journey phase, frames, mean, p50, p99 and worst frame, the same per render phase, and hitches
(frames over twice the phase's p50 and at least 1 ms). Per transition it reports the worst of the
first 5 frames after the change, its ratio to the steady p50 that follows, and the render phase that
rose most in that frame. Each run adds `journey.<phase>.p50Ms`, `journey.<phase>.p99Ms` and
`transition.<phase>.worstMs` to the metrics, judged like every other metric.

### Lab files

Lab files (`worldline-lab 1`) take `name`, `base`, `a`, `b`, `rounds`, `ticks`, `script`, `activation`,
`journey` (`server`, `client` or `render`), `phases` and `flame` (`on` or `off`), and for `render`
`scene` and `focus`; paths are relative to the file and any other key or value fails.

The lab generalises the ablation matrix and camera journey of
[AeroModelLib](https://github.com/lucasrgt/AeroModelLib) to any mod (see [credits](credits.md)).

## Render health

`worldline doctor health` renders frames and checks that each one leaves GL as it found it. A Java
agent (`RenderHealthAgent.java`, `RenderHealthRewriter.java`, `RenderHealthHooks.java`) adds static
calls around the client frame roots (`GameRenderer.render` and ModLoader's subclass) and the phase
clock's render phases. Each call reads `glGetError` and the depth of the modelview, projection,
texture and attrib stacks on the render thread. It never pushes, pops or sets GL state. Reading
`glGetError` clears the flag, so the game's own `GL ERROR @ Post render` line no longer prints while
the probe runs.

An error read at a bracket is charged to the code that ran since the previous read: the innermost
open phase or hook site. A phase or hook site whose exit depth differs from its entry depth is an
uneven exit. `--deep` also brackets every hook site:

| Hook site | Where |
| --- | --- |
| `mixin` | a method Mixin merged into a class (`@MixinMerged`), named by its Mixin |
| `method` | a method that pushes or pops a GL matrix or attrib stack, in base classes too (jar mods and loaders patch them under their names) |
| `call` | a call from a base game class into a class that is not the game's (jar mod hooks such as `ModLoader.OnTick`) |

Base game classes are the ones in the official client JAR; deep mode leaves the JDK, LWJGL, ASM,
Mixin, the Fabric loader and the harness alone. It reports the first hook site whose exit depth
differs from its entry depth, and every exception a catch block receives inside a frame. On every
frame root a handler records an exception that leaves the frame, then rethrows it.

| Verdict | When | Reported with |
| --- | --- | --- |
| `clean` | no GL error, every stack ends where the first frame started, no exception left a frame | the frame count |
| `leaking` | a stack ends deeper than the first frame started | depth from and to, first frame, growth per frame up to the peak |
| `erroring` | `glGetError` returned a code | the code, the phase or hook site, the count and the first frame |
| `throwing` | an exception left a frame | type, message and the top 8 frames |

Exceptions caught inside a frame are listed with their top frames but do not change the verdict. A
leak shows up as `GL_STACK_OVERFLOW` only once the stack is full (32 modelview entries on Mesa), and
then at the first push after that, so the error's phase is a victim; the uneven exits and the first
uneven hook site name the cause. The culprit table names the mod behind each row: the archive that
holds the class (a mod archive, a jar mod named in `jarmods.list`), or the Mixin's archive. Official
class names carry their Feather names when the mappings are in `local/mappings`
(`method v.b(Lls;F)V (UndeadMobRenderer)`).

| Mode | Runs | Probe |
| --- | --- | --- |
| `health TARGET --base V` | `PackJourneyMain` on headless Mesa, `--frames N` (default 60) poses spread over the camera journey | the agent, and the driver's own reads before and after each frame (`journey.health`) |
| `--prove` | the same frames once more with every probe off | frame pixel hashes must match: `pixel proof: identical` |
| `--attach DIR` | any client launch given the printed JVM options (the agent is built for `--java`) | the agent, writing `DIR/health.txt` every 100 frames and at exit |
| `--read DIR` | nothing | judges `DIR`; each `--mods DIR` names the mods |
| `--self-test` | a synthetic renderer on Mesa | must find a modelview leak from frame 0, the projection push an exception skipped, `GL_INVALID_ENUM` in its hook, `GL_STACK_OVERFLOW`, the escaped and the caught exception |

Every Mesa journey of the optimization lab also runs the driver's reads; a GL error still fails a lab
run, and the lab report shows each build's frame health.

## ID map format (`pack-doctor-idmap 1`)

[`contracts/formats/pack-doctor-idmap.format`](../../contracts/formats/pack-doctor-idmap.format):
`from`, `to`, `source` (`static` or `runtime`), `blocks` and `items` (old numeric id to new), optional
`blockMeta` and `itemMeta` maps (`"id:meta"` or `"id:*"` to `"newId:newMeta"` or `"newId"`), `entities`
and `tiles` (old name to new), and `unmapped` (kind, id, key and mod of each registration the new pack
lacks). Ids the map does not name keep their value.

## Heal report format (`pack-doctor-heal 1`)

[`contracts/formats/pack-doctor-heal.format`](../../contracts/formats/pack-doctor-heal.format): the
world, `from` and `to`, `changed` counts per rewrite (`blocks`, `block metadata`, `falling blocks`, `stacks`,
`stack damage`, `tiles`, `entities`), `unmapped` counts per id, up to 50 `samples` with their place, and
the `healed` folder.

## Pack manifest format (`pack-doctor-pack 1`)

[`contracts/formats/pack-doctor-pack.format`](../../contracts/formats/pack-doctor-pack.format): `name`,
`base`, `agent` (`jarmod-agent` or `none`), `loaders` (id and archive), `mods` (id, an archive or the
`descriptor` under `loaders/mods/` that pins one in `local/mods/`, optional `sha256`, `requires`,
`author`, `side` and `install`), `order`, and `config` (a relative file name to `properties` or a `file`).
The minimizer reads the same manifest; it ignores `author`, `side` and `install`, and its packs carry
their loaders in the observer.
