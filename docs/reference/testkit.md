---
title: TestKit 2.0
description: Scenario API, plain-text format, twin runner, external candidate diffing, and worked examples across Worldline's six evidence domains.
status: stable
since: 2.0
---

# TestKit 2.0

TestKit 2.0 is the scenario authoring, compilation, twin execution, and trace diffing SDK over
Worldline's six evidence domains (`server-simulation`, `client-simulation`, `protocol`, `worldgen`,
`saves`, and `rendering`) and first-party mod probes (`mods/probes/`).

## Java 8 authoring API

Authoring types live in `modules/testmodel` (`worldline.testmodel`) and `modules/testapi`
(`worldline.testapi`), compiled with `--release 8` and distributed in `worldline-test-api`.

| Type | Role |
| --- | --- |
| `EvidenceDomain` | Enum of the six evidence domains and their trace formats |
| `VariantSpec` | Validated `vanilla` or `loader+mod...` variant identity (mods sorted) |
| `EvidenceScenario` | Immutable scenario model (`name`, `gameVersion`, `variant`, `domain`, `options`, `steps`, `observations`) |
| `ScenarioAction` | Ordered tick-scheduled (`@ TICK OP ...`) or declarative (`step OP ...`) action |
| `ScenarioObservation` | Declarative observation checked against the produced trace |
| `Scenarios` | Fluent Java 8 builder (`Scenarios.scenario(name)...build()`) |
| `ScenarioFormat` | Deterministic parser and serializer for plain-text `worldline-scenario 2` |
| `ScenarioCompiler` | Deterministic compiler from `EvidenceScenario` to `CompiledScenario` |
| `CompiledScenario` | Target recorder script/spec bytes plus SHA-256 and execution metadata |
| `TraceDiffReport` | Structured comparison report naming the first divergent tick, chunk, frame, file, packet, or probe field |
| `ScenarioRunReport` | End-to-end execution result combining compiled input, baseline/actual digests, diff report, and observation checks |

Example in Java 8:

```java
EvidenceScenario scenario = Scenarios.scenario("vanilla-redstone-clock")
        .game("b1.7.3")
        .variant("vanilla")
        .domain(EvidenceDomain.SERVER_SIMULATION)
        .seed(17320110707L)
        .ticks(60)
        .preload(16)
        .mobs(false)
        .anchor("none")
        .digestEvery(20)
        .setBlock(1, 0, "100", 0, 1, 0)
        .setBlock(1, 0, "101", 0, 55, 0)
        .observeTwinsMatch()
        .observeMinTicks(60)
        .build();
CompiledScenario compiled = ScenarioCompiler.compile(scenario);
```

## Plain-text format (`worldline-scenario 2`)

Files use UTF-8 text with LF line endings. Comments start with `#` at line start or after
whitespace. The first non-comment line must be `worldline-scenario 2`.

Required header directives:

- `name <id>`: lowercase identifier (`[a-z0-9][a-z0-9._-]*`)
- `domain <domain>`: one of `server-simulation`, `client-simulation`, `protocol`, `worldgen`,
  `saves`, `rendering`

Optional header directives:

- `game <version>`: defaults to `b1.7.3`
- `variant <variant>`: defaults to `vanilla`; mod variants use `loader+mod1+mod2`
- Domain options: shorthand keys (`seed`, `ticks`, `preload`, `mobs`, `anchor`, `digest-every`,
  `dimension`, `mode`, `world`, `render`, `difficulty`, `entity-radius`, `case`, `scene`, `side`,
  `graphics`, `render-distance`, `gui-scale`, `time`, `weather`, `partial-ticks`, `screen`,
  `script-version`, `nether`, `pvp`, `runs`, `camera`, and auxiliary RNG seeds) or generic
  `option <key> <value>`

Steps and observations:

- `@ <tick> <op> [args...]`: tick-scheduled input for `server-simulation` or `client-simulation`
- `step <op> [args...]`: declarative directive for `rendering`, `worldgen`, `saves`, `protocol`,
  or mod probe scenarios
- `observe <kind> [args...]`: declarative assertion evaluated against the recorded trace:
  `twins-match`, `contains`, `marker`, `line-prefix`, `sha256`, `min-ticks`, `block-state-seen`,
  `block-changes-at-least`, `chunk-count`, `populated-all`, `chunk-field`

`ScenarioFormat.parse(ScenarioFormat.format(scenario))` preserves exact round-trip equality.

## Deterministic compilation targets

`ScenarioCompiler.compile(scenario)` compiles each `(variant, domain)` pair deterministically to
the input consumed by the domain's existing recorder:

| Variant | Domain | Target format | Public recorder entry point |
| --- | --- | --- | --- |
| `vanilla` | `server-simulation` | `lockstep-script 1` or `2` | `tools/harness/Gate.java --server-lockstep run` |
| `vanilla` | `client-simulation` | `client-script 1` | `tools/harness/clientstep/ClientLockstep.java run` |
| `vanilla` | `worldgen` | `worldgen-spec 1` | `tools/harness/terrain/TerrainOracle.java run\|real-start` |
| `vanilla` | `saves` | `saves-spec 1` | `tools/harness/saves/SavesOracle.java <case>` |
| `vanilla` | `rendering` | `render-scene 1` | `tools/harness/render/RenderOracle.java verify <scene>` |
| `vanilla` | `protocol` | `protocol-spec 1` | `tools/harness/wire/WireOracle.java record` |
| `modloadermp+worldline-probe` | any | `probe-spec 1` | `mods/probes/VerifyArtifacts.java`, `BuildModLoaderProbe.java`, `SmokeModLoaderProbe.java` |
| `stationapi+worldline-probe` | any | `probe-spec 1` | `mods/probes/VerifyArtifacts.java`, `BuildStationApiProbe.java`, `SmokeStationApiProbe.java` |

