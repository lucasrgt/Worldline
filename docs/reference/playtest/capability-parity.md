---
title: Playtest capability matrix
description: Every Worldline engine capability, the Playtest API, config key or command that reaches it, and the test that proves it.
status: draft
since: 2.0
---

# Playtest capability matrix

Find out whether a Worldline engine capability can be reached from Playtest today, through which API, config key or
command, and which test proves it. Every capability is meant to be reachable from Playtest; a `planned` row is a gap.

## Status values

| Status | Meaning | Proof column |
| --- | --- | --- |
| `exists` | The surface works and a test, spec or smoke exercises it | Required |
| `partial` | Some of the surface works; the rest of the named surface does not exist yet | Required |
| `planned` | No Playtest surface reaches the capability yet; the surface named is the intended one | Empty |

The engine column names an [evidence domain](../domains.md), a loader variant from
`evidence/manifest.properties`, or a tool: `rendering`, `mod-variants`, `doctor`, `optimization-lab`,
`sensitivity-atlas`, `coverage` or `scenarios`.

## Matrix

<!-- worldline:parity-table -->
46 capabilities: 25 `exists`, 12 `partial`, 9 `planned`.

| Capability | Engine | SDK surface | Status | Proof | Docs |
| --- | --- | --- | --- | --- | --- |
| `server-scenario-lockstep` | `server-simulation` | `worldline-scenario 2 domain server-simulation`, `worldline playtest run`, `gradle worldlineScenario` | exists | [`platform/cli/src/test/java/worldline/cli/PlaytestCliTest.java`](../../../platform/cli/src/test/java/worldline/cli/PlaytestCliTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `server-spec-runtime` | `server-simulation` | `runtime.provider = "b1.7.3-server-lifecycle"`, `ctx.runtime()`, `ctx.tick()` | partial | [`evidence/b1.7.3/vanilla/protocol/smokes/b173-lifecycle-provider-cycle/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/b173-lifecycle-provider-cycle/smoke.properties) | [`docs/reference/playtest/api-reference/ui-and-runtime-api.md`](api-reference/ui-and-runtime-api.md) |
| `server-multiplayer-lockstep` | `server-simulation` | `@ TICK login N NAME 0`, `observe player-at`, `planned: game().server().players(n)` | partial | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `vanilla-first-divergence` | `server-simulation` | `expect(evidence).toMatchVanilla(behavior, signal, signature)`, `worldline playtest diff` | partial | [`playtest/api/src/test/java/worldline/testapi/WorldlineDslTest.java`](../../../playtest/api/src/test/java/worldline/testapi/WorldlineDslTest.java) | [`docs/reference/playtest/api-reference/java-api.md`](api-reference/java-api.md) |
| `per-tick-expectations` | `server-simulation` | `observe block-at, player-at, entities-at, line-at, no-line`, `planned: expectAtTick(tick, check)` | partial | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `client-scenario-lockstep` | `client-simulation` | `worldline-scenario 2 domain client-simulation`, `worldline playtest run` | exists | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `client-spec-runtime` | `client-simulation` | `runtime.provider = "b1.7.3"`, `ctx.player()`, `ctx.block(pos)`, `ctx.setBlock(pos, state)` | exists | [`evidence/b1.7.3/vanilla/protocol/smokes/testkit-cycle/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/testkit-cycle/smoke.properties) | [`docs/reference/playtest/api-reference/java-api.md`](api-reference/java-api.md) |
| `client-ui-actions` | `client-simulation` | `ctx.ui()`, `GameUiQuery.click()`, `GameUiQuery.dragTo(target)`, `GameUiQuery.press(key)`, `ctx.awaitUi(query, ticks)` | exists | [`evidence/b1.7.3/vanilla/protocol/smokes/gui-actions/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/gui-actions/smoke.properties) | [`docs/reference/playtest/api-reference/ui-and-runtime-api.md`](api-reference/ui-and-runtime-api.md) |
| `client-input-and-clients` | `client-simulation` | `ctx.input()`, `ctx.player().lookAt(block)`, `planned: ctx.player(i).client()` | partial | [`playtest/api/src/test/java/worldline/testapi/GameInputCases.java`](../../../playtest/api/src/test/java/worldline/testapi/GameInputCases.java) | [`docs/guides/playtest/learn/client-input.md`](../../guides/playtest/learn/client-input.md) |
| `client-world-actions` | `client-simulation` | `ctx.useBlock(block, item)`, `ctx.pulseRedstone(block, ticks)`, `ctx.spawn(type, at)`, `expect(handle).within(ticks)`, `ctx.settle()` | exists | [`playtest/acceptance/actions/ActionSpec.java`](../../../playtest/acceptance/actions/ActionSpec.java) | [`docs/guides/playtest/learn/world-actions.md`](../../guides/playtest/learn/world-actions.md) |
| `client-seams-observation` | `client-seams` | `observe sound-at, particle-at`, `option trace`, `ctx.sounds()`, `ctx.particles()` | exists | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `lighting-spec-runtime` | `lighting` | `runtime.provider = "b1.7.3-server-light"`, `ctx.runtime()` | partial | [`evidence/b1.7.3/vanilla/protocol/smokes/b173-static-light-transport-cycle/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/b173-static-light-transport-cycle/smoke.properties) | [`docs/reference/playtest/api-reference/ui-and-runtime-api.md`](api-reference/ui-and-runtime-api.md) |
| `lighting-scenario` | `lighting` | `worldline-scenario 2 domain lighting`, `worldline playtest diff lighting` | exists | [`playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java`](../../../playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `wire-session-transcript` | `wire` | `worldline-scenario 2 domain protocol`, `wire/session.trace`, `worldline playtest diff protocol` | partial | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `wire-packet-assertions` | `wire` | `ctx.packets()`, `expect(packets).toInclude(packet(key))` | planned |  |  |
| `protocol-scenario` | `protocol` | `worldline-scenario 2 domain protocol`, `worldline playtest run` | exists | [`playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java`](../../../playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `client-fixtures` | `client-simulation` | `game().fixture(name).rotations(ALL).sealed()`, `ctx.rel(x, y, z)`, `worldline playtest export` | exists | [`playtest/acceptance/fixtures/FixtureSpec.java`](../../../playtest/acceptance/fixtures/FixtureSpec.java) | [`docs/guides/playtest/learn/worlds-and-fixtures.md`](../../guides/playtest/learn/worlds-and-fixtures.md) |
| `client-environments` | `client-simulation` | `game().environment(name)`, `time(t).rain().difficulty(n)` | exists | [`playtest/acceptance/fixtures/FixtureSpec.java`](../../../playtest/acceptance/fixtures/FixtureSpec.java) | [`docs/guides/playtest/learn/environments-and-batches.md`](../../guides/playtest/learn/environments-and-batches.md) |
| `worldgen-scenario` | `worldgen` | `worldline-scenario 2 domain worldgen`, `observe chunk-count`, `observe sha256` | exists | [`playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java`](../../../playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `worldgen-spec-assertions` | `worldgen` | `game().seed(n).worldgen()`, `expect(ctx.chunk(x, z))` | exists | [`playtest/acceptance/world/WorldSpec.java`](../../../playtest/acceptance/world/WorldSpec.java) | [`docs/guides/playtest/learn/worlds-and-fixtures.md`](../../guides/playtest/learn/worlds-and-fixtures.md) |
| `saves-scenario` | `saves` | `worldline-scenario 2 domain saves`, `worldline playtest diff saves` | exists | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `saves-reopen-and-nbt` | `saves` | `ctx.save().reopen()`, `tileEntity().nbt(path)` | exists | [`playtest/acceptance/saves/SaveSpec.java`](../../../playtest/acceptance/saves/SaveSpec.java) | [`docs/reference/playtest/api-reference/java-api.md`](api-reference/java-api.md) |
| `realtime-timing` | `realtime` | `playtest realtime` | planned |  | [`docs/reference/realtime.md`](../realtime.md) |
| `render-scenario` | `rendering` | `worldline-scenario 2 domain rendering`, `worldline playtest diff rendering` | exists | [`playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java`](../../../playtest/runner/src/test/java/worldline/testkit/PlaytestRunnerTest.java) | [`docs/reference/playtest/api-reference/file-formats.md`](api-reference/file-formats.md) |
| `render-screenshot-diff` | `rendering` | `ctx.screenshot(name)`, `GameUiImage.difference(expected).within(pixels, delta)` | partial | [`platform/engine-api/src/test/java/worldline/api/GameUiImageTest.java`](../../../platform/engine-api/src/test/java/worldline/api/GameUiImageTest.java) | [`docs/guides/playtest/screenshots-and-renders/renders.md`](../../guides/playtest/screenshots-and-renders/renders.md) |
| `render-visual-criteria` | `rendering` | `expectRender()`, `toMatchScreenshot(name)`, `contains(template)` | planned |  | [`docs/guides/playtest/screenshots-and-renders/renders.md`](../../guides/playtest/screenshots-and-renders/renders.md) |
| `loader-modloader` | `modloadermp` | `loader = "modloader"`, `runtime.provider = "modloader-b1.7.3"`, `variant modloadermp+worldline-probe` | exists | [`evidence/b1.7.3/vanilla/protocol/smokes/m767-modloader-forge-testkit-provider/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/m767-modloader-forge-testkit-provider/smoke.properties) | [`docs/guides/loader-variants.md`](../../guides/loader-variants.md) |
| `loader-stationapi` | `stationapi` | `loader = "stationapi"`, `runtime.provider = "stationapi-b1.7.3"`, `variant stationapi+worldline-probe` | exists | [`evidence/b1.7.3/vanilla/protocol/smokes/m620-stationapi-testkit-driver/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/m620-stationapi-testkit-driver/smoke.properties) | [`docs/guides/loader-variants.md`](../../guides/loader-variants.md) |
| `loader-forge-b1.7.3` | `forge-1.0.6` | `runtime.provider = "forge-b1.7.3"`, `loader = "forge"` | partial | [`evidence/b1.7.3/vanilla/protocol/smokes/m767-modloader-forge-testkit-provider/smoke.properties`](../../../evidence/b1.7.3/vanilla/protocol/smokes/m767-modloader-forge-testkit-provider/smoke.properties) | [`docs/reference/playtest/api-reference/ui-and-runtime-api.md`](api-reference/ui-and-runtime-api.md) |
| `loader-ornithe` | `ornithe` | `worldline test run --official --loader=ornithe` | exists | [`playtest/acceptance/OfficialClientAcceptance.java`](../../../playtest/acceptance/OfficialClientAcceptance.java) | [`docs/guides/playtest/testing-your-mod/java-specs.md`](../../guides/playtest/testing-your-mod/java-specs.md) |
| `official-client-specs` | `mod-variants` | `worldline test run SPECS --official --mod=JAR` | exists | [`playtest/acceptance/OfficialClientAcceptance.java`](../../../playtest/acceptance/OfficialClientAcceptance.java) | [`docs/guides/playtest/testing-your-mod/java-specs.md`](../../guides/playtest/testing-your-mod/java-specs.md) |
| `game-1.2.5-forge` | `forge-1.2.5` | `game = "1.2.5"`, `loader = "forge"` | planned |  | [`docs/reference/playtest/config-reference.md`](config-reference.md) |
| `loader-detection` | `mod-variants` | `loader = "auto"`, `mods = [archives]` | exists | [`platform/projectconfig/src/test/java/worldline/projectconfig/LoaderHostsTest.java`](../../../platform/projectconfig/src/test/java/worldline/projectconfig/LoaderHostsTest.java) | [`docs/reference/playtest/config-reference.md`](config-reference.md) |
| `loader-matrix` | `mod-variants` | `[matrix] loader = [hosts]` | partial | [`platform/cli/src/test/java/worldline/cli/ModpackCliTest.java`](../../../platform/cli/src/test/java/worldline/cli/ModpackCliTest.java) | [`docs/reference/playtest/config-reference.md`](config-reference.md) |
| `loader-lazuli` | `lazuli-loader` | `loader = "lazuli"` | planned |  | [`docs/reference/playtest/config-reference.md`](config-reference.md) |
| `doctor-pack-checks` | `doctor` | `worldline doctor check`, `worldline doctor diff`, `worldline doctor triage`, `[doctor] base`, `[doctor] suppressions`, `[doctor.allow]`, `[doctor.budget]`, `gradle playtestDoctor` | exists | [`platform/cli/src/test/java/worldline/cli/TestProjectConfigTest.java`](../../../platform/cli/src/test/java/worldline/cli/TestProjectConfigTest.java) | [`docs/reference/playtest/config-reference.md`](config-reference.md) |
| `doctor-integrity-heal` | `doctor` | `worldline doctor integrity`, `worldline doctor heal`, `playtest heal`, `gradle playtestHeal` | exists | [`loaders/packdoctor/test_heal.py`](../../../loaders/packdoctor/test_heal.py)<br>[`loaders/packdoctor/test_runtime.py`](../../../loaders/packdoctor/test_runtime.py) | [`docs/reference/pack-doctor.md`](../pack-doctor.md) |
| `optimization-lab-ab` | `optimization-lab` | `worldline doctor profile A B --base V`, `worldline doctor profile --lab FILE` | partial | [`loaders/packdoctor/test_lab_profiling.py`](../../../loaders/packdoctor/test_lab_profiling.py) | [`docs/reference/pack-doctor.md`](../pack-doctor.md) |
| `optimization-bench-spec` | `optimization-lab` | `playtest bench` | planned |  |  |
| `sensitivity-mutation` | `sensitivity-atlas` | `playtest mutate` | planned |  | [`docs/reference/sensitivity-atlas.md`](../sensitivity-atlas.md) |
| `scenario-semantic-coverage` | `coverage` | `worldline coverage <scenario> [trace] [min-percent]` | partial | [`platform/coverage/src/test/java/worldline/coverage/CoverageTest.java`](../../../platform/coverage/src/test/java/worldline/coverage/CoverageTest.java) |  |
| `game-code-coverage` | `coverage` | `playtest coverage` | planned |  | [`docs/reference/unreachable-code.md`](../unreachable-code.md) |
| `scenario-files` | `scenarios` | `worldline playtest validate`, `worldline playtest compile`, `worldline playtest run`, `worldline playtest diff`, `gradle worldlineScenarioValidate` | exists | [`platform/cli/src/test/java/worldline/cli/PlaytestCliTest.java`](../../../platform/cli/src/test/java/worldline/cli/PlaytestCliTest.java) | [`docs/reference/playtest/api-reference/cli.md`](api-reference/cli.md) |
| `frozen-situations` | `scenarios` | `worldline playtest cases`, `worldline playtest check`, `worldline playtest check --mod` | exists | [`platform/cli/src/test/java/worldline/cli/PlaytestCliTest.java`](../../../platform/cli/src/test/java/worldline/cli/PlaytestCliTest.java) | [`docs/reference/playtest/frozen-situations.md`](frozen-situations.md) |
| `scenario-java-builder` | `scenarios` | `EvidenceScenario builder`, `DomainScenarioRunner` | exists | [`playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java`](../../../playtest/api/src/test/java/worldline/testapi/ScenarioApiTest.java) | [`docs/reference/playtest/api-reference/scenario-api.md`](api-reference/scenario-api.md) |
| `declarative-checks` | `scenarios` | `src/playtest/checks/*.toml [[check]]` | planned |  | [`docs/guides/playtest/authoring/declarative-checks.md`](../../guides/playtest/authoring/declarative-checks.md) |
<!-- /worldline:parity-table -->

## The matrix file

The table above is generated from `playtest/parity.tsv`, one tab-separated row per capability with the
columns `capability`, `engine`, `sdk_surface`, `status`, `proof` and `doc`. `sdk_surface` items are separated by
`; `, and `proof` and `doc` hold repository paths separated by commas.

The gate step `playtest-parity` runs `gate/PlaytestParityCheck.java` and fails when:

- an evidence domain or variant in `evidence/manifest.properties` has no row;
- a row names an unknown engine, an invalid status or a capability slug used twice;
- an `exists` or `partial` row has no proof, or a `planned` row has one;
- a proof or doc path does not exist;
- this page's table differs from the file.

After editing the file, regenerate the table:

```sh
java gate/PlaytestParityCheck.java --write   # rewrites the table on this page
```
