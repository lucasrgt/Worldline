---
title: Getting started
description: Install Worldline, add your game files and run your first check.
status: stable
since: 2.0
---

# Getting started

Install Worldline and run your first check.

## Quick start

1. Clone the repository.
2. Run the gate.
3. Add your game files and run `verify-fast`.

```bash
git clone https://github.com/lazuria-org/worldline.git
cd worldline
java -Xmx1g gate/Gate.java
```

## System requirements

- JDK 21, as the `java` on `PATH`.
- [`tokei`](https://github.com/XAMPPRocky/tokei), for the gate's code-size checks.
- `python3`, for the Pack Doctor tests the gate runs.
- Git, with full history (not a shallow clone).
- Linux, or WSL2 on Windows. The gate is verified on Linux.

`java gate/Prerequisites.java` checks these and lists what is missing.

## Add your game files

Worldline never ships Mojang files. You add them under `local/`, and every tool checks each file against a hash
before using it.

| Input | Get it with |
| --- | --- |
| Official b1.7.3 client and server | `java toolchains/acquire/Acquire.java b1.7.3 all` |
| RetroMCP, Fernflower and the mapped workspace | `java toolchains/Bootstrap.java workspace` |
| Public mappings | `java toolchains/mappings/AcquireMappings.java games/b1.7.3/mappings/calamus-intermediary-gen2.properties` |
| Temurin 8, the game JDK | Unpack `1.8.0_514-b01` into `local/toolchains/jdk8/` |

Mods, sounds, coverage tools and the 1.2.5 bridge files are optional. See
[Evidence manifest and PIN format](../reference/evidence.md) for every input.

## Check your setup

```bash
java -Xmx1g gate/Gate.java --runtime
```

## Run your first verify

```bash
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_CASE=world-only \
  java -Xmx1g gate/Gate.java --server-lockstep verify
```

This runs the official server on one case and checks the result against its frozen evidence.

## Next

- [Verifying changes quickly](verifying-changes-quickly.md)
- [Running the oracle](running-the-oracle.md)
- [Using Worldline for your mod](use-it-for-your-mod.md)
