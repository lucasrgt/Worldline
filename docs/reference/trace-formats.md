---
title: Trace formats
description: The compiled targets, probe traces and diff reports Worldline records and compares.
status: stable
since: 2.0
---

# Trace formats

Look up what `worldline testkit compile` produces for each domain, the line layout of a probe trace, and the fields of
a `worldline-diff 2` report. Playtest users don't need these; they are the formats behind Worldline's own evidence.

## Compiled targets

`worldline testkit compile` prints one of these formats. The file name in the scratch directory is
`<name>.<extension>`.

| Variant, domain | Target | Extension | Official recorder |
| --- | --- | --- | --- |
| vanilla, `server-simulation` | `lockstep-script 1` or `2` | `script` | `Gate.java --server-lockstep run` |
| vanilla, `client-simulation` | `client-script 1` | `script` | `clientstep/ClientLockstep.java run` |
| vanilla, `worldgen` | `worldgen-spec 1` | `worldgen` | `terrain/TerrainOracle.java run` or `real-start` |
| vanilla, `saves` | `saves-spec 1` | `saves` | `saves/SavesOracle.java <case>` |
| vanilla, `rendering` | `render-scene 1` | `scene` | `render/RenderOracle.java verify <scene>` |
| vanilla, `protocol` | `protocol-spec 1` | `protocol` | `wire/WireOracle.java record` |
| `modloadermp+worldline-probe` | `probe-spec 1` | `probe` | `mods/probes/modloader/BuildModLoaderProbe.java`, `SmokeModLoaderProbe.java` |
| `stationapi+worldline-probe` | `probe-spec 1` | `probe` | `mods/probes/stationapi/BuildStationApiProbe.java`, `SmokeStationApiProbe.java` |

The recorders read their traces from `.worldline/lockstep/<name>.trace`,
`.worldline/clientstep/<name>.trace`, `.worldline/terrain/adhoc-<seed>-dim<d>.trace`,
`.worldline/saves/<case>.digest`, `.worldline/render/runs/official-1/<scene>.evidence` and
`<work>/<name>/wire/session.trace`.

## probe-trace 1

The normalized trace of a probe run. Lines in order: `probe-trace 1`, `game`, `variant`,
`domain`, `loader`, `side`, `artifact.verify PASS`, one `probe.build.<target> bytes=N
sha256=HEX` per reproducible build, then, from the run log, `registered ...`, `mod.loaded ...`,
`client.check ...`, `packet.rx ...`, `world.ready true` and `smoke.result <marker>`, and last
`end <line-count>`.

## worldline-diff 2

```text
worldline-diff 2
domain=server-simulation
status=DIVERGED
expected.label=baseline:expected.trace
actual.label=external-candidate
first.unit.kind=tick
first.unit=tick 12
first.field=block(3,64,0)
first.line=48
first.expected=...
first.actual=...
total.diffs=3
detail=...
```

A match has only the first five lines with `status=MATCH`. Units and fields by trace:

| Trace | `first.unit` | Fields |
| --- | --- | --- |
| `lockstep-trace` | `tick N` or `setup` | `summary.<key>`, `block(x,y,z)`, `entity(id:name).<col>`, `player(idx).<key>`, `digest.<key>` |
| `client-trace` | `tick N` | `summary.<key>`, `player.<col>`, `inventory.<key>`, `block(x,y,z)`, `digest.<key>` |
| `terrain-trace` | `chunk (cx,cz)` | `blocks`, `meta`, `skylight`, `blocklight`, `height`, `biomes`, `populated` |
| `render-evidence` | `frame <scene>` | `rgba_sha256`, `non_black_pixels`, `channel_mean`, `hist_*_16`, `luma_grid[row]` |
| `saves-digest` | `<file>` or `<file> chunk (cx,cz)` | `raw_sha256`, `nbt_sha256`, `comp_sha256`, `size`, `sector` |
| `wire-trace` | `<DIR> #<seq> 0x<HH> <Name>` | semantic packet fields, `raw_sha256` |
| `probe-trace` | the marker word | key-value fields of the line |

