---
title: Real-time
description: The wall-clock recorder: tick pacing, catch-up after a stall, timeouts, close timers, chunk and entity update rates of the official Beta 1.7.3 server and client, frozen as tolerance bands.
status: draft
since: 2.0
---

# Real-time

The other domains replay the game tick by tick and compare hashes. The `realtime` domain
records what those replays leave out: how the official Beta 1.7.3 server and client behave in
wall-clock time. A server that matches every frozen trace can still drop a client after a slow
tick, or send its chunks at another rate. Timing is never bit-exact, so this domain freezes
properties with tolerances instead of hashes.

```text
java -Xmx1g oracles/realtime/RealtimeOracle.java check
java -Xmx1g oracles/realtime/RealtimeOracle.java verify [--runs N] [--server EXE] [--fast]
java -Xmx1g oracles/realtime/RealtimeOracle.java freeze [--runs N]
java -Xmx1g oracles/realtime/RealtimeOracle.java measure [--runs N] [--ablation ID] [--server EXE]
```

`check` reads only the frozen bands and never starts the game. The other commands run the
official JARs from `local/artifacts`, check their SHA-256, and need a quiet machine: run them
on a host with no other load, one at a time.

## Session

One session starts the official server JAR free-running (`java -cp server.jar
net.minecraft.server.MinecraftServer nogui`, no harness agent) in its own directory, with a copy
of a fixture world that the official server generated once for seed `17320110707`. The
`server.properties` turn mob spawning off and allow flight; view distance is 3.

Six Protocol 14 probes (`RealtimeProbe`) then log in at fixed offsets. A probe stamps each
server packet with `System.nanoTime()` of the socket read that delivered its first byte, and
leaves Nagle's algorithm on, as the official client does.

| Probe | What it does |
| --- | --- |
| observer | Stands still, sends Flying every 50 ms and an out-of-reach Place every 10 ms. The server answers each Place with two BlockChange packets, so every tick flushes a burst to it. |
| chunks | Sends Flying every 5 ms until its 49 view chunks arrived, then every 50 ms. |
| walker | Climbs 20 blocks, then walks along x at 0.1 block per 50 ms, turning every 8 s. |
| silent | Sends Flying for 2 s, then nothing. |
| login-only | Repeats the handshake every 5 s and never logs in. |
| kicked | Logs in with protocol 13. |

Forty seconds in, the runner freezes the server process with `SIGSTOP` for 500 ms, and later for
3000 ms, each in the middle of a walker leg, then resumes it with `SIGCONT`. The session ends 5 s
after the second stall.

While the server session runs, a second JVM (`RealtimeClientNet`) times the official client's own
connection class (`pf`, NetworkManager) against a loopback peer: one connection whose peer never
writes, and one that queues a Packet255 `Quitting` and starts the client's quit
(`func_28142_c`).

## Properties

Each session gives one value per property. The band is the median of the official runs plus or
minus the tolerance.

| Property | Side | What it measures | Ablation |
| --- | --- | --- | --- |
| `tick.interval.mean-ms` | server | Mean time between the observer's bursts, one per tick | run loop at 55 ms (`MinecraftServer.run` `50L`) |
| `tick.interval.stdev-ms` | server | Standard deviation of those intervals | run-loop sleep of 20 ms (`1L`) |
| `time-update.interval.mean-ms` | server | Mean time between UpdateTime packets | UpdateTime every 40 ticks |
| `keepalive.count` | server | KeepAlive packets the observer receives | KeepAlive every tick (`ha.a()V` `20`) |
| `stall.500.debt-ticks` | server | Ticks never run after the 500 ms stall | catch-up capped at 100 ms (`2000L`) |
| `stall.3000.debt-ticks` | server | Ticks never run after the 3000 ms stall | no catch-up cap |
| `login.timeout-ms` | server | Connect to kick for login-only | 300-tick login timer (`ee.a()V` `600`) |
| `read-timeout-ms` | server | Last byte of silent to its disconnect | 20 s socket timeout (`jl.<init>` `30000`) |
| `kick.close-ms` | server | Kick packet to socket close for kicked | 500 ms close timer (`ox.run()V` `2000L`) |
| `chunks.flood.initial-ms` | server | Login to the 49th whole view chunk of chunks | chunk queue held for 1000 sends (`jl.<init>` `50`) |
| `chunks.flood.burst-max` | server | Most whole chunks in one flush to chunks | 16 queued chunks (`dl.a(Z)V` `4`) |
| `peer.move.interval-ms` | server | Mean time between the walker's movement packets at the observer | players tracked every 4 ticks (`nl.a(Llq;)V` `2`) |
| `peer.teleport.first-ms` | server | Walker spawn to its first forced EntityTeleport at the observer | resync every 100 updates (`ff` `400`) |
| `stall.3000.peer-teleports` | server | EntityTeleports of the walker within 1 s after the 3000 ms stall | relative moves up to 32 blocks (`ff` `128`) |
| `stall.3000.drain-ms` | server | Resume to the observer seeing the walker within one block of its last sent position | one packet per tick (`jl.b()V` `100`) |
| `lag.corrections` | server | PlayerLookMove corrections the walker receives, stalls included | correct every move (`ha.a(Lfm;)V` `0.0625D`) |
| `client.read-timeout-ms` | client | Official client: silent peer to closed socket | 20 s socket timeout (`pf.<init>` `30000`) |
| `client.close-ms` | client | Official client: quit to closed socket | 500 ms close timer (`xh.run()V` `2000L`) |

UpdateTime and the walker's movement packets are what an idle client hears; the client drops a
server that stays silent for its read timeout. A server must therefore keep the
`time-update.interval.mean-ms` cadence through slow ticks. A candidate server is checked on the
server properties; the client properties are the official client's limits that a server has to
stay inside.

