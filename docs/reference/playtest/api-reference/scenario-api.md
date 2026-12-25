---
title: Scenario API
description: Java classes for tools that generate, parse, run or diff scenarios, and how they relate to the 2.0 .scenario files.
status: draft
since: 2.0
order: 6
---

# Scenario API

Build, parse or run scenarios from your own Java program, such as a tool that generates them. To write a scenario by
hand and run it, you don't need these classes: write a [scenario file](file-formats.md#scenario-files) and run
`./gradlew playtest`.

## Formats today and in 2.0

The classes on this page read and write today's [worldline-scenario 2](file-formats.md#today-worldline-scenario-2)
format. Planned for 2.0: `ScenarioFormat` also reads and writes `playtest-scenario 1`, the format of `.scenario`
files in `src/playtest/scenarios/`.

The authoring classes are in `worldline-test-api` (Java 8); the runner classes are in the runner JAR (Java 21).

```java title="src/main/java/example/BuildScenario.java"
package example;

import worldline.testapi.ScenarioCompiler;
import worldline.testapi.ScenarioFormat;
import worldline.testapi.Scenarios;
import worldline.testmodel.CompiledScenario;
import worldline.testmodel.EvidenceDomain;
import worldline.testmodel.EvidenceScenario;

public final class BuildScenario {
    public static void main(String[] arguments) {
        EvidenceScenario scenario = Scenarios.scenario("glass-drop")
                .domain(EvidenceDomain.SERVER_SIMULATION)
                .seed(17320110707L)
                .ticks(40)
                .setBlock(5, 0, "~0", 0, 20, 0)
                .breakBlock(20, 0, "~0", 0)
                .observeMinTicks(40)
                .build();
        System.out.print(ScenarioFormat.format(scenario));
        CompiledScenario compiled = ScenarioCompiler.compile(scenario);
        System.out.println(compiled.targetFormat() + " " + compiled.sha256());
    }
}
```

Compiled with `--release 8` against `worldline-test-api` and run, it prints:

```text
worldline-scenario 2
name glass-drop
game b1.7.3
variant vanilla
domain server-simulation
seed 17320110707
ticks 40
@ 5 set 0 ~0 0 20 0
@ 20 break 0 ~0 0
observe min-ticks 40
lockstep-script 1 0b480dfa8d1710ec5feca70bb10288d259847fd8c4d5065f189da2de5a059682
```

## Scenarios.Builder

`worldline.testapi.Scenarios.scenario(String name)` returns a builder. `build()` returns an
immutable `EvidenceScenario`; `domain` is required.

