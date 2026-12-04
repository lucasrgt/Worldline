---
title: Checking a mod pack
description: Run a Pack Doctor checkup, read the report, send a private report to a mod author, and carry worlds across an ID change.
status: stable
since: 2.0
---

# Checking a mod pack

This guide checks a pack with Pack Doctor, sends each mod author a private report about their own mods,
and moves a world across a pack update whose ids changed. Run every command from the repository root with
Python 3.11 or later and JDK 21. The [Pack Doctor reference](../reference/pack-doctor.md) lists every
check and format; see [Using Worldline for your mod](use-it-for-your-mod.md) for ModLoader, Forge,
StationAPI, and Ornithe setup and scenario authoring.

## Keep third-party data local

Mod archives, configs, findings and reports about third-party mods stay in the ignored `local/` tree.
They never enter commits, issues or public channels. Pack Doctor writes everything under
`local/pack-doctor/`; keep the pack itself under `local/` as well. Send a report to a mod's author
only with the pack maintainer's agreement, privately, and give the author time to answer before
anything about the problem becomes public.

## 1. Describe the pack

Point Pack Doctor at a folder of archives, or write a manifest that names each mod, its author, the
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
tools/packdoctor/pack-doctor check local/packs/my-pack/pack.json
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
tools/packdoctor/pack-doctor check local/packs/my-pack/pack.json --runtime
```

The runtime checks run the pack on the official server JAR through Worldline's lockstep harness: a boot,
a smoke in the overworld and the nether, a save and reload, the crafting and furnace tables, and group
tests that charge tick time, memory and worldgen to single mods. Each run is about half a minute and
takes one game JVM slot. On a busy workstation, run them on a separate machine.

## 4. Compare against the last release

Keep each release's `report.json` and pass it as the baseline:

```sh
tools/packdoctor/pack-doctor check local/packs/my-pack-1.1/pack.json --baseline local/pack-doctor/reports/my-pack-1.0/report.json
```

Each finding is then new or still open, and the findings that are gone are listed as fixed.

## 5. Send each author their report

```sh
tools/packdoctor/pack-doctor report local/pack-doctor/reports/my-pack/report.json --author "First Author"
```

This writes `authors/report-First-Author.html` and `.json` next to the report. The file holds only that
author's mods and their findings; everything else is left out of the data, not hidden. A finding about
a conflict still names the other mod involved, because the fix depends on it.

## 6. Ship an update without breaking worlds

Before releasing a new version of the pack, diff it against the old one:

```sh
tools/packdoctor/pack-doctor diff local/packs/my-pack-1.0/pack.json local/packs/my-pack-1.1/pack.json
```

Every block, item, entity or TileEntity id that moved or vanished is a broken finding, because Beta saves
store numeric ids. The diff writes `idmap.json`. `pack-doctor integrity` builds a world with every mod
block, item and entity on the old pack, loads it on the new one and reports what changes, then heals it
and proves the healed world equal to one built on the new pack. Players can then heal their own worlds:

```sh
tools/packdoctor/pack-doctor heal saves/MyWorld --from old/pack.json --to new/pack.json --out local/healed
```

Heal always writes a copy. Ids it cannot map, such as the blocks of a removed mod, are counted in
`heal.json` and left as they are.

## Compare two builds (optimization lab)

`pack-doctor profile` runs build A and build B of a mod or pack on the official server with the same script, in
counterbalanced rounds (A, B, B, A), and reports two verdicts:

- **Behaviour:** `identical` when every run of both builds produced the same trace, `changed` with the first
  differing trace line, `unstable` when two runs of one build disagree.
- **Cost:** `robust` when every round moves the same way and the median tick change is more than twice the
  noise, `contextual` when the direction holds within the noise, `inconclusive` otherwise.

A cost win with changed behaviour is reported as a change, not as an optimization. With `activation`, every B run's
log must match the pattern, so a fast path that never ran cannot count.

Write the comparison as a lab file and run it:

```text
worldline-lab 1
# Does the ocean-only generation check keep the world and make ticks faster?
name coral-reef-ocean-check
base modloadermp
a builds/coral-reef-1.0
b builds/coral-reef-1.1
rounds 3
ticks 400
activation ocean-only generation
```

```sh
python3 tools/packdoctor/pack_doctor.py profile --lab coral-reef.lab
```

Paths are relative to the lab file; unknown keys are refused. The report is `profile.json` under
`local/pack-doctor/profile/`, with every run's trace hash, tick median, p99, RSS and boot time.
