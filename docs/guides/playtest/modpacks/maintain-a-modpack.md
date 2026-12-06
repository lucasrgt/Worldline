---
title: Maintain a modpack
description: Run with some of the mods, download mods instead of committing them, accept a warning, set a budget, test your server's world, update a mod safely and run the Doctor in CI.
status: draft
since: 2.0
order: 1
---

# Maintain a modpack

Keep a modpack healthy after its first green run: narrow a failure to a few mods, stop committing other people's
files, and check every update before your players load it. Start with [test a modpack](../testing-a-modpack/modpacks.md)
if your pack has no `playtest.toml` yet.

## Run with some of the mods

To run with only some mods, or without some, name them when you run. `playtest.toml` doesn't change:

```bash
# Only these mods, plus the ones they need
./gradlew playtest --only arrow-fix,better-arrows

# Every mod except these
./gradlew playtest --without minimap
```

Mods are named by their ID, the one the Doctor shows. `--only` also loads what the named mods depend on, so the
game still starts. Both work with `playtestDoctor`, which makes them a quick way to find which mod breaks a test.

## Download mods instead of committing them

Many mods don't allow redistribution, so a modpack repository shouldn't hold their files. Say where each mod
comes from instead:

```toml title="playtest.toml"
[modpack.download]
"better-arrows" = "https://example.com/better-arrows-1.2.zip"
"minimap" = "https://example.com/minimap-0.9.jar"
```

Playtest downloads each mod once into its cache and records its hash in `playtest.lock`. Everyone who clones
the repository gets the same files. If a URL later serves a different file, the Doctor stops with
`Download changed` instead of loading it.

## Accept a warning on purpose

When you keep a warning by choice, write it down with the reason, and the Doctor stops reporting it:

```toml title="playtest.toml"
[doctor.allow]
"class-overlap:EntityArrow" = "arrow-fix replaces the arrow on purpose"
```

The reason shows in the report, so whoever reads it later knows why.

## Set a performance budget

Give the modpack a limit on what each mod may cost. A mod over the limit is a broken finding:

```toml title="playtest.toml"
[doctor.budget]
tick = "5ms"
memory = "150MB"
```

```doctor-output
 DOCTOR  v2.0.0 · b1.7.3 · lazuli · 12 mods

 ✗ Over budget: better-arrows
   Adds 7.2 ms to every tick. The budget is 5 ms.

 Findings  1 broken
```

The budget needs the game, so it is checked by `playtestDoctor --run`.

## Test on your server's world

Point Playtest at a copy of your server's save, and the checks that run the game use it instead of a new world:

```toml title="playtest.toml"
[modpack]
world = "pack/world"
```

Bugs in old chunks, or in blocks placed before a mod changed, only show up in a real world. Playtest never
writes to that folder; each run works on a copy.

## Update a mod safely

Before you update a mod on a live server, check that the worlds your players built survive it. Compare the
modpack with another version of it, such as your `main` branch:

```bash
./gradlew playtestDoctor --against main
```

```doctor-output
 DOCTOR  v2.0.0 · b1.7.3 · lazuli · 12 mods

 ✗ ID moved: tin_ore 211 → 214
   Worlds saved with main turn this block into another block.
   Fix: run ./gradlew playtestHeal to move it in your saves.

 ✗ Block removed: old_lamp 212
   Worlds saved with main lose every old_lamp.

 Findings  2 broken
```

`playtestHeal` moves the changed IDs in the world set by `world`. It writes a healed copy next to the original
and never changes the original. It then loads both worlds and checks that every block, item and chest
content made it across.

## Run it in CI

Run the Doctor and your tests on every pull request, so a mod update is checked before it reaches your
players:

```yaml title=".github/workflows/modpack.yml"
name: Modpack
on: [pull_request]

jobs:
  check:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
        with:
          fetch-depth: 0
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '21'
      - uses: gradle/actions/setup-gradle@v4
      - uses: actions/cache@v4
        with:
          path: ~/.cache/playtest
          key: playtest-${{ runner.os }}-${{ hashFiles('playtest.lock') }}
      - run: ./gradlew playtestDoctor --run --against origin/main playtest
```

`fetch-depth: 0` fetches `main`, so `--against` can compare with it. The cache keeps the game files and the mods
from `[modpack.download]`, and its key changes when `playtest.lock` does. The findings show in the job summary on
GitHub; the rest of the setup is in [GitHub Actions](../workflow/github-actions.md).

## What the Doctor checks

### From the mod files

`playtestDoctor` reads every mod without starting the game:

| Problem | Example | Usually |
| --- | --- | --- |
| Two mods use the same ID | Two mods register block 211 | broken |
| An ID is out of range | A block uses ID 300, and blocks stop at 255 | broken |
| Two mods replace the same game class | Two jar-mods both change the arrow | broken |
| Two recipes share a pattern | Two mods craft different items from the same grid | warning |
| Two mods smelt the same item | Both turn tin ore into a different ingot | warning |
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

## Next

- [Checks before the game starts](loader-preflight.md)
- [GitHub Actions](../workflow/github-actions.md)
