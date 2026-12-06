---
title: Common errors
description: The messages Playtest prints when a run cannot start or a test cannot do what it asks, with the cause and the fix for each.
status: stable
since: 2.0
order: 1
---

# Common errors

Each entry quotes the message as the runner prints it, says why it happens and how to fix it.
Coded errors (`WLTEST E2101`, `E2302`) are also listed in
[error codes](../../../reference/playtest/api-reference/error-codes.md).

## Starting a run

### loader lazuli is not available yet

```text
worldline command failed: loader lazuli is not available yet: it is the planned host, the lazuli-loader, which hosts ModLoader, ModLoaderMP, jar-mods, StationAPI and the 1.2.5 bridge together
```

`playtest.toml` names a host the runtime does not have yet. The same applies to `[matrix] loader`
and to more than one mod archive. Pick `vanilla`, `modloader` or `stationapi`, or remove the
key; see [loader](../../../reference/playtest/config-reference.md#loader).

### mods mix archive types

```text
worldline command failed: mods mix archive types (a.jar: modloader, b.jar: stationapi); mixing types needs loader = "lazuli"
```

Your mods need more than one host. Test each type in its own project until the lazuli host
ships.

### unknown key NAME; did you mean KEY?

```text
worldline command failed: ~/my-mod/playtest.toml:2: unknown key runtime.sed; did you mean runtime.seed?
```

`playtest.toml` or the user config has a key Playtest does not know. Fix the name at that line;
every key is in the [config file reference](../../../reference/playtest/config-reference.md).

### no runtime provider for b1.7.3

```text
worldline command failed: no runtime provider for b1.7.3
```

The runner looked for a provider with that runtime id and found none. Either the provider is not
on the classpath (the runner JAR holds no adapters), or it does not register its id: the b1.7.3
adapter does not. Pass the class name and put the adapter on the classpath, as in
[run a spec on the game](../getting-started/first-game-run.md):

```bash
worldline-b173 test run build/spec-classes --provider=worldline.b173.B173TestRuntimeProvider
```

The same message appears without `--provider`, because the default provider is the b1.7.3 one.
Add `--no-runtime` for specs that do not need the game.

### no WorldlineSpec classes discovered

The spec source holds no concrete class that extends `WorldlineSpec`. Check the `-d` folder of
your `javac` call, and that spec classes are not abstract or nested.

### worldline command failed: example.Nope

```text
worldline command failed: example.Nope
```

The class name after the source does not exist in it. The message is only the class name. Check
the package and spelling, or drop the name to run every spec.

### worldline command failed: build/spec-classes

The spec source path does not exist. The message is only the path. Compile first, or fix the
path.

### unknown test option: --bogus

```text
worldline command failed: unknown test option: --bogus
```

A typo in an option. Every option is `--name=value` or a bare flag; see the
[CLI reference](../../../reference/playtest/api-reference/cli.md#options). The command exits `1`.

### no tests matched

```text
 FATAL  no tests matched
```

`--name`, `--file`, `--tag` or `--line` filtered out every test. Loosen the filter, or add
`--pass-with-no-tests` when an empty selection is fine.

### .only is forbidden in CI

```text
 FATAL  .only is forbidden in CI
```

A test is marked `.only()` and the run has `--ci`. Remove `.only()`, or pass `--allow-only`.

## Inside a test

### test did not configure a runtime provider

```text
   java.lang.IllegalStateException: test did not configure a runtime provider
```

The test called `context.tick()`, `context.block(...)` or another game method in a run with
`--no-runtime`. Run it with a provider, or keep game calls out of host-only tests.

### WLTEST E2201: test requires a runtime provider for b1.7.3

The test set `worldline().runtime(...)`, `.mod(...)` or `.world(...)`, and the run has no
provider. Drop `--no-runtime`.

### WLTEST E2202: test requires runtime ... but provider is ...

`worldline().runtime(id)` names a different runtime than `--provider` started. Run the test with
that provider, or filter it out with `--tag` or `--name`.

### WLTEST E2101: no promoted mapping for b1.7.3:stone

```text
   java.lang.IllegalArgumentException: WLTEST E2101: no promoted mapping for b1.7.3:stone
```

`block`, `item`, `entity` and `packet` accept only the promoted keys listed in the
[Java spec API](../../../reference/playtest/api-reference/java-api.md#semantic-selectors). For other
blocks, use `new worldline.api.BlockState(id, meta)` and `context.runtime().world()`.

### WLTEST E2102: b1.7.3:pig is entity, not block

The key exists, but as another kind. Use `entity("b1.7.3:pig")`.

### WLTEST E2103: block state ... has no promoted semantic mapping

`context.setBlock` got a `BlockState` you built yourself. Write it with
`context.runtime().world().setBlock(position, state)` instead.

### snapshot is missing; rerun with --update-snapshots

```text
   worldline.test.WorldlineAssertionError: snapshot is missing; rerun with --update-snapshots
   Expected  GreetingSpec.snap > snapshot > greeting
   Received  "hello"
```

The first run of a snapshot test. Run once with `-u`, review the file, commit it. Check that
`--snapshots` points at the same folder in every run.

### snapshot does not match

The stored value changed. If the change is intended, rerun with `-u` and review the diff.

### test timed out after 100ms

```text
   java.util.concurrent.TimeoutException: test timed out after 100ms
```

The attempt ran longer than its timeout (default 5,000 ms). Raise it with `.timeout(ms)` or
`--timeout=MS`. The artifacts hold `timeout-inventory.txt`, the threads that were running.

### timed-out runtime thread remained active; execution stopped

A runtime test timed out and its game thread did not stop within two seconds. The runner stops
the whole run, because the next test cannot get a clean runtime. Find the loop in
`timeout-inventory.txt`.

### E2302 UI capability unavailable: SCREENSHOT

The runtime's UI does not offer that action. The built-in b1.7.3 screens offer no screenshot,
focus, text or keyboard input. Check with `ui.supports(...)` before you act, or skip the test on
that runtime.

### UI assertion did not pass within 5 ticks

`awaitUi` ran out of ticks. Open the screen first, raise the tick count, or read
`failure.gui.txt` to see what the screen held.

## Scenarios

### line 3: unknown scenario directive: tick

The scenario has a keyword the format does not know. Options outside the shorthand list need
`option <key> <value>`; inputs need `@ <tick>` or `step`.

### unsupported game version: 1.2.5

`worldline-scenario 2` accepts only `game b1.7.3`. Use a `lockstep-script 4` with the server
recorder for 1.2.5.

### only first-party probe mods are supported in probe-spec 1

A scenario variant other than `vanilla` may name only the loaders `modloadermp` and `stationapi`
and the mods `worldline-probe` or `worldline`. To test your own mod on its loader, see
[mods in Java specs](../testing-your-mod/java-specs.md#know-what-each-loader-can-do-today).

### unsupported step op: tp

The op is not allowed for that domain or script version. The allowed ops are in
[file formats](../../../reference/playtest/api-reference/file-formats.md#options-by-domain).

### unsupported observation kind: ...

`validate` does not check observation kinds; the run does. Fix the spelling; the kinds are in
[file formats](../../../reference/playtest/api-reference/file-formats.md#observations).

### Cannot run program "./candidate.sh"

```text
worldline command failed: Cannot run program "./candidate.sh" (in directory "/path/to/Worldline"): Exec failed, error: 2 (No such file or directory)
```

The candidate runs with `--root` as its working directory, so a relative path is looked up there.
Pass an absolute path: `--candidate="$PWD/candidate.sh {input} {output}"`.

### external candidate produced no trace

The candidate exited `0` but wrote nothing to `{output}` or standard output. Write the trace to
the `{output}` path the runner gives you.

### domain recorder failed (exit N)

The official recorder failed. The message ends with the last 1,600 characters of its log; the
full log is `<work>/<scenario>/recorder.log` when you pass `--keep-scratch`. Run
`java tools/harness/Gate.java --runtime` to check the JARs and the toolchain.

### expected recorder trace not found

The recorder exited `0` but its trace was not where the runner reads it. Run the recorder alone
with the compiled input to see where it wrote.

### scene(s) not found

A `rendering` scenario renders a committed scene, named by `scene` (or the scenario name).
The render recorder fails with `scene(s) not found: <name>` inside `domain recorder failed`
when no `tools/harness/render/scenes/<name>.scene` exists. List the scenes with
`java -Xmx1g tools/harness/render/RenderOracle.java scenes`.
