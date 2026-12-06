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

### From the mod files

`playtestDoctor` reads every mod without starting the game:

| Problem | Example | Usually |
| --- | --- | --- |
| Two mods use the same ID | Two mods register block 211 | broken |
| An ID is out of range | A block uses ID 300, and blocks stop at 255 | broken |
| Two mods replace the same game class | Two jar-mods both change the arrow | broken |
| Two recipes share a pattern | Two mods craft different items from the same grid | warning |
| Two mods smelt the same item | Both turn copper ore into a different ingot | warning |
| A required mod is missing | A mod needs a library that isn't in the pack | broken |
| Mods load in the wrong order | A fix mod loads before the mod it fixes | broken |
| A mod needs a newer Java | A mod built for Java 17 in a Java 8 pack | broken |
| The server and client disagree | The server gives a block an ID the client doesn't | broken |

### In the running game

`playtestDoctor --run` also starts the game with the pack and tries every mod:

| Problem | Example | Usually |
| --- | --- | --- |
| The pack doesn't start | A crash during startup, with the mod that caused it | broken |
| A mod's content crashes | Placing a mod's block, spawning its mob or giving its item throws | broken |
| Saved data changes on reload | A machine forgets its contents after the world reloads | broken |
| Two mods break only together | Each mod works alone, and the pair crashes | broken |
| A mod slows the game | A mod adds 4 ms to every tick, or 200 MB of memory | warning |
| A mod changes the world | The same seed generates different chunks with the mod | warning |

When two mods break only together, the Doctor narrows it down to the smallest group of mods that still fails.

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
