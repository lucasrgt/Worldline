---
title: Worldline command line
description: Every worldline command, what it does, whether it starts Minecraft, and its exit codes.
status: stable
since: 2.0
---

# Worldline command line

Look up a `worldline` command. To test a mod you normally need only `playtest`; its options are in the
[Playtest CLI](playtest/api-reference/cli.md). Run `worldline` without arguments to print the usage of each command.

A command marked **runs the game** starts the official Beta 1.7.3 JARs without a window, so the JARs must be in
`local/artifacts/`.

## Test and mod projects

| Command | What it does |
| --- | --- |
| `worldline init` | Creates a test project. `--loader`, `--template` and `--host-only` choose what goes in it |
| `worldline test` | Runs, watches, lists, inspects or minimizes the specs of a JAR or class folder. Specs may **run the game**. `run --official --mod=JAR` runs them in the official client with [your mod](../guides/playtest/testing-your-mod/java-specs.md) |
| `worldline playtest` | Validates, compiles, runs or compares [scenario files](playtest/api-reference/file-formats.md); `cases` and `check` list and run the [frozen situations](playtest/frozen-situations.md). `run` and `check` **run the game** |
| `worldline migrate` | Writes `playtest.toml` from the older configuration files |
| `worldline doctor` | Checks a project, or a pack with `check`, `diff`, `profile`, `heal`, `report`, `integrity` and `triage`: see [Pack Doctor](pack-doctor.md) |
| `worldline lock` | Rewrites `playtest.lock` from the mod files of the pack |
| `worldline heal` | Writes a copy of a world with the moved block and item IDs fixed |
| `worldline mod` | `inspect` reads a mod JAR; `test run`, `test record` and `test diff` make and compare mod results. `test run` **runs the game** |
| `worldline verify-install` | Checks the files of an unpacked release against their hashes |

## Replay and search for faults

These commands use short scenarios (`.wlscenario`): a list of steps such as `tick`.

| Command | What it does |
| --- | --- |
| `worldline scenario` | `create`, `inspect` and `validate` work on the file; `run` **runs the game** and writes a trace |
| `worldline trace` | `show` prints a trace, `diff` finds the first value that differs, `html` writes either as a page |
| `worldline debug` | **Runs the game** and steps through a scenario forward and backward: `step`, `back`, `goto`, `watch`, `unwatch`, `observe`, `scenario`, `quit` |
| `worldline fuzz` | **Runs the game** with random scenarios on two sides, such as with and without a mod, and shrinks each difference to a short scenario |
| `worldline replay` | **Runs the game** to repeat a recorded bundle (`.wlrb`) and compares the final state |

```sh
worldline scenario create jump.wlscenario tick tick tick
worldline debug jump.wlscenario 7
worldline fuzz out 7 50 20 my-mod.jar
```

## Measure

| Command | What it does |
| --- | --- |
| `worldline profile` | **Runs the game** and times each tick of a scenario. A budget file makes it fail when a limit is passed |
| `worldline profiler` | Reads captures (`.wlpr`): `inspect`, `export` to JSON or OpenMetrics, `compare` two captures, `self-check` |
| `worldline coverage` | Shows which parts of the semantic catalog a scenario touches, with an optional minimum percentage |

## Look up what is known

| Command | What it does |
| --- | --- |
| `worldline atlas` | Searches every proof and gap: see [Knowledge Atlas](atlas.md). With a seed and a radius it **runs the game** and draws the terrain as a page |
| `worldline behaviors` | Lists the vanilla behaviors a mod test can compare with |
| `worldline semantics` | Shows the catalog of game roles and how each adapter provides them |
| `worldline census` | **Runs the game** and writes its block, item and entity registries |
| `worldline ui` | **Runs the game** and writes the open inventory as a page |
| `worldline mappings` | Compares name mappings: `report`, `queue`, `evidence`, `html`, `audit` and `promote` |

## Exit codes

| Code | Meaning |
| --- | --- |
| 0 | The command did its work and found nothing wrong |
| 1 | It failed. The reason is on standard error |
| 2 | The arguments are wrong. The usage is on standard error |
| 3 | It worked and found a difference, or a limit was passed: `trace diff`, `fuzz`, `profile` |
