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

1. Describe the modpack in `playtest.toml`.
2. Run the Doctor.
3. Fix what it finds, then run your tests with the whole modpack.

```toml title="playtest.toml"
[modpack]
name = "Skyblock Classic"
loader = "lazuli"
mods = ["pack/mods/*.jar", "pack/mods/*.zip"]
```

```bash
./gradlew playtestDoctor
```

## Read the findings

The Doctor reads the mods without starting the game, so it takes seconds:

```doctor-output
 DOCTOR  v2.0.0 · b1.7.3 · lazuli · 12 mods

 ✗ Block ID conflict: 211
   Mod A and Mod B both register block 211.
   Fix: give one mod's block a free ID in its config.

 ! Class overlap: EntityArrow
   Mod C and Mod D both replace this game class. Mod D loads last, so Mod C's change is lost.

 Findings  1 broken | 1 warning
```

Fix every `broken` finding first. A pack with an ID conflict doesn't start, so nothing else can be checked until
it's gone. [What the Doctor checks](../modpacks/maintain-a-modpack.md#what-the-doctor-checks) lists every finding.

## Describe the modpack

Everything about the modpack lives in `[modpack]`: which mods, in what order, with which config.

```toml title="playtest.toml"
[modpack]
name = "Skyblock Classic"
loader = "lazuli"
mods = ["pack/mods/*.jar"]
exclude = ["pack/mods/old-*.jar"]

[modpack.side]
"minimap" = "client"
"backup-tool" = "server"

[modpack.order]
"better-arrows" = { after = ["arrow-fix"] }

[modpack.config]
"examplemod.cfg" = "pack/config/examplemod.cfg"
```

- `mods` takes paths and globs. You never write a hash.
- `exclude` leaves out files that `mods` matched.
- `side` marks a mod that runs only on the client or only on the server. Mods without a side run on both.
- `order` says which mod loads after which. Mods without a rule keep the order their loader gives them.
- `config` copies each config file into the game's `config/` folder before it starts.

A repository that is only a modpack, with no mod of its own, uses the same `playtest.toml`.

## Lock the modpack

The first run writes `playtest.lock` next to `playtest.toml`, with the exact file of every mod. Commit it, the way
you commit `package-lock.json` or `Cargo.lock`. You never edit it by hand.

If a mod's file changes and the lock doesn't, the Doctor stops:

```doctor-output
 DOCTOR  v2.0.0 · b1.7.3 · lazuli · 12 mods

 ✗ Mod changed: better-arrows
   pack/mods/better-arrows.jar is not the file in playtest.lock.
   Fix: run ./gradlew playtestLock if you meant to update it.

 Findings  1 broken
```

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

- [Maintain a modpack](../modpacks/maintain-a-modpack.md): pick mods, download them, budgets, updates and CI
- [Checks before the game starts](../modpacks/loader-preflight.md)
