---
title: Determinism hazards
description: Every kind of call Playtest's scan flags as a determinism hazard, how to allow a safe one, how each break shows up in a run, and the traps that are deterministic but still surprise.
status: draft
since: 2.0
order: 3
---

# Determinism hazards

Look up why Playtest flagged a call in your mod, whether it's safe to allow, and what a determinism break looks like
in a run. The contract itself, and how to catch a break, is in [determinism](../workflow/determinism.md).

## What the scan flags

Before the first test, Playtest scans every class of your mod, the loader and the other mods in the run. Each call
below is a hazard:

| Kind | Calls | Why it breaks a run |
| --- | --- | --- |
| `clock` | `System.currentTimeMillis`, `nanoTime`, `new Date()`, `Calendar`, `java.time` `now` | The value differs per run |
| `thread` | `Thread` construction or start, `Timer`, executors, async futures, parallel streams | The work lands on an unknown tick |
| `identity-hash` | `System.identityHashCode`, `Object.hashCode` | Differs per JVM |
| `hash-iteration` | Iterating a `HashMap`, `HashSet`, `IdentityHashMap`, `WeakHashMap`, `Hashtable` or `ConcurrentHashMap` | The order can depend on identity hashes |
| `random` | `ThreadLocalRandom`, `SecureRandom`, an unseeded `SplittableRandom` | Playtest can't seed them |

`new Random()` and `Math.random()` are not hazards: Playtest seeds them from the test's seed.

## Allow a safe call

A call is safe when its value never reaches the world or another player, such as a timestamp written only to a log.
Allow it in `playtest.toml`, with the reason in a comment:

```toml title="playtest.toml"
[determinism]
# MyMod#log stamps its log lines; the value is never stored or sent.
allow = ["com/example/MyMod#log(Ljava/lang/String;)V clock:java/lang/System.currentTimeMillis"]
```

Each entry is the method, as the scan prints it, then the kind and the call. Copy it from the scan's message; the
[determinism](../workflow/determinism.md#catch-a-break-before-the-run) page shows one.

## How a break shows up

| Where | What you see |
| --- | --- |
| Before the first test | `ERROR determinism:` with the class, the method and the call |
| `--repeat=2` | `runs differ at tick N`, with the value each run had |
| A test with `retry` | It passes on a later attempt and is reported flaky, which fails the run |
| A timeout | `test timed out after <ms>ms`, plus `timeout.trace` and `timeout-inventory.txt` with the threads that were running |
| A game that won't stop after a timeout | `timed-out runtime thread remained active; execution stopped`, and the whole run stops |

The last two usually mean a thread your mod started. `timeout-inventory.txt` names it.

## Traps that are not hazards

Some behaviour is the same on every run and still surprises a test author:

- **Portals wait.** A player standing in a portal during their first 20 ticks is never sent through it: the
  portal cooldown starts at 20 ticks, and each touch resets it to 10.
- **Every test player has the same address.** All players connect from `127.0.0.1`, so `/ban-ip 127.0.0.1` locks
  out every later login in that test.
- **ModLoader ticks hooked mods in identity order.** ModLoader keeps the mods that ask for a tick in a map keyed by
  object identity, so two such mods can tick in a different order on another JVM. Don't let one mod's test depend on
  which of the two ticks first.

## Next

- [Determinism](../workflow/determinism.md): the contract and how to catch a break.
- [Common errors](../troubleshooting/common-errors.md)
