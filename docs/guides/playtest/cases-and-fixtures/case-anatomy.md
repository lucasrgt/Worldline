---
title: Case anatomy
description: What a Playtest case is made of, how the fixture sets the start state, and how seeds, worlds and start options pick exactly one game.
status: stable
since: 2.0
order: 1
---

# Case anatomy

Write a case so that every run of it starts from the same state and gets the same inputs. A
case is a Java test, a scenario file or a lockstep script; each names its fixture (seed, world,
loader and start state) and its inputs.

```text
case ──▶ fixture ──▶ inputs ──▶ trace ──▶ evidence
test,    seed, world,  ticks,     per tick   assertion, snapshot,
scenario variant,      packets,              frozen hash or PIN
or script start state  clicks
```

## The three forms

### Java spec

```java title="src/test/java/example/GlassSpec.java"
test("glass survives a tick", worldline()
        .runtime("b1.7.3")            // which game
        .seed(173L)                   // fixture: seed
        .world("worlds/flat")         // fixture: world path (b1.7.3 uses its name)
        .run(context -> {
            context.setBlock(pos(8, 65, 8), block("b1.7.3:glass"));   // input
            context.tick();                                         // time
            expect(context.block(pos(8, 65, 8)))                    // assertion
                    .toEqual(block("b1.7.3:glass"));
        }));
```

The fixture is the provider, seed, world and mod. Settings left out of `worldline()` come from
the command line (`--seed`, `--world`, `--mod`). The evidence is the assertion, plus a snapshot
file when you use `toMatchSnapshot`.

### Scenario

```text title="cases/glass-drop.wlscenario"
worldline-scenario 2
name glass-drop
domain server-simulation
seed 17320110707
ticks 40
mobs 0
@ 5 set 0 ~0 0 20 0
@ 20 break 0 ~0 0
observe min-ticks 40
```

The fixture is the header: domain, variant, seed, the random-role seeds and start options. The
inputs are the `@` or `step` lines. The evidence is the official trace, and a saved copy of it
you pass back with `--baseline`.

### Lockstep script

```text title="local/evidence/b1.7.3/stationapi+my-mod/server-simulation/place.script"
lockstep-script 3
seed 17320111301
rand-seed 17320111341
dist-seed 17320111342
math-seed 17320111343
entity-seed 17320111344
container-seed 17320111345
nether-rand-seed 17320111346
nether-dist-seed 17320111347
mobs 0
preload 196
anchor none
ticks 60
digest-every 20
loader fabric-loader-0.19.3 <sha256>
loader babric-intermediary-b1.7.3 <sha256>
loader stationapi-2.0.0-alpha.6.5 <sha256>
mod my-mod <sha256>
mod-config <sha256>
mod-seed 17320111300
@ 1 login 0 player0 1
@ 17 pset 0 0 -1 0 my-mod:my_block 0
@ 20 set 4 ~0 4 my-mod:my_block 0
```

The fixture is the header and the variant PIN next to the script. The evidence is the trace
hash in `traces.sha256`, written by `freeze` and checked by `verify`. A scenario compiles to
this same format for vanilla server runs.

## Seeds

Every source of randomness has its own seed, so a case never depends on the wall clock or on
the order of unrelated events.

| Seed | Used for | Spec | Scenario and script key |
| --- | --- | --- | --- |
| World seed | terrain, spawn point | `--seed`, `worldline().seed(...)` (default 173) | `seed` |
| `World.rand` | random ticks, weather, mob AI | from the runtime | `rand-seed` |
| `distHashCounter` | world hash counter | from the runtime | `dist-seed` |
| `Math.random()` | item, living entity and TNT constructors | from the runtime | `math-seed` |
| Entity generators | each entity, `entity-seed + entityId` | from the runtime | `entity-seed` |
| Container generators | chest, furnace, dispenser, item, explosion | from the runtime | `container-seed` |
| Nether world | its own `World.rand` and hash counter | n/a | `nether-rand-seed`, `nether-dist-seed` |
| Mod generators | `new Random()` in mod classes, by class and site | n/a | `mod-seed` |
| Client display | torch smoke, fire and portal particles | n/a | `display-seed` (client scenarios) |

The scenario defaults are in [file formats](../../../reference/playtest/api-reference/file-formats.md#options-by-domain).
Write every seed out in a case you plan to keep: the defaults can change, your file cannot.

## Worlds

| Form | World |
| --- | --- |
| Spec, `b1.7.3` | A fresh in-memory world from the seed per attempt; `--world` only names it |
| Spec, other runtimes | A fresh directory per attempt under `--world` (`<loader>-<session>/`) |
| Server scenario or script | A new world from `seed`, with `preload` blocks of spawn chunks loaded |
| Client scenario | `world flat` (a flat test world) or `world generated` (from `seed`) |
| Saves scenario | The named case, for example `fresh-world` or `roundtrip-reload` |

No spec run can leak world changes into the next attempt: the b1.7.3 world lives in memory and
the other runtimes create a new directory for every session.

## Start states

A server script can start from a saved state instead of a new world. Version 2 and later accept
`time T`, `rain T R`, `thunder T R` and `spawn X Y Z`; any of them except `time 0` writes a
`level.dat` before the world is built, as a server restarted on an existing world would read it.
`nether 1` turns allow-nether on, so the Nether is preloaded around its own spawn and ticked.

```text
time 13000
rain 0 6000
spawn 0 64 0
```

A client scenario starts with `difficulty`, `world` and the `health`, `time` and `set` inputs at
tick 0. A rendering scenario sets `time`, `weather`, `camera`, `graphics`, `held`, `health` and
`air` before its first frame.

## Next

- [Freezing and verifying](freezing-and-verifying.md): turn a run into evidence, and check it
  after each change.
- [Determinism](determinism.md): what makes two runs differ, and how Playtest stops it.
