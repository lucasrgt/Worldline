---
title: Getting started
description: Set up a fresh clone, verify every local game input against its descriptor, and run verify-fast in under five minutes.
status: stable
since: 2.0
---

# Getting started

Go from a fresh clone to a passing `verify-fast` check. You bring the game files; Worldline checks each one
against a hash before it runs anything.

## Prerequisites

- **JDK 21** on `PATH`. It runs the gate, the harness and every Worldline tool.
- **`tokei`** on `PATH`. The gate uses it for its code-size budgets.
- **Git** with full history. A shallow clone fails the commit-history check.

Run every command from the repository root.

## 1. Run the static gate

```bash
java -Xmx1g tools/contracts/Contracts.java check
java -Xmx1g tools/harness/Gate.java
java tools/harness/Gate.java install-hooks
```

The gate needs no game files and starts no game. It builds every module, checks all
<!-- worldline:value manifest.entries -->36<!-- /worldline:value --> evidence PINs and the docs. `install-hooks`
makes Git run it before every push.

## 2. Add your game files

Worldline never ships Mojang JARs, decompiled code or mod archives. You place them under `local/`, which Git
ignores, and each tool checks them against a descriptor committed in the repo.

These are the inputs the core setup needs:

| Input | Goes in | Get it with |
| --- | --- | --- |
| Official b1.7.3 client and server JARs | `local/artifacts/` | `java tools/artifacts/Acquire.java b1.7.3 all` |
| RetroMCP, patched Fernflower and the mapped b1.7.3 workspace | `local/toolchains/`, `local/workspaces/b1.7.3/` | `java tools/toolchains/Bootstrap.java workspace` |
| Public mappings | `local/mappings/` | `java tools/mappings/AcquireMappings.java mappings/b1.7.3/calamus-intermediary-gen2.properties` |
| Temurin 8, the canonical game JDK | `local/toolchains/jdk8/` | Unpack Temurin `1.8.0_514-b01` there |

Run them in that order. Each command fails if a file doesn't match its descriptor.

### Optional inputs

Add these only when you need what they unlock:

| Input | Goes in | Needed for |
| --- | --- | --- |
| Loader archives and mods | `local/mods/<sha256>/` | Testing mods ([Using Worldline for your mod](use-it-for-your-mod.md)) |
| Your game's `newsound/` and `music/` | `local/resources/` | Real-window runs with sound |
| JaCoCo agent and CLI 0.8.12 | `local/jacoco/` | Coverage runs |
| JRE 8, Gradle 9.5.1, Xvfb | `local/toolchains/` | The legacy ModLoader launcher, the StationAPI probe build, window runs |
| Official 1.2.5 JARs and workspace | `local/artifacts/`, `local/workspaces/1.2.5/` | The [cross-era bridge](../reference/mc-1.2.5.md) only |

The descriptor behind each input, and how it is checked, is listed in
[Evidence manifest and PIN format](../reference/evidence.md).

## 3. Check your files

```bash
java -Xmx1g tools/harness/Gate.java --runtime
```

This runs the static gate, then checks every input from step 2. It stops at the first missing file, wrong hash,
dirty RetroMCP checkout or unpatched Fernflower.

## 4. Run verify-fast

`verify-fast` runs the official JAR once per case and compares the result with the frozen hash. A full verify
runs four times, so use fast mode day to day. On a workstation, keep two games at a time:

```bash
export WORLDLINE_LOCKSTEP_PARALLEL=2 WORLDLINE_EXTERNAL_JOBS=2
```

### See what your change affects

```bash
WORLDLINE_CHANGED_PLAN=1 java -Xmx1g tools/harness/Gate.java --changed
```

This prints the domains your change touches since `BASE`, without running them.

### Verify only what changed

```bash
java -Xmx1g tools/harness/Gate.java --changed
```

This runs the static gate, a canary that must fail on purpose, and `verify-fast` on the affected domains.

### Verify one case

```bash
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_CASE=world-only \
  java -Xmx1g tools/harness/Gate.java --server-lockstep verify
```

### Verify one domain

```bash
WORLDLINE_VERIFY=fast java -Xmx1g tools/harness/Gate.java --server-lockstep verify  # server simulation
java -Xmx1g tools/harness/clientstep/ClientLockstep.java verify:basics --fast        # client simulation
java -Xmx1g tools/harness/terrain/TerrainOracle.java verify --fast                   # worldgen
java -Xmx1g tools/harness/saves/SavesOracle.java verify --fast                       # saves
java -Xmx1g tools/harness/wire/WireOracle.java verify --fast                         # wire
```

### How long it takes

Measured on the reference host in [Verifying changes quickly](verifying-changes-quickly.md):

| Run | Time |
| --- | --- |
| `--changed` after a change to `saves` | 86 s |
| Client `basics` and `mp-login` | 14 s |
| Wire | 28 to 51 s |
| Worldgen | 60 to 194 s |

## Next

- [Running the oracle](running-the-oracle.md): full four-run verification and freezing new evidence.
- [Verifying changes quickly](verifying-changes-quickly.md): how `--changed` picks domains, and the canary.
- [Using Worldline for your mod](use-it-for-your-mod.md): test your own mod with Playtest.
