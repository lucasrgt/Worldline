---
title: Checking a mod or pack
description: Run a Doctor checkup, read the report, send a private report to a mod author, and carry worlds across an ID change, and compare two builds in the optimization lab.
status: stable
since: 2.0
---

# Checking a mod or pack

This guide checks a pack with the Doctor (`worldline doctor`; one mod archive works the same way), sends each mod author a private report about their own mods,
and moves a world across a pack update whose ids changed. Run every command from the repository root with
Python 3.11 or later and JDK 21. The [Doctor reference](../reference/pack-doctor.md) lists every
check and format; see [Using Worldline for your mod](use-it-for-your-mod.md) for ModLoader, Forge,
StationAPI, and Ornithe setup and scenario authoring.

## Keep third-party data local

Mod archives, configs, findings and reports about third-party mods stay in the ignored `local/` tree.
They never enter commits, issues or public channels. The Doctor writes everything under
`local/pack-doctor/`; keep the pack itself under `local/` as well. Send a report to a mod's author
only with the pack maintainer's agreement, privately, and give the author time to answer before
anything about the problem becomes public.

## 1. Describe the pack

Point the Doctor at a folder of archives, or write a manifest that names each mod, its author, the
pack's config files and the Worldline variant whose loader the pack runs on:

```json
{
  "name": "my-pack",
  "base": "modloadermp+probe",
  "mods": [
    {"id": "first-mod", "archive": "mods/first-mod.zip", "author": "First Author"},
    {"id": "second-mod", "archive": "mods/second-mod.jar", "author": "Second Author", "requires": ["first-mod"]}
  ],
  "config": {"mod_FirstMod.cfg": {"file": "config/mod_FirstMod.cfg"}}
}
```

## 2. Run the static checkup

```sh
worldline doctor check local/packs/my-pack/pack.json
```

This needs no game run. It reads every archive's bytecode, metadata and configs, prints the counts and
the path of `report.html`, and exits 1 when any mod is broken. Open the page in a browser; it works
offline and needs nothing beyond the file.

- The summary counts findings per severity and per category. The mod by category matrix shows the worst
  severity in each cell; click a cell to see those findings.
- The views show one section per mod (with its verdict, tier and Java level), one per category, or one
  flat list. Filters for mod, author, category, severity, check type and status combine with the
  search box. The address bar keeps the filter state, so a filtered view can be bookmarked or linked.
- Each finding names the mod, the class and method, the evidence, a minimal repro when there is one and a
  suggested fix. Related findings are the same cause seen from the other mods involved.

## 3. Add the runtime checks

```sh
worldline doctor check local/packs/my-pack/pack.json --runtime
```

The runtime checks run the pack on the official server JAR through Worldline's lockstep harness: a boot,
a smoke in the overworld and the nether, a save and reload, the crafting and furnace tables, and group
tests that charge tick time, memory and worldgen to single mods. Each run is about half a minute and
takes one game JVM slot. On a busy workstation, run them on a separate machine.

## 4. Compare against the last release

Keep each release's `report.json` and pass it as the baseline:

```sh
worldline doctor check local/packs/my-pack-1.1/pack.json --baseline local/pack-doctor/reports/my-pack-1.0/report.json
```

Each finding is then new or still open, and the findings that are gone are listed as fixed.

## 5. Send each author their report

```sh
worldline doctor report local/pack-doctor/reports/my-pack/report.json --author "First Author"
```

This writes `authors/report-First-Author.html` and `.json` next to the report. The file holds only that
author's mods and their findings; everything else is left out of the data, not hidden. A finding about
a conflict still names the other mod involved, because the fix depends on it.

## 6. Ship an update without breaking worlds

Before releasing a new version of the pack, diff it against the old one:

```sh
worldline doctor diff local/packs/my-pack-1.0/pack.json local/packs/my-pack-1.1/pack.json
```

Every block, item, entity or TileEntity id that moved or vanished is a broken finding, because Beta saves
store numeric ids. The diff writes `idmap.json`. `worldline doctor integrity` builds a world with every mod
block, item and entity on the old pack, loads it on the new one and reports what changes, then heals it
and proves the healed world equal to one built on the new pack. Players can then heal their own worlds:

```sh
worldline doctor heal saves/MyWorld --from old/pack.json --to new/pack.json --out local/healed
```

