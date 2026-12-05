---
title: Playtest file formats
description: Fields and rules of every file Playtest reads or writes, from worldline-scenario 2 and its compiled targets to project configuration, snapshots, artifacts and reports.
status: stable
since: 2.0
order: 3
---

# Playtest file formats

Every file here is UTF-8 text with LF line endings unless the section says otherwise.

## worldline-scenario 2

A scenario file (`.wlscenario`) describes one run of one evidence domain.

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

## worldline-test.properties

Read by `worldline test` with no subcommand from the current directory.

```properties title="worldline-test.properties"
format=1
source=build/spec-classes
spec=*
classpath=libs/my-mod.jar
provider=b1.7.3
reporter=default,junit
artifacts=build/worldline/results
snapshots=snapshots
runtime.lock=.worldline/official-runtime.lock
overlay=false
```

| Key | Required | CLI option |
| --- | --- | --- |
| `format` | yes, `1` | none |
| `source` | yes | the spec JAR or class directory |
| `spec` | no, `*` | the spec class |
| `classpath`, `mod`, `world`, `provider`, `reporter`, `artifacts`, `snapshots` | no | the option of the same name |
| `runtime.lock` | no | `--runtime-lock` |
| `overlay` | no, `false` | `--overlay` when `true` |

Any other key fails with `unknown test project property`. A present key with a blank value fails.

## worldline.toml

Written by `worldline init` next to `build.gradle.kts`. A strict subset of TOML: `key = "value"`
lines, `[section]` headers and `#` comments; every value is a double-quoted string.

| Key | Default | Use |
| --- | --- | --- |
| `runtime` | `b1.7.3` | Gradle extension `runtime` |
| `profile` | `b173-local` | Oracle profile in `~/.worldline/config.toml` |
| `noRuntime` | `false` | Gradle extension `noRuntime` |
| `loader` | `modloader` | Descriptive |

## ~/.worldline/config.toml

The same TOML subset. A profile names the official JARs once for every project:

```toml title="~/.worldline/config.toml"
[profiles.b173-local]
clientJar = "/path/to/minecraft-b1.7.3-client.jar"
serverJar = "/path/to/minecraft-b1.7.3-server.jar"
retroMcp = "/path/to/retromcp"
```

The Gradle plugin resolves each JAR in this order: Gradle property (`worldline.clientJar`,
`worldline.serverJar`, `worldline.retroMcpRoot`), environment variable (`WORLDLINE_CLIENT_JAR`,
`WORLDLINE_SERVER_JAR`, `WORLDLINE_RETROMCP_ROOT`), the profile, then
`.local/oracles/b1.7.3/minecraft.jar` and `minecraft_server.jar`. `WORLDLINE_ARTIFACT_ROOT`
replaces the last step with `<root>/b1.7.3/`.

## Snapshots

`toMatchSnapshot(name)` stores one file per test and name: `<snapshots>/<test path>--<name>.wlsnap`,
with characters outside `[A-Za-z0-9._-]` replaced by `-` and the file name cut to 96 characters.
A test `snapshot` with `toMatchSnapshot("greeting")` writes `snapshot--greeting.wlsnap`. The
file holds the rendered value, for example `"hello"` with its quotes. Without
`--update-snapshots`, a missing file fails with `snapshot is missing; rerun with
--update-snapshots` and a different value with `snapshot does not match`. Renaming a test or a
`describe` block orphans its snapshot.

## Artifacts

Each test gets `<artifacts>/<id>/`, where `id` is `t` followed by 16 hex digits of
SHA-256(spec, path, index). Files written there:

| File | When |
| --- | --- |
| any `attach(...)` name | the test attached it |
| `failure.txt` | the test failed: exception class and message |
| `failure.wltrace` | the test failed with a runtime: canonical per-tick trace |
| `failure.wlsnapshot` | the test failed and the runtime supports snapshots |
| `failure.wlscenario` | the test failed and used named steps |
| `failure.gui.txt`, `failure.gui.ppm` | the test failed and the runtime has a UI tree, or a screenshot |
| `failure.gui-capture.txt` | the UI capture itself failed |
| `failure.wlmtest` | the test failed with `--mod` |
| `minimized.wlscenario`, `minimization.txt` | `--minimize` result or its error |
| `timeout.wltrace`, `timeout.wlsnapshot`, `timeout-inventory.txt` | the attempt timed out |

The canonical trace records `tick`, `time`, `health`, `slot`, `x_bits`, `y_bits`, `z_bits` and
`entities` at start and after every tick.

Output paths under `testkit/release/`, `smokes/` or `artifacts/` are refused with `cannot target
protected evidence path`.

## JSON report

`--reporter=json` writes one object:

```json title="build/report.json (first test, wrapped)"
{"version":1,"passed":false,"durationMillis":59,"fatalError":null,"tests":[
 {"id":"tccd6ac38ddf93bc3","path":"selectors > glass is block 20","status":"failed",
  "durationMillis":6,"seed":173,"attempts":1,"errorType":"worldline.test.WorldlineAssertionError",
  "errorMessage":"values are not equal","expected":"21","received":"20",
  "divergenceTick":-1,"divergenceField":null,"divergenceRole":null}, ...]}
```

`status` is `passed`, `failed`, `skipped`, `todo`, `interrupted` or `flaky`. `divergenceTick` is
`-1` when no game read happened before the assertion.

## JUnit XML

`--reporter=junit` writes one `<testsuite name="Worldline Test">` with one `<testcase>` per test,
`classname` the spec class and `name` the test path, and a `seed` property. Failed, interrupted
and flaky tests get `<failure>`; skipped and todo tests get `<skipped>`.

## worldline.playtest.report.v1

`tools/replay/playtest_report.py` writes `report.json`, `junit.xml` and `index.html`. The JSON has
`schema`, `summary` (passed, failed and skipped counts per game, variant and domain), `checks`,
`coverage` and `contracts`. See [reports](../../../guides/playtest/reports/reading-results.md).