| Method | Writes |
| --- | --- |
| `game(String)` | `game` |
| `variant(String)`, `variant(VariantSpec)` | `variant` |
| `modVariant(String loader, String... mods)` | `variant loader+mods` |
| `domain(EvidenceDomain)`, `domain(String)` | `domain` |
| `option(String key, String value)` | any option |
| `seed(long)`, `ticks(int)`, `preload(int)`, `mobs(boolean)`, `anchor(String)`, `digestEvery(int)` | the option of that name |
| `dimension(int)`, `worldMode(String)`, `renderMode(String)`, `difficulty(int)`, `entityRadius(int)` | `dimension`, `mode`, `render`, `difficulty`, `entity-radius` |
| `saveCase(String)`, `scene(String)`, `side(String)` | `case`, `scene`, `side` |
| `at(int tick, String op, String... args)` | `@ tick op args` |
| `setBlock(int tick, int x, String y, int z, int id, int meta)` | `@ tick set x y z id meta` |
| `breakBlock(int tick, int x, String y, int z)` | `@ tick break x y z` |
| `useBlock(int tick, int x, String y, int z, int side, int item, int count, int damage)` | `@ tick use x y z side item count damage` |
| `spawnEntity(int tick, int x, String y, int z, String name, int yaw)` | `@ tick spawn ...` |
| `key(int tick, String key, String state)`, `mouse(int tick, int button, String state)` | client `key` and `mouse` |
| `step(String op, String... args)` | `step op args` |
| `observe(String kind, String... args)` | `observe kind args` |
| `observeTwinsMatch()`, `observeContains(String)`, `observeMinTicks(int)`, `observeBlockStateSeen(int, int)`, `observeChunkCount(int)`, `observeMarker(String...)` | the observation of that name |
| `observeBlockAt(int tick, int x, int y, int z, int id, int meta)`, `observePlayerAt(int tick, String player, String... fields)`, `observeEntitiesAt(int tick, String name, int count)`, `observeSoundAt(int tick, String sound)`, `observeLineAt(int tick, String first, String... tokens)`, `observeNoLine(String... tokens)` | the [observation of one tick](file-formats.md#observations) of that name |

## ScenarioFormat

`worldline.testapi.ScenarioFormat`

| Member | Description |
| --- | --- |
| `HEADER` | `"worldline-scenario 2"` |
| `read(Path)` | Parses a file |
| `parse(String)`, `parse(List<String>)` | Parses text or lines; CRLF and CR become LF |
| `format(EvidenceScenario)` | Serializes; `parse(format(s))` equals `s` |

Errors are `IllegalArgumentException` with `line N:` in the message.

## ScenarioCompiler

`worldline.testapi.ScenarioCompiler.compile(EvidenceScenario)` returns a `CompiledScenario`.
The rules per domain are in [file formats](file-formats.md#options-by-domain).

## Model classes

Package `worldline.testmodel`:

| Class | Members |
| --- | --- |
| `EvidenceDomain` | `SERVER_SIMULATION`, `CLIENT_SIMULATION`, `PROTOCOL`, `WORLDGEN`, `SAVES`, `RENDERING`; `id()`, `traceFormat()`, `unitKind()`, `parse(String)` |
| `VariantSpec` | `vanilla()`, `of(loader, mods)`, `parse(String)`; `id()`, `isVanilla()`, `loader()`, `mods()` |
| `EvidenceScenario` | `name()`, `gameVersion()`, `variant()`, `domain()`, `options()`, `option(key)`, `option(key, default)`, `steps()`, `observations()` |
| `ScenarioAction` | `at(tick, op, args)`, `directive(op, args)`; `isTicked()`, `tick()`, `op()`, `args()`, `formatLine()` |
| `ScenarioObservation` | `of(kind, args)`; `kind()`, `args()`, `formatLine()` |
| `CompiledScenario` | `targetFormat()`, `fileExtension()`, `content()`, `sha256()`, `metadata(key, default)` |
| `TraceDiffReport` | `matched()`, `domain()`, `expectedLabel()`, `actualLabel()`, `firstUnitKind()`, `firstUnit()`, `firstField()`, `lineNumber()`, `expectedValue()`, `actualValue()`, `totalDiffs()`, `details()`, `render()` |
| `ScenarioRunReport` | `passed()`, `mode()`, `baselineSha256()`, `actualSha256()`, `traceText()`, `diff()`, `observationFailures()`, `summary()`, `durationMillis()`, `render()` |

## DomainScenarioRunner

`worldline.testkit.DomainScenarioRunner` runs a scenario on the official game. With a candidate, a command that runs
the same scenario on your own server or client and writes its trace, it also compares the two runs.

```java title="src/main/java/example/RunScenario.java"
package example;

import java.nio.file.Paths;
import java.util.Arrays;
import worldline.testkit.DomainScenarioRunner;
import worldline.testkit.ScenarioRunnerOptions;
import worldline.testmodel.ScenarioRunReport;

public final class RunScenario {
    public static void main(String[] arguments) throws Exception {
        ScenarioRunReport report = new DomainScenarioRunner().run(
                Paths.get("world-idle.wlscenario"),
                new ScenarioRunnerOptions()
                        .repositoryRoot(Paths.get(arguments[0]))
                        .baselineTrace(Paths.get("expected.trace"))
                        .externalCommand(Arrays.asList(
                                Paths.get("candidate.sh").toAbsolutePath().toString(),
                                "{input}", "{output}"))
                        .timeoutSeconds(300));
        System.out.println(report.passed() + " " + report.diff().firstUnit() + " "
                + report.diff().firstField());
    }
}
```

Run from a folder that holds the scenario, a saved trace and a candidate script, with the
Worldline checkout as the argument, it prints `false tick 1 block(-95,3,53)` for a candidate whose trace first differs at
tick 1.
The runner classes need Java 21.

| `ScenarioRunnerOptions` method | Default | CLI option |
| --- | --- | --- |
| `repositoryRoot(Path)` | current directory | `--root` |
| `workDirectory(Path)` | `<root>/.worldline/testkit2` | `--work` |
| `baselineTrace(Path)` | none | `--baseline` |
| `externalCommand(List<String>)` | none | `--candidate`, `--candidate-arg` |
| `timeoutSeconds(int)` | `900` | `--timeout` |
| `keepScratch(boolean)` | `false` | `--keep-scratch` |
| `scenarioFile(Path)` | set by `run(Path, ...)` | none |

`run(EvidenceScenario, options)` works on an in-memory scenario; `{scenario}` is then empty.

## DomainTraceDiff and ObservationEvaluator

| Method | Description |
| --- | --- |
| `DomainTraceDiff.compare(domain, expected, actual)` | Compares two trace texts |
| `DomainTraceDiff.compare(domain, expectedLabel, expected, actualLabel, actual)` | Same, with labels for the report |
| `ObservationEvaluator.evaluate(observations, trace, sha256, twinsMatched)` | Returns one message per failed observation |

Both classes are in `worldline.testkit`.