### Ablations

Each property has one ablation: the official JAR with one constant changed. `RealtimePatcher`
writes the changed classes on the harness JDK 21 from `RealtimePatch` sites
(`owner.method[descriptor]:from=to[@n]`), and the ablation starts the game with them ahead of the
untouched JAR. A site that matches nothing fails the run. An ablation run measures
only its property's side. The catalog is `oracles/realtime/runner/RealtimeCatalog.java`.

## Bands

`evidence/b1.7.3/vanilla/realtime/bands.txt` (format `realtime-bands 1`) holds one `machine`
line, one `run` line per session with the load around it (1- and 5-minute load average and CPU
pressure before, 1-minute load after, start time), one `property` line per property and one
`value` line per property and run.

For each property:

- `center` is the median of the official values;
- `spread` is the largest distance of an official value from the centre (the run-to-run noise);
- `tolerance` is `max(2 * spread, floor)`, where the floor is the property's measurement
  resolution in `RealtimeCatalog`, so the official noise is at most half the tolerance;
- `signal` is `|ablated - center| / tolerance`.

A freeze writes the bands only when every ablation reaches a signal of 2 or more, the noise
floor against signal rule of the [render criteria](rendering.md#renderer-noise-floor). Its
report and the per-run values stay under `.worldline/realtime/`.

### Frozen bands

Ten official sessions on a `c2d-standard-8` VM (AMD EPYC 7B13, 8 CPUs, Linux 6.1, JDK 21.0.13), with
a 1-minute load average under 0.5 before and after every run:

| Property | Centre | Tolerance | Spread | Ablated | Signal |
| --- | --- | --- | --- | --- | --- |
| `tick.interval.mean-ms` | 49.997 | 0.612 | 0.306 | 54.993 | 8.163 |
| `tick.interval.stdev-ms` | 5.635 | 2.404 | 1.202 | 11.826 | 2.575 |
| `time-update.interval.mean-ms` | 999.931 | 5.000 | 0.029 | 1999.763 | 199.966 |
| `keepalive.count` | 0.000 | 0.500 | 0.000 | 1201.000 | 2402.000 |
| `stall.500.debt-ticks` | 0.001 | 1.000 | 0.010 | 8.066 | 8.065 |
| `stall.3000.debt-ticks` | 20.051 | 1.000 | 0.026 | 0.001 | 20.050 |
| `login.timeout-ms` | 30037.237 | 100.000 | 38.265 | 15000.189 | 150.370 |
| `read-timeout-ms` | 30010.137 | 100.000 | 20.974 | 20008.210 | 100.019 |
| `kick.close-ms` | 2000.730 | 100.000 | 0.134 | 500.795 | 14.999 |
| `chunks.flood.initial-ms` | 1198.859 | 1499.664 | 749.832 | 27347.452 | 17.436 |
| `chunks.flood.burst-max` | 6.000 | 4.000 | 2.000 | 15.000 | 2.250 |
| `peer.move.interval-ms` | 109.754 | 5.000 | 0.294 | 219.022 | 21.854 |
| `peer.teleport.first-ms` | 20048.110 | 250.000 | 50.057 | 5099.491 | 59.794 |
| `stall.3000.peer-teleports` | 1.000 | 0.500 | 0.000 | 0.000 | 2.000 |
| `stall.3000.drain-ms` | 10.226 | 100.000 | 5.216 | 3440.285 | 34.301 |
| `lag.corrections` | 0.000 | 0.500 | 0.000 | 1.000 | 2.000 |
| `client.read-timeout-ms` | 30040.264 | 100.000 | 12.790 | 20047.880 | 99.924 |
| `client.close-ms` | 2001.526 | 100.000 | 1.110 | 509.674 | 14.919 |

The run-to-run spread is small for everything the server counts in ticks or sets with a timer
(timeouts within 40 ms of 30 s, close timers within 1 ms of 2 s, stall debt within 0.03 ticks).
Chunk delivery is the noisiest property: the flooding probe sees its 49 view chunks after 0.96
to 1.95 s. Tick jitter and the per-flush chunk count have the weakest ablation signals (2.6 and
2.3 tolerances).

## Verify and candidates

`verify` runs three sessions (one with `--fast`) and checks the median of each property against
its band. Without `--server` it runs the official JARs and writes `receipts/verify.properties`.
`--server EXE` starts a candidate server instead, as the [wire](wire.md) crossplay modes do: the
executable runs without arguments in the session directory, reads `server.properties` and must
print `Done (`. `WORLDLINE_CANDIDATE_STARTUP_SECONDS` (60 to 3600, default 120) gives it more
time to start. The stall uses `SIGSTOP` on the process and its children. A candidate run measures
the server properties only, prints the gap of each property to its band and exits non-zero when
one is outside. Reports stay under `.worldline/realtime/`.

## Gate

The default gate step `realtime-bands` runs `check`: every catalog property has one band, each
band follows from its value lines, the official spread is at most half the tolerance and every
ablation signal is at least 2. It does not start the game.

## Scope

- Beta 1.7.3 only, official server and client JARs on the [game JDK](game-jdk.md): JDK 21, or the
  JDK `WORLDLINE_TWIN_JAVA` names. The `machine` line records which.
- How the client interpolates other entities between server updates is per-tick code; it
  belongs to client simulation and is not timed here. This domain times the server updates the
  interpolation runs on.
- The client's own Flying cadence is tied to its tick and is covered by client simulation; the
  probes send at the client's 20 per second.
- Bands depend on the machine. They were measured on the machine in the `machine` line; a
  verify on a loaded or slower machine can leave the jitter band without a behaviour change.
