---
title: Determinism
description: The rules that make a Playtest case give the same trace on every run, the code that breaks them, and how each break shows up.
status: stable
since: 2.0
order: 3
---

# Determinism

A case is only useful if it gives the same result every time. Playtest enforces that instead of
assuming it: recorders run a case more than once and fail when the runs differ. This page lists
the rules, what breaks them and what you see when they break.

## The rules

1. **Time moves only when the case says so.** Specs call `context.tick()`; scripts run exactly
   `ticks` ticks. No wall-clock loop runs the game.
2. **Every random generator is seeded.** The lockstep agent rewrites each `new Random()` in game,
   loader and mod classes to a generator seeded from the case (see
   [seeds](case-anatomy.md#seeds)), and reseeds `Math.random()` before the world exists.
3. **Inputs land on a fixed tick.** Script packets and their replies queued before a tick's
   network phase are all handled in that tick.
4. **No other threads touch the game.** The server's only extra thread sleeps forever.
5. **Each run gets a fresh JVM.** Static counters such as the next entity id start from zero.
6. **One JDK.** Hash iteration order depends on the JDK, so recorders pin JDK 21 and refuse
   another feature release.
7. **Each attempt gets a fresh runtime.** A spec attempt never sees another attempt's world,
   threads or static state.

## What breaks them

The lockstep agent scans every loader and mod class before it runs (the hazard scan). A finding
that the variant PIN does not list stops the run and names the class, the method and the call.

| Kind | Calls | Why it breaks a run |
| --- | --- | --- |
| `clock` | `System.currentTimeMillis`, `nanoTime`, `new Date()`, `Calendar`, `java.time` `now` | The value differs per run |
| `thread` | `Thread` construction or start, `Timer`, executors, async futures, parallel streams | Work lands on an unknown tick |
| `identity-hash` | `System.identityHashCode`, `Object.hashCode` | Differs per JVM |
| `hash-iteration` | iterating a `HashMap`, `HashSet`, `IdentityHashMap`, `WeakHashMap`, `Hashtable`, `ConcurrentHashMap`, or an erased `Map` or `Set` | Order can depend on identity hashes |
| `random` | `ThreadLocalRandom`, `SecureRandom`, unseeded `SplittableRandom` | Not reseeded by the agent |

`new Random()` and `Math.random()` are not hazards: the agent seeds them.

Run the [mod scanner](../../../reference/mod-scan.md) on your archive before the first run to see
the same findings without starting the game:

```bash
java -Xmx1g tools/harness/modscan/ModScan.java scan --out local/reports/my-mod-scan.tsv \
  local/mods/<sha256>/my-mod.jar
```

A finding is safe when its value can never reach the trace, for example a timestamp written only
to a log. List it in the PIN with the reason:

```properties
hazard.1=com/example/MyMod#log(Ljava/lang/String;)V clock:java/lang/System.currentTimeMillis
hazard.1.reason=log line timestamp; never stored in the world or sent to a client
```

## How a break shows up

| Where | What you see |
| --- | --- |
| Lockstep run | The process stops with `LOCKSTEP_AGENT_REFUSED` and status 70, or the twin traces differ and the run reports the first divergent tick and line |
| Probe scenario | `probe mod runs diverged:` followed by a `worldline-diff 2` report of run 1 against run N |
| Spec with `retry` | The test passes on a later attempt and is reported `FLAKY`, which fails the run |
| Spec timeout | `test timed out after <ms>ms`, plus `timeout.wltrace` and `timeout-inventory.txt` with the threads that were running |
| Spec runtime that will not stop | `timed-out runtime thread remained active; execution stopped`, and the whole run stops |

## Traps that are not hazards

Some deterministic behavior still surprises a case author:

- A player standing in a portal during its first 20 ticks is never sent through it.
  `EntityPlayer.timeUntilPortal` starts at 20 and each touch resets it to 10.
- Every scripted client shares the loopback address, so `/ban-ip 127.0.0.1` locks out every later
  login.
- ModLoader ticks its hooked mods from a map keyed by object identity; two hooked mods tick in a
  different order per JVM.
- A spec that writes to `--world` leaves the change for the next run.
