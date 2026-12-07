---
title: Harness JVM flags
description: The default flags of every game JVM, why they cannot change evidence, class data sharing, and compile reuse.
status: stable
since: 2.0
---

# Harness JVM flags

The JDK the twins run on is a separate pin, the [game JDK](game-jdk.md); the flags below apply to
both the canonical Temurin 8 and JDK 21.

Every twin runs one game loop on one thread. A default HotSpot JVM on a 16-thread host still
starts 13 G1 workers and 12 JIT compiler threads, so two twins side by side keep about four cores
busy, and twins of other suites compete for the same cores. `JvmThroughput` gives each game JVM
one core's worth of runtime threads.

## Default flags

| Flag | Effect |
| --- | --- |
| `-XX:+UseSerialGC` | One collector thread, no concurrent marking |
| `-XX:ActiveProcessorCount=1` | The JVM sizes its thread pools for one CPU |
| `-XX:CICompilerCount=2` | One C1 and one C2 thread: the smallest count HotSpot 21 accepts with tiered compilation (`1` fails with "must be at least 2") |
| `-Xshare:auto` | Use the JDK's default class data sharing archive (the JDK default, made explicit) |

`JvmThroughput.command` puts the flags right after the `java` executable, so every option later
on the line still wins: the `-Xmx` of each launch, a PIN's `jvm.options` such as
`-XX:hashCode=2`, the agents and the class path are unchanged. `WORLDLINE_JVM_DEFAULT_FLAGS=0`
drops them; any value other than `0` or `1` fails.

The flags reach these launches:

| Suite | Launch |
| --- | --- |
| Server lockstep | `ServerLockstepProcesses.start`: twins, jar-mod variants (ModLoaderMP, Forge), Knot variants (StationAPI, Ornithe) |
| Client lockstep | `ClientstepTwins` (headless and connect clients), `ClientstepWindowTwins`, the connect server and wire fixture in `ClientstepConnectRun` |
| Render, terrain, saves | `RenderProcess.runTwin` and `runOptions`, `TerrainTwinExec`, `SavesRunner.launch` |
| Wire | the official server and fixture in `WireServerHandle`, the official client in `WireRunner`, the 2-client host in `WireMultiRunner` |
| Protocol | `ExternalConformance` sets `JDK_JAVA_OPTIONS` on each smoke child, because the official server is started by the b1.7.3 adapter, not by harness code; each such JVM prints one `Picked up JDK_JAVA_OPTIONS` line |

They are not applied to:

- the single-file entry points (`Gate.java`, `TerrainOracle.java`, `ClientLockstep.java` and the
  other oracles) and the runner JVMs they start: a single-file program cannot use another
  harness class, and those JVMs only orchestrate and hash;
- `javac`, JaCoCo CLI reports, `LockstepRemap`, `ClientstepRemap` and the script generators:
  build steps, not game processes;
- a reimplementation named by `WORLDLINE_EXTERNAL_SERVER`, or a client or server command given to
  the wire oracle with `--client` or `--server`: they are not harness JVMs;
- the census, mod scan, 1.2.5 boot checks and coverage-only launches.

## Why the flags cannot change evidence

Collector choice, collector threads, compiler threads and processor count are not part of the
Java language or the JVM specification. They change when and on which thread memory is reclaimed
and code is compiled, not what a program computes. Since JDK 17 every floating-point operation is
strict, so JIT tiers cannot change arithmetic either. The places where a game could observe the
runtime are already fixed by the harness:

- `Runtime.maxMemory` is the one value the flags move (an `-Xmx1g` heap reports 1024 MB under G1
  and 989 MB under the serial collector). The game reads it in the F3 HUD, where the render twins
  return constants (`RenderClock`), in the server statistics GUI, which never opens with `nogui`,
  in the servers' start-up warning below 512 MB, which takes the same branch either way (989 MB
  and 1024 MB are above it, 247 MB and 256 MB for the protocol smokes' `-Xmx256m` are below it),
  and in the 1.2.5 usage snooper;
- `availableProcessors` is read only by the 1.2.5 server's usage snooper, beside `memory_free`,
  which already differs per run; the snooper's report is never sent (its thread is a no-op in the
  twins) and no trace records it;
- identity hash codes were never stable across processes, which is why the twins that iterate
  identity-keyed containers pin `-XX:hashCode=2`, and that option still follows the defaults.

No PIN field holds a command line. `evidence.sha256` covers only the evidence files a manifest
entry lists, `mod.config.sha256` covers only a variant's configuration files, and `jvm.options` is
an unhashed description of the options that matter for behavior. The defaults stay out of PINs as
harness-only inputs. Every suite below was verified with and without the defaults.

## Class data sharing

The JDK's own archive stays on (`-Xshare:auto`). An application archive (AppCDS) was measured and
is not used:

- every launch starts a harness launcher from a class directory on `-cp`; a JVM started with
  `-XX:ArchiveClassesAtExit` and a non-empty directory on `-cp` fails at exit
  (`Error: non-empty directory`), so an archive needs the launchers repackaged as JARs;
- with the launcher packaged as a JAR for the experiment, the dynamic archive served 609 of about
  1,700 loaded classes of a terrain twin, including the game classes from the launcher's loader,
  and saved nothing measurable on a terrain twin (2.08 s and 2.02 s) or a headless client twin;
  the JDK archive alone is worth about 0.24 s per process (`-Xshare:off` 2.45 s, `auto` 2.21 s);
