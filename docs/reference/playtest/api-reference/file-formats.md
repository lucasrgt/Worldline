---
title: Scenario and trace formats
description: The playtest-scenario 1 file you write in src/playtest/scenarios, and today's worldline-scenario 2 grammar with its options, observations, compiled inputs and diff format.
status: draft
since: 2.0
order: 4
---

# Scenario and trace formats

Look up a line of a scenario file, an input or an observation. Every file here is UTF-8 text with LF line endings.
Project, snapshot, artifact and report files are in [project files](project-files.md).

## Scenario files

A scenario file is one test: its start state, its inputs on fixed ticks and its checks. It lives in
`src/playtest/scenarios/` and ends in `.scenario`. Scenario files are planned for 2.0; today the format is
[worldline-scenario 2](#today-worldline-scenario-2).

```text title="src/playtest/scenarios/pump-line.scenario"
playtest-scenario 1
# A lever starts the pump line; the tank is full after 200 ticks.
name pump-line
seed 173
fixture pump_line
environment night_rain
ticks 200
@ 1 use 0 2 1 1 none 0 0
observe block 8 1 2 examplemod:tank 15
observe snapshot
```

### Lines

| Line | Required | Meaning | Default |
| --- | --- | --- | --- |
| `playtest-scenario 1` | yes | The format; first line that isn't a comment | |
| `name <id>` | yes | The test's name in the report | |
| `ticks <n>` | yes | How many ticks the scenario runs | |
| `seed <n>` | no | The world seed | `[runtime] seed` in playtest.toml, else `173` |
| `fixture <name>` | no | A [fixture](../../../guides/playtest/learn/worlds-and-fixtures.md) to place before the first tick | the generated world |
| `environment <name>` | no | A named [environment](../../../guides/playtest/learn/environments-and-batches.md) | daytime, clear weather |
| `time <t>`, `rain`, `thunder`, `difficulty <n>`, `spawn <x> <y> <z>` | no | One environment setting | |
| `players <n>` | no | Players `player0` to `player(n-1)` | `1` |
| `@ <tick> <op> [args...]` | no | One input on one tick | |
| `observe <kind> [args...]` | no | One check after the last tick | |

`#` starts a comment, at the start of a line or after a space. Header lines come once each, in any order. An unknown
line fails with `line N: unknown scenario directive: <word>`.

### Inputs

`<tick>` is a whole number from 1 to `ticks`. Lines are sorted by tick and keep the file order within a tick. With a
`fixture`, positions count from the fixture's lowest corner. Every op and its arguments are in
[inputs](../../../guides/playtest/scripts-and-inputs/scenario-inputs.md).

### Checks

| Line | Passes when |
| --- | --- |
| `observe block <x> <y> <z> <block> <meta>` | The block at that position has that id and metadata |
| `observe slot player<P> <slot> <item> <count>` | That slot of the player's inventory holds that stack |
| `observe snapshot` | The run matches `__snapshots__/<name>.snap` next to the scenario; `-u` writes it |

A failed check points at its line, as `pump-line.scenario:9`.

## Today: worldline-scenario 2

Today a scenario file (`.wlscenario`) describes one run of one evidence domain, a part of the game the run records,
such as the server simulation.

```text title="scenario.wlscenario"
worldline-scenario 2
# comments start with # at a line start or after whitespace
name redstone-clock
game b1.7.3
variant vanilla
domain server-simulation
seed 17320110707
ticks 60
@ 1 set 0 ~0 0 55 0
observe min-ticks 60
```

### Lines

| Line | Required | Rule |
| --- | --- | --- |
| `worldline-scenario 2` | yes | First non-comment line |
| `name <id>` | yes | `[a-z0-9][a-z0-9._-]*`; also names the scratch directory |
| `domain <domain>` | yes | `server-simulation`, `client-simulation`, `protocol`, `worldgen`, `saves` or `rendering` |
| `game <version>` | no | Default and only accepted value: `b1.7.3` |
| `variant <variant>` | no | `vanilla` (default) or `loader+mod[+mod...]`; mod ids are sorted and must be unique |
| `<option> <value>` | no | A shorthand option from the table below; each option once |
| `option <key> <value>` | no | Any other option key, `[a-z0-9][a-z0-9._-]*` |
| `@ <tick> <op> [args...]` | no | A tick-scheduled input (`server-simulation`, `client-simulation`) |
| `step <op> [args...]` | no | A declarative step (other domains and mod variants) |
| `observe <kind> [args...]` | no | An assertion on the recorded trace |

Tokens split on whitespace. Unknown keywords fail with `line N: unknown scenario directive`.
`ScenarioFormat.parse(ScenarioFormat.format(s))` returns an equal scenario; `format` writes
options in insertion order, then steps, then observations.

### Shorthand options

`seed`, `ticks`, `preload`, `mobs`, `anchor`, `digest-every`, `dimension`, `mode`, `world`,
`render`, `difficulty`, `entity-radius`, `case`, `scene`, `side`, `graphics`, `render-distance`,
`gui-scale`, `time`, `weather`, `partial-ticks`, `screen`, `hide-gui`, `health`, `air`, `held`,
`script-version`, `nether`, `pvp`, `rand-seed`, `dist-seed`, `math-seed`, `entity-seed`,
`container-seed`, `display-seed`, `nether-rand-seed`, `nether-dist-seed`, `probe`, `runs`,
`camera`.

### Options by domain

Defaults are what the compiler writes when the option is absent.

#### server-simulation (vanilla)

| Option | Default | Rule |
| --- | --- | --- |
| `seed` | `17320110707` | World seed |
| `ticks` | `100` | Positive |
| `preload` | `16` (`196` for version 2) | 0 to 196; version 2 requires 196 |
| `digest-every` | `20` | Positive |
| `mobs` | `0` | `0`, `1`, `true` or `false` |
| `anchor` | `0.5 64 0.5` (`none` for version 2) | Anchor player offset, or `none` |
| `rand-seed`, `dist-seed`, `math-seed`, `entity-seed`, `container-seed` | `17320110701` to `17320110705` | Random role seeds |
| `nether-rand-seed`, `nether-dist-seed` | `17320110711`, `17320110712` | Version 2 only |
| `nether`, `pvp` | absent | `0` or `1`; version 2 only |
| `time` | absent | Version 2 only |
| `script-version` | `1` | `2` forces `lockstep-script 2` |

The compiler emits `lockstep-script 2` when `script-version` is `2`, when `nether`, `pvp` or
`nether-rand-seed` is set, or when a step uses an op outside version 1. Steps must be `@` lines
with ticks from 1 to `ticks`; they are sorted by tick.

Version 1 ops: `set`, `fluid`, `use`, `ignite`, `break`, `spawn`, `item`. Version 2 adds `login`,
`logout`, `move`, `look`, `movelook`, `flying`, `steer`, `slot`, `dig-start`, `dig-finish`,
`dig-status`, `drop`, `place`, `use-air`, `attack`, `interact`, `click`, `close`, `respawn`,
`swing`, `sneak`, `wake`, `chat`, `sign`, `pset`, `pitem`, `pspawn`. Arguments are those of the
[server lockstep script](../../server-simulation.md#script-format-lockstep-script-1).

#### client-simulation (vanilla)

| Option | Default | Rule |
| --- | --- | --- |
| `seed` | `17320110709` | World seed |
| `ticks` | `60` | 1 to 5999 |
| `world` | `flat` | `flat` or `generated` |
| `render` | `none` | `none` or `frames` |
| `difficulty` | `1` | 0 to 3 |
| `digest-every` | `20` | Positive |
| `entity-radius` | `12` | Positive |
| `rand-seed` to `display-seed` | `101` to `106` | Random role seeds |

Steps are `@` lines with ticks from 0 to `ticks`. Ops: `key`, `mouse`, `wheel`, `turn`, `look`,
`slot`, `outside`, `button`, `respawn`, `set`, `fill`, `give`, `clear`, `tp`, `time`, `health`,
`spawn`, `item`, `kill`. Arguments are those of the
[client script](../../client-simulation.md).

#### worldgen

| Option | Default | Rule |
| --- | --- | --- |
| `mode` | `origin-halo` | `origin-halo` or `real-start` |
| `seed` | `17320110707` | World seed |
| `dimension` | `0` | `0` or `-1` |

`step` lines are copied into the compiled spec. The official run uses only `mode`, `seed` and
`dimension`.

#### saves

| Option | Default | Rule |
| --- | --- | --- |
| `case` | `fresh-world` | `fresh-world`, `fresh-world-stop`, `scripted-world`, `scripted-world-stop`, `roundtrip-reload`, `roundtrip-reload-stop`, `autosave-unload-reload` |

`step` lines are copied into the compiled spec. The official run uses only `case`.

#### rendering

| Option | Default |
| --- | --- |
| `scene` | the scenario name |
| `world` | `overworld` |
| `seed` | `17320110707` |
| `preload` | `6` |
| `camera` | `0.5 ~2.0 0.5 0.0 0.0` |
| `graphics` | `fancy` (`fancy` or `fast`) |
| `render-distance` | `1` |
| `gui-scale` | `2` |
| `time` | `1500` |
| `weather` | `clear` |
| `partial-ticks` | `0.0` |
| `ticks` | `20` |
| `screen` | `none` |
| `hide-gui`, `health`, `air`, `held` | absent |

Steps must be `step` lines with one of `armor`, `hotbar`, `inv`, `chest-item`, `furnace-item`,
`craft-item`, `furnace-state`, `fill`, `block`, `sign`, `spawner`, `mob`, `drop`, `minecart`,
`boat`, `arrow`, `painting`. The official run renders the committed scene whose name is `scene`;
see [rendering](../../rendering.md).

#### protocol

| Option | Default | Rule |
| --- | --- | --- |
| `mode` | `record` | `record` or `verify` |

Steps are copied into the compiled spec. The official run records the default wire session.

#### Mod variants

A variant other than `vanilla` compiles to `probe-spec 1` for every domain. The loader must be
`modloadermp` or `stationapi` and every mod `worldline-probe` or `worldline`.

| Option | Default | Rule |
| --- | --- | --- |
| `side` | `server` | `server`, `client` or `all` |
| `runs` | `2` | 1 to 4 headless runs that must agree |

`step` lines are copied into the compiled spec. The official run always verifies the artifacts,
builds the probe reproducibly and runs it `runs` times.

### Observations

| Kind | Arguments | Passes when |
| --- | --- | --- |
| `twins-match` | none | The candidate matched the baseline; always true without a candidate |
| `contains` | text... | The trace contains the arguments joined by spaces |
| `marker` | text... | Same as `contains` |
| `line-prefix` | text... | A trace line starts with the joined arguments |
| `sha256` | hex | The trace's SHA-256 equals the value |
| `min-ticks` | n | The highest `t <tick>` line is at least n |
| `block-state-seen` | id [meta] | A `b` line has this block id (and metadata) |
| `block-changes-at-least` | n | At least n `b` lines |
| `chunk-count` | n | The `end <n>` line equals n |
| `populated-all` | none | Every chunk line ends with ` populated=1` |
| `chunk-field` | cx cz key value | The chunk line `cx cz ...` contains `key=value` |

Any other kind fails the run with `unsupported observation kind`.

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

## Next

- [Project files](project-files.md): configuration, snapshots, artifacts and reports.
