---
title: Playtest CLI
description: Every worldline command Playtest uses, with its arguments, flags, defaults, output keys and exit codes.
status: stable
since: 2.0
order: 3
---

# Playtest CLI

Playtest runs through the `worldline` command line, `worldline.cli.WorldlineCli`. The packaged
runner JAR has it as its main class, so `java -jar worldline-test-runner-<version>.jar ARGS` and
`worldline ARGS` are the same command.

```text
worldline test <run|watch|list|inspect|minimize> <specs> [Spec] [options]  # run Java specs
worldline test [Spec] [options]                                           # run with playtest.toml
worldline playtest validate <scenario.wlscenario>                         # parse and compile a scenario
worldline playtest compile <scenario.wlscenario> [--out=FILE]             # print or write the compiled input
worldline playtest run <scenario.wlscenario> [options]                    # run a scenario
worldline playtest diff <domain> <expected> <actual>                      # compare two traces
worldline init [options]                                                  # create tests/worldline
worldline doctor [tests/worldline]                                        # check a test project
worldline playtest migrate [--root=PATH] [--no-wrapper]                   # write playtest.toml from the old files
worldline verify-install [distribution-directory]                         # check a packaged distribution
```

Any other first word prints the usage text to standard error and exits `2`. An uncaught error
prints `worldline command failed: <message>` and exits `1`.

## worldline test

Runs Java specs: classes that extend `org.lazuria.playtest.PlaytestSpec`.

```text
worldline test <run|watch|list|inspect|minimize> <spec.jar|classes> [spec.class] [options]
```

| Argument | Meaning |
| --- | --- |
| `run` | Collect and run the selected tests |
| `watch` | Run, then rerun whenever the spec source changes; reads one-letter commands from standard input |
| `list` | Print `test=<path>` for each collected test without running it |
| `inspect` | Like `list`, plus location, tags and modifiers of each test |
| `minimize` | `run` with `--minimize` on |
| `<spec.jar\|classes>` | A non-empty JAR (up to 64 MiB) or a class directory that holds the specs |
| `[spec.class]` | One fully qualified class name, or `*` (the default) for every concrete `PlaytestSpec` in the source |

### Options

| Option | Default | Effect |
| --- | --- | --- |
| `--classpath=PATHS` | none | Extra JARs or directories, separated by the platform path separator; at most 256 |
| `--provider=ID\|CLASS` | `worldline.b173.B173TestRuntimeProvider` | Runtime provider, by stable runtime id or class name |
| `--no-runtime` | off | Run without a runtime provider (`--provider=none`) |
| `--mod=JAR` | none | Mod archive handed to the provider for every test |
| `--world=DIR` | `worldline-test-world` | World path handed to the provider; b1.7.3 uses only its last name, the others create session folders under it |
| `--seed=N` | `173` | Seed for tests that do not set their own |
| `--timeout=MS` | per test, `5000` | Overrides every test's timeout (1 to 7,200,000) |
| `--retry=N` | `0` | Extra attempts for a failing test (0 to 10) |
| `--bail=N` | `0` (off) | After N failures, mark the remaining tests `INTERRUPTED` |
| `--name=REGEX` | none | Keep tests whose full path matches |
| `--file=REGEX` | none | Keep tests whose source file name matches |
| `--tag=TAG` | none | Keep tests with this tag |
| `--line=N` | none | Keep tests declared on this source line |
| `--shuffle` | off | Shuffle the selected tests with the run seed |
| `--ci` | off | Fail the run when a test is marked `.only()` |
| `--allow-only` | off | Allow `.only()` under `--ci` |
| `--pass-with-no-tests` | off | Pass when no test matches the filters |
| `-u`, `--update-snapshots` | off | Write snapshots instead of comparing them |
| `--minimize` | off | Shrink the named steps of a failing test into `minimized.wlscenario` |
| `--reporter=LIST` | `default` | Comma-separated: `default`, `verbose`, `dot`, `agent`, `json`, `junit` |
| `--json=FILE` | `.worldline/reports/worldline-test.json` | Output of the `json` reporter |
| `--junit=FILE` | `.worldline/reports/worldline-test.xml` | Output of the `junit` reporter |
| `--artifacts=DIR` | `.worldline/test-results` | Root of the per-test artifact directories |
| `--snapshots=DIR` | `__snapshots__` | Snapshot directory |
| `--runtime-lock=FILE` | `.worldline/official-runtime.lock` | File lock that keeps one runtime open at a time |
| `--no-unicode` | off | Plain status words (`PASS`, `FAIL`) instead of symbols |
| `--overlay` | off | Ask the provider to draw a progress HUD in the game window |

