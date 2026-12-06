---
title: Determinism
description: The contract that makes a Playtest test give the same result on every run and every machine, the mod code that breaks it, and how Playtest catches a break.
status: draft
since: 2.0
order: 1
---

# Determinism

A Playtest test gives the same result on every run, on every machine: a test that passes once passes always, and a
failure replays exactly from its seed. This holds as long as your mod keeps the contract below.

## What Playtest fixes

| Source of difference | What Playtest does |
| --- | --- |
| World and randomness | The world comes from the test's seed, and every random generator in the game, the loader and your mod is seeded from it |
| Game options | Each attempt starts from the same `options.txt`: render distance, graphics, GUI scale, key bindings and an 854 by 480 window |
| Time | The game moves only on `ctx.tick()`; there is no frame loop running on its own |
| The clock | The game's timers read a test clock that moves 50 milliseconds per tick, never the wall clock |
| Threads | The game runs on the test's thread; chunk loading and saving finish inside the tick that asked for them |
| Packets | Each client and the server handle received packets at a fixed point of their tick |
| State left by earlier tests | Each attempt gets a fresh world and a fresh game, with no static state from the attempt before |
| Java | The game runs on the Java 8 runtime Playtest downloads and pins by hash |

With these fixed, the only inputs to a test are its seed, its fixture and environment, and the calls it makes on
`ctx`, the [test context](../authoring/test-context.md). The seed and the tick in every failure are enough to replay it.

## What breaks it

Mod code breaks the contract when its result depends on something outside that list:

| Your mod | Breaks because | Do instead |
| --- | --- | --- |
| Reads `System.currentTimeMillis()` or `nanoTime()` for game logic | Real time differs per run | Count ticks |
| Starts a thread, a timer or an executor | Its work lands on an unknown tick | Do the work in the tick, or split it over ticks |
| Iterates a `HashMap` or `HashSet` keyed by objects without their own `hashCode` | The order changes per JVM | Use `LinkedHashMap`, or sort before iterating |
| Uses `ThreadLocalRandom` or `SecureRandom` | Playtest can't seed them | Use `new Random()` or the world's random |
| Reads a file or the network at run time | The content can change between runs | Ship the data in the mod JAR |

`new Random()` and `Math.random()` are safe: Playtest seeds them. The exact calls that count, and the traps that are
deterministic but still surprise, are listed in [determinism for cases](../cases-and-fixtures/determinism.md).

## Catch a break before the run

Before the first test, Playtest scans your mod's classes for the calls above. A finding stops the run and names the
class, the method and the call:

```playtest-output
 ERROR  determinism: examplemod reads the wall clock
        com.example.pump.PumpTile#updateEntity()V
        calls java/lang/System.currentTimeMillis

        If the value never reaches the world, allow it in playtest.toml:
        [determinism]
        allow = ["com/example/pump/PumpTile#updateEntity()V clock:java/lang/System.currentTimeMillis"]
```

Allow a finding only when its value can never change the game, such as a timestamp written to a log, and write the
reason next to it:

```toml title="playtest.toml"
[determinism]
# PumpTile logs how long a fill took; the value is never stored or sent.
allow = ["com/example/pump/PumpTile#updateEntity()V clock:java/lang/System.currentTimeMillis"]
```

## Catch a break by running twice

`--repeat=2` runs every test twice and compares what the game did on every tick. When the two runs differ, the
failure names the first tick and the value that differed:

```bash
./gradlew playtest --repeat=2
```

```playtest-output
 FAIL PumpSpec > the pump line fills the tank
 runs differ at tick 57

   run 1  block (9, 65, 8) examplemod:tank [meta 3]
   run 2  block (9, 65, 8) examplemod:tank [meta 2]

 ❯ PumpSpec.java:14

 Seed  173    Tick  57
```

Look at what your mod did on that tick in that block. Run it once in CI on a schedule, or after a change to code
that touches threads, maps or timing.

## Don't hide a break with retry

A test that passes only after a `retry` is reported as flaky, and a flaky test fails the run:

```playtest-output
 ! PumpSpec > the pump line fills the tank 2.4s
   flaky: failed on attempt 1, passed on attempt 2 with the same seed
```

With the contract kept, the same seed can't give two results, so a flaky test always means a break. Find it with
`--repeat=2` instead of raising the retry count.

## Next

- [Waiting for the game](../learn/ticking-the-game.md)
- [Determinism for cases](../cases-and-fixtures/determinism.md)
