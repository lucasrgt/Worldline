---
title: Playtest CLI
description: Every Playtest Gradle task and command, with the options of a run, their defaults and the exit codes.
status: draft
since: 2.0
order: 3
---

# Playtest CLI

Look up a Playtest task, a run option or an exit code. In a Gradle build, run the `./gradlew` tasks; without one,
run the same commands with the `playtest` command line from the
[releases page](https://github.com/lazuria-org/worldline/releases).

## Commands

```text
./gradlew playtest [options]                # run specs, scenarios and checks
./gradlew playtestMinimize --name="..."     # shrink a failing test to its fewest named steps
./gradlew playtestInit                      # write a short, commented playtest.toml
./gradlew playtestDoctor [--run] [--against REF]   # check a modpack's mods
./gradlew playtestLock                      # rewrite playtest.lock from the modpack's current mod files
./gradlew playtestHeal                      # write a copy of your world with moved ids fixed
playtest test [Spec] [options]              # ./gradlew playtest, without Gradle
playtest minimize [Spec] --name="..."       # ./gradlew playtestMinimize, without Gradle
playtest init                               # ./gradlew playtestInit, without Gradle
playtest doctor [--run] [--against REF]     # check a modpack without Gradle
playtest lock                               # rewrite playtest.lock without Gradle
playtest heal                               # heal a world copy without Gradle
playtest migrate [--root=DIR]               # write playtest.toml from the old config files
playtest export --world DIR --from X Y Z --to X Y Z --name NAME   # write a fixture file from a saved world
```

`playtestDoctor` reads the mods without starting the game. `--run` also starts the game with the pack, and
`--against REF` compares the pack with its version at a Git ref, such as `origin/main`. `playtest export` also takes
`--block ID=KEY` for each mod block and `--sources DIR` for a folder other than `src/playtest`; see
[capture a structure](../../../guides/playtest/learn/worlds-and-fixtures.md#capture-a-structure-with-playtest-export).
The modpack tasks are covered in
[test a modpack](../../../guides/playtest/testing-a-modpack/modpacks.md) and
[maintain a modpack](../../../guides/playtest/modpacks/maintain-a-modpack.md).

## Options

`./gradlew playtest` and `playtest test` take the same options. An option on the command line wins over the same
setting in [playtest.toml](../config-reference.md).

### Pick tests

| Option | Default | Effect |
| --- | --- | --- |
| `--name=REGEX` | none | Keeps tests whose full name, groups included, matches |
| `--file=REGEX` | none | Keeps tests whose spec, scenario or check file name matches |
| `--tag=TAG` | none | Keeps tests with this tag |
| `--pass-with-no-tests` | off | Passes when no test matches instead of failing |
| `--shuffle` | off | Runs the selected tests in an order drawn from the seed |

### Pick mods

| Option | Default | Effect |
| --- | --- | --- |
| `--only MOD[,MOD]` | none | Runs with only these mods, plus the mods they need |
| `--without MOD[,MOD]` | none | Runs with every mod except these |

`worldline test run` also takes these, which put your mod in the
[official client](../../../guides/playtest/testing-your-mod/java-specs.md#run-your-specs-in-the-official-client):

| Option | Default | Effect |
| --- | --- | --- |
| `--official` | off | Runs the specs in the official client |
| `--mod=JAR` | none | A mod archive to install; repeat it for each archive |
| `--mod-config=DIR` | none | Files to put in the game's `config` folder |
| `--loader=ID` | found in the archives | `vanilla`, `modloader`, `ornithe` or `stationapi` |
| `--root=DIR` | the current folder | The Worldline checkout that has `local/` |

### World and repeats

| Option | Default | Effect |
| --- | --- | --- |
| `--seed=N` | `[runtime] seed`, else `173` | Seed of every test that doesn't set its own |
| `--sources=DIR` | `src/playtest` | The folder of the project's `fixtures` and `environments` |
| `--verify=N` | off | Runs each fixture test on `N` seeds and in four rotations; see [rotations](../../../guides/playtest/learn/rotations-and-sealed-areas.md) |
| `--repeat=N` | `1` | Runs each test `N` times and fails when the runs differ |
| `--runs=N` | `100` | Generated sequences per [state machine](../../../guides/playtest/learn/state-machines.md) test |

### Time and failures

| Option | Default | Effect |
| --- | --- | --- |
| `--timeout=MS` | `5000` per test | Overrides every test's timeout |
| `--retry=N` | `0` | Extra attempts for a failing test; a test that passes on a retry is flaky |
| `--bail=N` | off | Stops after `N` failures; the rest are interrupted |
| `--ci` | on when `CI=true` | Fails the run when a test is marked `only()` |
| `--allow-only` | off | Allows `only()` in CI mode |

### Snapshots

| Option | Default | Effect |
| --- | --- | --- |
| `-u`, `--update-snapshots` | off | Writes snapshots instead of comparing them |

### Output

| Option | Default | Effect |
| --- | --- | --- |
| `--reporter=LIST` | `default` | Comma-separated: `default`, `verbose`, `agent`, `dot`, `json`, `junit`; see [reading results](../../../guides/playtest/reports/reading-results.md) |
| `--json=FILE` | `build/playtest/report.json` | File of the `json` reporter |
| `--junit=FILE` | `build/playtest/junit.xml` | File of the `junit` reporter |
| `--artifacts=DIR` | `build/playtest/artifacts` | Folder of each failed test's files |
| `--no-unicode` | off | Status words (`PASS`, `FAIL`) instead of symbols |

These `build/playtest/` paths are the current defaults; legacy `worldline-test.properties` projects keep
their existing paths when migrated.

### Debugging

| Option | Default | Effect |
| --- | --- | --- |
| `--debug-jvm` | off | Waits for a debugger on port 5005 before the first test (Gradle task) |

With `worldline test`, an unknown option fails with `worldline command failed: unknown test option: --bogus`
(exit `1`). With `playtest test`, it fails with `playtest failed: unknown test option: --bogus` (exit `101`).

## Exit codes

`playtest test` exits with the number of required tests that failed:

| Code | Means |
| --- | --- |
| `0` | Every required test passed |
| `1` to `100` | That many required tests failed; `100` means 100 or more |
| `101` | The run stopped before any test, such as on a bad `playtest.toml` or an unknown option |

Optional failures (tests marked `optional()`), skipped tests and todos don't count; a flaky test does. `./gradlew playtest`
fails the build whenever the count is not 0. See
[required and optional tests](../../../guides/playtest/authoring/required-and-optional.md).

## playtestMinimize

Reruns one failing test, leaving out one named step at a time, and keeps every removal that still fails. It writes the
smallest set of steps to `minimized.scenario` (and `minimized.wlscenario`) in the test's artifact folder.
`--name` must select exactly one test. Name steps with `ctx.step(name, action)`.

## playtestInit

Writes a short, commented `playtest.toml` at the root of your project and creates `src/playtest/java`. It
never overwrites an existing file.

## playtest migrate

Writes `playtest.toml` from `worldline-test.properties` and `worldline.toml`, and keeps the old files. It refuses
when `playtest.toml` exists. `--root=DIR` migrates another folder. Both `playtest migrate` and `worldline playtest migrate`
are supported.