Heal always writes a copy. Ids it cannot map, such as the blocks of a removed mod, are counted in
`heal.json` and left as they are.

## Compare two builds (optimization lab)

`worldline doctor profile` runs build A and build B of a mod or pack with the same script, in
counterbalanced rounds (A, B, B, A), and reports two verdicts:

- **Behaviour:** `identical` when every run of both builds produced the same trace (the lines that name
  the build left out), `changed` with the first differing trace line, `unstable` when two runs of one
  build disagree.
- **Cost:** `robust` when every round moves the same way, the median tick change is more than twice the
  noise and there are two or more rounds, `contextual` when the direction holds within the noise,
  `inconclusive` otherwise.

A cost win with changed behaviour is reported as a change, not as an optimization. With `activation`, every B run's
log must match the pattern, so a fast path that never ran cannot count.

Three switches say where the cost went:

- `--phases` times every tick phase (entities, TileEntities, scheduled and random ticks, chunk
  generation, population, lighting, network, saves and the loaders' tick hooks) and the game thread's
  allocation and GC, and judges each one like the tick.
- `--flame` samples with JFR: each mod's share of the tick, split by the phase it ran in, the hook it
  was entered through, its allocation rate, each entity and TileEntity type, GC pauses, and a flame
  graph per build.
- `--journey` picks what runs. `server` (the default) ticks the official server with your script.
  `client` and `render` fly a camera through a ten-phase journey (still view, yaw, pitch, strafe,
  dolly, orbit, vertical scan, a pass behind a wall, chunk teleports and recovery) and time every
  frame by render phase (world, chunk rebuilds, entities, TileEntity renderers, particles, GUI).

The two camera journeys differ in what they measure:

| Journey | Runs on | Frame time | Behaviour compared |
| --- | --- | --- | --- |
| `client` | the client lockstep, GL calls to a stand-in | the CPU side of each frame | the lockstep trace |
| `render` | headless Mesa llvmpipe, one client process | tick, frame and `glFinish` | a hash of every frame's pixels |

Use `render` for renderers and anything the GPU path touches; it also takes `--flame`. By default the
camera circles an arena with mobs, signs, a spawner, torches in rain and the wall. To fly around your
own blocks, give it a render scene and the point to circle:

```text
journey render
scene my-machines.scene
focus 0.5 64 8.5
```

With either of the first two, one more run of A without them must reproduce A's behaviour
(`instrumentation: neutral`). Write the comparison as a lab file and run it:

```text
worldline-lab 1
# Does caching the position hash keep every TileEntity result and make ticks faster?
name lab-te-cache
base modloadermp
a lab-te-1.0
b lab-te-1.1
script lab-te.script
rounds 3
journey server
phases on
flame on
```

```sh
worldline doctor profile --lab lab-te.lab
```

Paths are relative to the lab file; unknown keys and values are refused. The output under
`local/pack-doctor/profile/` is the Doctor report of build B with an Optimization lab section
(`report.html`, `report.json`), `profile.json` with every run, and the flame graphs. A camera journey
adds frame time along the journey, p50 and p99 per journey phase, and the worst frame after each
phase change with the render phase that caused it. The CLI prints the phase with the largest change
and every robust metric. `worldline doctor report REPORT --author NAME`
exports the section with only that author's mods. A later profile run with `--baseline
local/pack-doctor/profile/<lab>/profile.json` marks each metric better, worse or the same.

## Check that frames render cleanly

A renderer that pushes a GL matrix without popping it breaks later frames: the stack fills, every
push after that fails with `GL_STACK_OVERFLOW`, and item icons draw wrong. `worldline doctor health`
finds it:

```sh
worldline doctor health my-pack/ --base modloadermp --frames 60 --deep --prove
```

It renders 60 frames of the camera journey on headless Mesa and prints a verdict (`clean`,
`leaking`, `erroring` or `throwing`), the culprit (the phase, the first mod hook that returned at
another stack depth, and its mod), and `pixel proof: identical` when the frames match a run with
the probe off. For a pack that runs on another loader, put the probe into its own launch:

```sh
worldline doctor health --attach run/ --deep --java /path/to/jdk8/bin/java
# add the printed options to the game's java command, play, quit
worldline doctor health --read run/ --mods .minecraft/mods --mods .minecraft/jarmods
```

The [reference](../reference/pack-doctor.md#render-health) lists what each verdict reports.