## Twin runner and external candidate mode

`DomainScenarioRunner` (`modules/testkit`) executes scenarios headlessly with `-Xmx1g` on every
child JVM, `DISPLAY`/`WAYLAND_DISPLAY`/`XAUTHORITY` unset, and at most two concurrent game
processes.

### Official twin-pair mode

Running without `--candidate` invokes the domain's public recorder entry point directly. Vanilla
recorders execute both the untouched official Beta 1.7.3 JAR and the RetroMCP-mapped twin (four
processes total, two per twin) and require byte-identical traces. Mod probe scenarios verify local
loader/mod descriptors, verify reproducible builds of the first-party probe JARs under
`mods/probes/`, and run independent headless executions whose normalized `probe-trace 1` outputs
must match.

### External candidate mode

Passing `--candidate="<command>"` (or `ScenarioRunnerOptions.externalCommand(...)`) compares an
external implementation against the official twin trace (or a pre-recorded `--baseline=<file>`):

- Placeholders substituted in command tokens: `{input}` (compiled script/spec file), `{output}`
  (expected candidate trace path), `{scenario}`, `{domain}`, `{variant}`, `{workDir}`.
- Environment variables set on the candidate process: `WORLDLINE_SCENARIO_INPUT`,
  `WORLDLINE_SCENARIO_OUTPUT`, `WORLDLINE_SCENARIO_DOMAIN`, `WORLDLINE_SCENARIO_VARIANT`,
  `WORLDLINE_SCENARIO_FORMAT`, `WORLDLINE_SCENARIO_WORKDIR`.
- The candidate writes the domain trace format to `{output}` (or stdout when `{output}` is not
  created).

### Structured diff reporting (`worldline-diff 2`)

`DomainTraceDiff` compares expected and actual traces and reports the first divergent unit and
field:

- `server-simulation` (`lockstep-trace 1` / `2`): `first.unit=tick <N>`, fields `summary.<key>`,
  `block(x,y,z)`, `entity(id:name).<col>`, `player(idx).<key>`, `digest.<key>`
- `client-simulation` (`client-trace 1`): `first.unit=tick <N>`, fields `summary.<key>`,
  `player.<col>`, `inventory.<key>`, `block(x,y,z)`, `digest.<key>`
- `worldgen` (`terrain-trace 1`): `first.unit=chunk (cx,cz)`, fields `blocks`, `meta`, `skylight`,
  `blocklight`, `height`, `biomes`, `populated`
- `rendering` (`render-evidence 1`): `first.unit=frame <scene>`, fields `rgba_sha256`,
  `non_black_pixels`, `channel_mean`, `hist_*_16`, `luma_grid[row]`
- `saves` (`saves-digest 1`): `first.unit=<file>` or `<file> chunk (cx,cz)`, fields `raw_sha256`,
  `nbt_sha256`, `comp_sha256`, `size`, `sector`
- `protocol` (`wire-trace 1`): `first.unit=<DIR> #<seq> 0x<HH> <Name>`, semantic fields and
  `raw_sha256`
- `probe-trace 1`: `first.unit=<marker>`, fields inside `registered`, `probe.build.*`, `packet.rx`
- Legacy canonical traces (`v2|seed=...`): delegated directly to `worldline.analysis.TraceDiff`

## CLI commands

The `worldline testkit` command group is built into `worldline.cli.WorldlineCli` and the packaged
`worldline-test-runner` JAR:

```text
worldline testkit validate <scenario.wlscenario>
worldline testkit compile <scenario.wlscenario> [--out=FILE]
worldline testkit run <scenario.wlscenario> [--root=DIR] [--work=DIR] [--baseline=FILE] [--candidate=CMD] [--out=FILE] [--diff-out=FILE]
worldline testkit diff <domain> <expected.trace> <actual.trace>
```

Exit codes: `0` on pass/match, `3` on trace divergence, `1` on runtime or observation failure,
`2` on invalid usage.

## Worked examples

Three runnable examples live under `testkit/examples/`:

1. `testkit/examples/vanilla-redstone-clock/scenario.wlscenario`: `server-simulation` four-repeater
   redstone clock cycling over 60 ticks (`lockstep-script 1`).
2. `testkit/examples/worldgen-seed-check/scenario.wlscenario`: `worldgen` 9x9 Overworld origin-halo
   seed check (`17320110707`, 81 populated chunks).
3. `testkit/examples/probe-mod-scenario/scenario.wlscenario`: `modloadermp+worldline-probe` server
   probe verification using only the first-party probe in `mods/probes/modloader/`.

## Project extensions

A mod project declares Worldline extensions under `<project>/worldline/extensions/<id>/`, one
directory per extension. `testkit/templates/extensions/TEMPLATE.properties` is the shape of an
extension's `manifest.properties`, and `SEMANTICS_TEMPLATE.properties` the shape of its
optional `semantics.properties`. Discovery skips the two template names if a project copies them
into its `worldline/extensions/` folder.

## Gradle integration and 1.x compatibility

The Gradle plugin in `testkit/gradle-plugin/` registers `worldlineScenarioValidate` and
`worldlineScenario` alongside the existing 1.x `worldlineTest*` tasks. Configure `scenarioFile`,
optional `baselineTrace`, and optional `candidateCommand` on the `worldline { ... }` extension.

All 1.x public TestKit entry points (`Worldline`, `WorldlineSpec`, `Expect`, `BehaviorExpectation`,
`TestRunner`, `worldline test ...`, `worldline scenario ...`, and server/client providers) remain
operational so existing specs, adapters, and Atlas checks continue without breakage.