An option with an empty value (`--seed=`) fails with `empty test option`, and an unrecognized
one with `unknown test option`; both exit `1`, not `2`.

### Shorthand

With no subcommand, `worldline test` reads `playtest.toml` from the current directory and expands
it to `worldline test run` with every setting as an option. `worldline test SPEC` runs only
`SPEC`. Options after it replace the ones the file sets, so `worldline test --seed=9` runs with
seed 9; `--no-runtime` and `--provider` replace each other. Any two-word form is read this way,
so `worldline test run` with no source runs a spec named `run`.

Without `playtest.toml`, an old `worldline-test.properties` is read for one release, with a
warning. With neither, the run takes the defaults, so the specs come from
`build/classes/java/worldlineTest`. Before the run, the [loader](../config-reference.md#loader) is
checked against the mods. See the [config file reference](../config-reference.md).

### Exit codes

| Code | Meaning |
| --- | --- |
| `0` | Every selected test passed, was skipped or is a todo |
| `1` | A test failed, was interrupted or was flaky; collection, a hook or an option failed |
| `2` | Wrong subcommand or too few arguments |

### Watch commands

| Key | Action |
| --- | --- |
| `a` | Clear the name and file filters and rerun |
| `r` | Rerun |
| `f` | Rerun only failed, flaky and interrupted tests |
| `u` | Rerun once with snapshot update on |
| `p` | Prompt for a file regex, then rerun |
| `t` | Prompt for a test-name regex, then rerun |
| `m` | Rerun the last failure with `--minimize` |
| `o` | Print, and open if the desktop allows, the first artifact directory |
| `v` | Print expected, received and divergence of the first failed test |
| `h` | Help |
| `q` | Quit; exits `0` when the last run passed |

## worldline playtest

Validates, compiles, runs and compares `worldline-scenario 2` files.

### validate

```text
worldline playtest validate <scenario.wlscenario>
```

Parses and compiles the file. Prints `WORLDLINE_PLAYTEST_VALIDATE=PASS` and the keys `scenario`,
`game`, `variant`, `domain`, `steps`, `observations`, `compiled.format` and `compiled.sha256`.
Validation does not check observation kinds; an unknown kind fails only at run time.

### compile

```text
worldline playtest compile <scenario.wlscenario> [--out=FILE]
```

Without `--out`, prints the compiled recorder input. With `--out`, writes it and prints
`WORLDLINE_PLAYTEST_COMPILE=PASS`, `scenario`, `compiled.format`, `compiled.sha256` and `output`.

### run

```text
worldline playtest run <scenario.wlscenario> [options]
```

| Option | Default | Effect |
| --- | --- | --- |
| `--root=DIR` | current directory | Worldline repository root; recorders run from here |
| `--work=DIR` | `<root>/.worldline/playtest` | Scratch root; the run uses `<work>/<scenario-name>/` |
| `--baseline=FILE` | none | Use this trace as the expected side instead of running the official recorder |
| `--candidate=CMD` | none | Command of an external implementation; split on spaces, quotes group |
| `--candidate-arg=ARG` | none | Append one candidate token as is; repeatable |
| `--out=FILE` | none | Write the produced trace (the candidate's, or the baseline when there is no candidate) |
| `--diff-out=FILE` | none | Write the `worldline-diff 2` report |
| `--timeout=SECONDS` | `900` | Limit for each recorder and candidate process |
| `--keep-scratch` | off | Keep `<work>/<scenario-name>/` after the run |

`--candidate-arg`, `--timeout` and `--keep-scratch` work but are not in the usage text.

The candidate command may use `{input}`, `{output}`, `{scenario}`, `{domain}`, `{variant}` and
`{workDir}` (or `{workdir}`). It also receives `WORLDLINE_SCENARIO_NAME`, `_DOMAIN`, `_VARIANT`,
`_FORMAT`, `_INPUT`, `_OUTPUT`, `_WORKDIR` and, for a file run, `_FILE`. It must write its trace to
`{output}` or to standard output. A first token that names a file under `--root` is resolved
against it.

| Code | Meaning |
| --- | --- |
| `0` | `WORLDLINE_PLAYTEST_RUN=PASS` |
| `3` | The candidate trace diverged from the baseline |
| `1` | An observation failed, a recorder or candidate failed, or a timeout |
| `2` | Unknown option, or wrong subcommand |

### diff

```text
worldline playtest diff <domain> <expected.trace> <actual.trace>
```

`domain` is one of `server-simulation`, `client-simulation`, `protocol`, `worldgen`, `saves`,
`rendering`. Prints `WORLDLINE_PLAYTEST_DIFF=MATCH` or `=DIVERGED`, then the
[`worldline-diff 2`](file-formats.md#worldline-diff-2) report. Exits `0` on a match and `3` on a
divergence.

## worldline init

```text
worldline init [--target=DIR] [--loader=NAME] [--template=NAME] [--host-only] [--no-wrapper] [--runtime=b1.7.3]
```

Creates a Gradle test project. It refuses a target that exists.

| Option | Default | Effect |
| --- | --- | --- |
| `--target=DIR` | `tests/worldline` | Where to create the project |
| `--loader=NAME` | `auto` | `auto`, `vanilla`, `modloader`, `stationapi` or `lazuli`; written to `playtest.toml` |
| `--template=NAME` | `basic` | `basic`, `storage`, `gui`, `optimization` or `multiplayer`; picks the sample spec |
| `--host-only` | off | Writes `enabled = false` under `[runtime]` so tests run without the game |
| `--no-wrapper` | off | Skip the Gradle wrapper download |
| `--runtime=b1.7.3` | `b1.7.3` | The only accepted runtime |

It writes `settings.gradle.kts`, a `build.gradle.kts` with only the plugin, a commented
`playtest.toml`, `README.md`, `.gitignore`, `src/test/java/example/ExampleWorldlineTest.java`,
`snapshots/` and `.local/oracles/b1.7.3/`, and downloads a hash-pinned Gradle wrapper unless
`--no-wrapper` is given. It prints `WORLDLINE_INIT=PASS`, `project=` and `next=`.

## worldline doctor (project)

```text
worldline doctor [tests/worldline]
```

With no argument or one path, checks a test project: JDK 21 or newer, `src/test/java`, the
packaged distribution, the official client JAR (size and SHA-256; skipped when `playtest.toml`
sets `enabled = false` under `[runtime]`), the optional server JAR, and that neither JAR is
tracked by Git. It finds the JARs through `game_files` and the
[precedence](../config-reference.md#precedence). Prints `+` for a pass, `x` for a failure and `o`
for an absent optional input or a configuration warning, then `WORLDLINE_DOCTOR=PASS` or `=FAIL`
(exit `1`).

`worldline doctor check|diff|profile|heal|report|integrity|triage ...` is the pack Doctor; see the
[Doctor reference](../../pack-doctor.md). It takes `--base` and `--suppressions` from the
[`[doctor]` table](../config-reference.md#doctor) of `playtest.toml` in the current folder.

## worldline playtest migrate

```text
worldline playtest migrate [--root=PATH] [--no-wrapper]
```

Without a `worldline-tests/` folder, writes `playtest.toml` in the root from
`worldline-test.properties` and `worldline.toml`, keeps the old files, and prints
`WORLDLINE_MIGRATE=PASS` and `wrote=`. It refuses when `playtest.toml` exists, when neither old
file exists, or when `worldline.toml` names a profile other than `b173-local`. See
[move to playtest.toml](../../../guides/playtest/configuration/migrate.md). The pre-2.0 spelling
`worldline migrate` still works.

With a `worldline-tests/` folder, creates `tests/worldline/` as a host-only project, copies
`worldline-tests/src/test/java` and `worldline-tests/src/test/snapshots` into it, and copies a
root `worldline-test.properties` to `legacy-worldline-test.properties`. It refuses when the
target exists. Prints `WORLDLINE_MIGRATE=PASS`.

## Related commands

These commands belong to other parts of Worldline but read Playtest output:

```text
worldline trace show <trace.wltrace>                   # print a canonical trace
worldline trace diff <left.wltrace> <right.wltrace>    # first divergence of two canonical traces
worldline trace html <left> [right] <output.html>      # canonical traces as a page
worldline scenario inspect <scenario.wlscenario>       # list the steps of a failure.wlscenario
worldline mod test diff <left.wlmtest> <right.wlmtest> # compare two failure.wlmtest files
```

`worldline scenario` reads the named-step files that `--minimize` and failures write. It does not
read `worldline-scenario 2` files, which use the same `.wlscenario` extension.
