---
title: Scenario, fixture and trace formats
description: The playtest-scenario 1 file you write in src/playtest/scenarios, the .fixture files in src/playtest/fixtures, and today's worldline-scenario 2 grammar with its options, observations, compiled inputs and diff format.
status: draft
since: 2.0
order: 4
---

# Scenario, fixture and trace formats

Look up a line of a scenario file, a fixture file, an input or an observation. Every file here is UTF-8 text with LF
line endings. Project, snapshot, artifact and report files are in [project files](project-files.md).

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

## Fixture files

A fixture file is a small structure that a test builds before its first tick. It lives in `src/playtest/fixtures/`,
ends in `.fixture`, and is usually written by [`playtest export`](../../../guides/playtest/learn/worlds-and-fixtures.md#capture-a-structure-with-playtest-export).

```playtest-fixture title="src/playtest/fixtures/pump_line.fixture"
# pump_line 9 x 4 x 5
0 0 0  b1.7.3:stone
0 1 2  examplemod:pump
0 2 1  b1.7.3:lever:1
3 1 0  b1.7.3:chest  {Items: [{Slot: 0, id: 263, Count: 16}]}
8 1 2  examplemod:tank
```

### Line kinds

A fixture has a header line, then one block line per block that is not air:

```text
# <name> <W> x <H> x <D>
<x> <y> <z>  <namespace>:<block>[:<meta>]  [{<data>}]
```

- **Header:** the first line. It gives the fixture's name and its size along x, y and z.
- **Block:** a position, a block id with optional meta, and optional block entity data, separated by spaces.
- **Comment:** any later line starting with `#`. Comments and blank lines are ignored.

A fixture has no entity lines: mobs, dropped items, minecarts and paintings are not part of it, and `playtest export`
leaves them out. Spawn them in the test with `ctx.spawn(type, at)` and `ctx.spawnItem(item)`.

### Positions and order

- `x`, `y` and `z` are whole numbers counted from the fixture's lowest corner, from 0 to the size minus 1. `y` is up.
- A position appears at most once. A position with no line is air; air is never written.
- Fields are separated by spaces. `playtest export` puts two spaces before the block and before the data.
- `playtest export` sorts lines by `x`, then `y`, then `z`. Exporting an unchanged structure gives the same file, and a
  changed block shows as a one-line diff. Playtest reads the lines in any order.

### Blocks and meta

- The namespace is `b1.7.3` for vanilla blocks and your mod id for your own: `b1.7.3:chest`, `examplemod:pump`.
- `:meta` is the block's metadata, 0 to 15. It is 0 when left out, and `playtest export` leaves it out when it is 0.
- What a meta value means depends on the block: a lever's direction, a wool colour, a door's half and state.

### Block entity data

`{…}` sets the block entity of a block that has one: chest contents, furnace fuel, sign text. Playtest writes the
block entity's `id` and its `x`, `y` and `z` itself; leave them out. The data is written like the game's NBT, in this
subset; `playtest export` leaves out what a new block has anyway, such as empty slots and a damage of 0:

| Written as | Value |
| --- | --- |
| `{Key: value, ...}` | A compound of named values |
| `[a, b, ...]` | A list |
| `16`, `-3` | A whole number, stored with the type the key has in the game |
| `0.5` | A decimal number |
| `"text"` | A string; `\"` and `\\` escape a quote and a backslash |
| `16b`, `16s`, `16L`, `0.5f`, `0.5d` | A byte, short, long, float or double, for keys the game does not define, such as your mod's |

A plain whole number on a key the game does not define is an int, and a plain decimal is a double.

### Vanilla block entity keys

These are the keys Beta 1.7.3 saves for each block entity, taken from the game's own save files. A key not listed
here is not read by the game.

| Block | Keys |
| --- | --- |
| Chest | `Items` |
| Furnace, lit or not | `Items`, `BurnTime` (short, ticks of fuel left), `CookTime` (short, ticks the current item has cooked) |
| Dispenser | `Items` |
| Sign, standing or on a wall | `Text1`, `Text2`, `Text3`, `Text4` (string, up to 15 characters each) |
| Monster spawner | `EntityId` (string, the mob's save name such as `"Skeleton"` or `"Pig"`), `Delay` (short, ticks to the next spawn) |
| Note block | `note` (byte, 0 to 24) |
| Jukebox | `Record` (int, the record's item id; left out when empty) |
| Moving piston | `blockId`, `blockData`, `facing`, `progress`, `extending`; see the game's NBT |

Each entry of `Items` is one stack:

| Key | Type | Value |
| --- | --- | --- |
| `Slot` | byte | The slot: 0 to 26 in a chest, 0 to 8 in a dispenser, 0 input, 1 fuel and 2 output in a furnace |
| `id` | short | The item or block id, such as `263` for coal |
| `Count` | byte | The stack size |
| `Damage` | short | The item's damage or data value; 0 when left out |

A burning furnace with four iron ore in the input and eight coal as fuel:

```playtest-fixture
2 1 0  b1.7.3:lit_furnace  {BurnTime: 1200, CookTime: 135, Items: [{Slot: 0, id: 15, Count: 4}, {Slot: 1, id: 263, Count: 8}]}
```

A line that does not parse, a position outside the size, or a key on a block with no block entity fails the test
with the file and line, as `pump_line.fixture:4`.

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
| `domain <domain>` | yes | `server-simulation`, `lighting`, `client-simulation`, `protocol`, `worldgen`, `saves` or `rendering` |
| `game <version>` | no | Default and only accepted value: `b1.7.3` |
| `variant <variant>` | no | `vanilla` (default) or `loader+mod[+mod...]`; mod ids are sorted and must be unique |
| `<option> <value>` | no | A shorthand option from the table below; each option once |
| `option <key> <value>` | no | Any other option key, `[a-z0-9][a-z0-9._-]*` |
| `@ <tick> <op> [args...]` | no | A tick-scheduled input (`server-simulation`, `lighting`, `client-simulation`) |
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
[server lockstep script](../../server-simulation/formats.md#script-format-lockstep-script-1).

#### lighting (vanilla)

The options, steps and rules of `server-simulation`. The compiled script also has
`observe-light-updates 1`, so the trace has a `midlight` line for each light update between two
ticks.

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
| `trace` | `1` | 1 to 4: how much the trace [records](../../client-simulation/formats.md#feel-observations-client-trace-2); from 2 on, each sound with its place, volume and pitch, and the camera |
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
| `case` | `fresh-world` | `fresh-world`, `fresh-world-stop`, `scripted-world`, `scripted-world-stop`, `roundtrip-reload`, `roundtrip-reload-stop`, `autosave-unload-reload`, `level-dat-old-missing`, `level-dat-old-corrupt`, `corrupt-region-recovery`, `chunk-unload-save-reload`, `nether-regions`, `nether-regions-reload`, `multi-player-sessions`, `session-lock-contention`, `alpha-to-mcregion-convert`, `maps-worldsaveddata`, `maps-worldsaveddata-reload`, `tile-entities-edge-values`, `tile-entities-edge-reload`, `level-dat-atomic-swap`, `region-edge-limits`, `region-cache-eviction`, `all-entities-roundtrip`, `all-entities-reload`, `nbt-edge-and-guards`, `maps-bounds-and-sync`, `night-fight-at-4096` |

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
| `block-at` | tick x y z id [meta] | The last `b` line of that block up to the tick has this id (and metadata) |
| `player-at` | tick player key=value... | The player's `p` line in the tick has each value |
| `entities-at` | tick name count | The tick has this number of `e` lines with the name |
| `sound-at` | tick name [count] | A client asked for this sound in the tick, that many times when a count is given |
| `particle-at` | tick name [count] | The same for a particle |
| `line-at` | tick token... | A line of the tick starts with the tokens |
| `no-line` | token... | No line of any tick starts with the tokens |

The last seven kinds read one tick of a `server-simulation`, `lighting` or `client-simulation` trace:

- The lines of a tick are those from its `t <tick>` line to the next one. Tick 0 is the setup.
- `block-at` takes the coordinates of the script. In a server script `x` and `z` count from the spawn
  point and `y` is absolute; in a client script all three count from the origin. A trace has only the
  blocks that changed, so the observation fails for a block that never did.
- `block-at` and `entities-at` read the overworld of a server, and the world the player is in of a client.
- `player` is the name or the number of a server's player; for a client write any word, such as `player`.
  A client's position has the keys `x`, `y`, `z`, `mx`, `my`, `mz`, `yaw` and `pitch`. A decimal can be
  written as a number, `x=0.5`, or as the bits in the trace.
- `sound-at` takes the name the game uses, such as `step.grass`; doors, clicks and other world events are `x`
  lines with a number, so check them with `line-at TICK x 1003`. `line-at TICK t screen=-` checks that no window is
  open.
- In `line-at` and `no-line` the token `*` stands for any one word, and `key=value` matches anywhere in
  the line.

```text
@ 1 login 0 alice 0
@ 2 set 0 100 0 1 0
@ 2 set 1 100 0 1 0
@ 3 set 1 101 0 55 0
@ 5 set 0 101 0 76 5
observe block-at 4 1 101 0 55 0
observe block-at 30 1 101 0 55 15
observe player-at 40 alice hp=20 dead=0
observe no-line e * Creeper
```

A failure says what the trace has instead, such as `it is 55:14 since tick 5`. A mistake in an
observation is reported before the game runs.

A fresh server world starts with more than 200,000 scheduled block updates, and the game runs 1,000 of
them in a tick. Water, lava and falling sand that you place wait for their turn behind those; redstone
wire and blocks that lose their support change at once.

Any other kind fails the run with `unsupported observation kind`.

The compiled targets and trace formats that Worldline itself records are in [trace formats](../../trace-formats.md).

## Next

- [Project files](project-files.md): configuration, snapshots, artifacts and reports.
