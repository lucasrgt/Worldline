---
title: Test a modpack
description: Check that the mods in your pack work together, then run your tests with the whole pack loaded.
status: draft
since: 2.0
order: 1
---

# Test a modpack

Check that the mods in your pack work together before your players find out. Playtest's Doctor reads every mod in
the pack, and your tests run with all of them loaded.

## Quick start

1. List the pack's mods in `playtest.toml`.
2. Run the Doctor.
3. Fix what it finds, then run your tests with the whole pack.

```toml title="playtest.toml"
loader = "lazuli"
mods = [
  "pack/mods/*.jar",
  "pack/mods/*.zip",
]
```

```bash
./gradlew playtestDoctor
```

## Read the findings

The Doctor reads the mods without starting the game, so it takes seconds:

```text
 DOCTOR  12 mods

 ✗ Block ID conflict: 211
   Mod A and Mod B both register block 211.
   Fix: give one mod's block a free ID in its config.

 ! Class overlap: EntityArrow
   Mod C and Mod D both replace this game class. Mod D loads last, so Mod C's change is lost.

 Findings  1 broken | 1 warning
```

Fix every `broken` finding first. A pack with an ID conflict doesn't start, so nothing else can be checked until
it's gone.

## What the Doctor checks

| Problem | Example |
| --- | --- |
| Two mods use the same ID | Two mods register block 211 |
| Two mods replace the same game class | Two jar-mods both change the arrow |
| A required mod is missing | A mod needs a library that isn't in the pack |
| Mods load in the wrong order | A fix mod loads before the mod it fixes |
| The server and client disagree | The server has a block the client doesn't |

## Run your tests with the pack

Your tests don't change. With the pack's mods listed in `playtest.toml`, every test runs with all of them loaded:

```bash
./gradlew playtest
```

A test that passed with your mod alone and fails with the pack shows you the mod that breaks it.

## Check that the pack starts

```bash
./gradlew playtestDoctor --run
```

This also starts the game with the whole pack, twice, and checks that both runs end in the same world. A pack that
crashes at startup, or behaves differently each time, fails here.

## Next

- [Checks before the game starts](../modpacks/loader-preflight.md)
- [Configure Playtest](../configuration/configure-playtest.md)