- the server lockstep, render and saves twins rewrite their game classes at load (LockstepAgent,
  RenderRewriter, the comparable and no-op hooks), so a dynamic archive cannot keep those classes.

An AppCDS archive is derived from the Mojang classes it contains. If one is ever produced it
belongs under the ignored `.worldline/`, keyed by the game JAR hash and the JDK version, and it is
never committed or distributed: the gate rejects tracked `*.jsa` files with the other game
binaries (`OracleConsumerCheck`, self-tested by `OracleConsumerCheckTest`).

## Class-load logs

While a case runs with `WORLDLINE_CASE_DEPENDENCIES=record`, `JvmThroughput` adds class-load
logging to every game JVM the case starts: `-XX:+TraceClassLoading` written through the VM log file
with `-XX:-DisplayVMOutput` on JDK 8, and `-Xlog:class+load=info:file=...` on JDK 9 and later. The
log goes to a file under `.worldline/class-logs/`, never to the process output, and logging does not
change what the code computes. A java executable whose home has no readable `release` file fails the
launch, so a case never records a partial set
([case ledgers](evidence.md#case-ledgers)).

## Compile reuse

The gate compiles the harness into `.worldline/gate/classes` once per source digest. Each oracle
now keeps its own class trees the same way:

| Oracle | Output | Stamp |
| --- | --- | --- |
| Server lockstep | `.worldline/lockstep/[1.2.5/]classes-<key>` | `CompileStamp` digest over `ServerLockstepGame.buildInputs` |
| Client lockstep runner | `.worldline/clientstep/runner` | `runner.stamp` |
| Client lockstep twins | `.worldline/clientstep/[1.2.5/]classes` | `CompileStamp` |
| Terrain twins | `.worldline/terrain/[1.2.5/]classes` | `CompileStamp` (`twins.stamp`) |
| Render twins and native shim | `.worldline/render/classes` | `CompileStamp` (`twins.stamp`) |
| Saves | `.worldline/saves/[1.2.5/]classes` | `classes.stamp` |
| Wire | `.worldline/wire/classes` | `classes.stamp`, per game and mode |

A stamp names the JDK and every input: harness sources, the game JARs, the RetroMCP class trees
and the builder's own source. `CompileStamp` reads Java sources by content and other files by size
and modification time; the single-file entry points use size and modification time. A missing or
different stamp deletes the output and rebuilds it, and the stamp is written only after the whole
build succeeded.

The server lockstep keeps one tree per input set instead of rebuilding in place. Its directory name
is the stamp's digest. The tree is staged under a file lock and published by an atomic rename. A
harness edit therefore never deletes classes that a verify already running in the same worktree
still loads. Trees of other input sets are pruned a day after they were published. Inside a tree,
each Knot mapping set (Babric, Ornithe) gets its own `intermediary-<key>` twin, which is published
the same way and reused by later processes.

## Measurements

Each suite ran on the parent commit (before) and with the defaults (after), interleaved, on the
16-thread host while other work shared it (load 8 to 18), so wall times carry noise of a few
percent. CPU is the user plus system time of every process of the suite. The after runs include
their first, uncached compile. Every run passed its verify, and the sorted list of every hash the
suite printed is the same before and after.

| Suite | Wall before (s) | Wall after (s) | Wall | CPU before (s) | CPU after (s) | CPU |
| --- | --- | --- | --- | --- | --- | --- |
| terrain b1.7.3 | 335 | 348 | +4% | 1390 | 1108 | -20% |
| terrain 1.2.5 | 112 | 104 | -7% | 745 | 423 | -43% |
| saves b1.7.3 | 17 | 14 | -13% | 97 | 57 | -42% |
| saves 1.2.5 | 20 | 18 | -11% | 124 | 74 | -40% |
| wire b1.7.3 | 52 | 52 | 0% | 92 | 72 | -21% |
| wire b1.7.3 `--multi` | 52 | 48 | -9% | 86 | 54 | -38% |
| wire 1.2.5 | 32 | 33 | +4% | 63 | 55 | -12% |
| wire 1.2.5 `--multi` | 25 | 21 | -15% | 59 | 32 | -45% |
| render (172 scenes) | 2442 | 2716 | +11% | 5471 | 4564 | -17% |
| client lockstep b1.7.3 (35 scripts) | 1523 | 1492 | -2% | 5103 | 4235 | -17% |
| server lockstep b1.7.3 (26 scripts) | 957 | 1038 | +8% | 3174 | 2940 | -7% |
| server lockstep 1.2.5 | 204 | 196 | -4% | 818 | 646 | -21% |
| `ornithe+probe` | 19 | 15 | -22% | 79 | 47 | -41% |
| total | 5789 | 6096 | +5% | 17300 | 14306 | -17% |

The suites run one or two game JVMs at a time, so on an idle host the spare cores ran the extra
collector and compiler threads for free: the single-JVM render suite and the long server twins
lose wall time, the short twins gain it. The saving is CPU: 17% over the suites, up to 45% for
short twins, which is what bounds how many twins and suites share the host.

The `stationapi` variant was checked with `--server-lockstep verify-stationapi --fast` under the
defaults (the official JAR once per case, with `-XX:hashCode=2` after the defaults): all 19 cases
matched their frozen hashes in `traces.sha256`.

A single terrain twin, run alone: G1 1.93 s wall and 7.3 s CPU; the defaults 2.1 s and 4.3 s;
`-XX:TieredStopAtLevel=1` on top 2.54 s and 2.7 s, so C1 only is slower and is not used.
