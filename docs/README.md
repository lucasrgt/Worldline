---
title: Worldline documentation
description: Index of every page.
status: stable
since: 2.0
---

# Worldline documentation

Every page under `docs/` outside `docs/history/` is listed here; the gate fails on an unlisted page.

## Start here

- [Getting started](guides/getting-started.md): fresh clone to passing `verify-fast`, and every `local/` input.
- [Using Worldline for your mod](guides/use-it-for-your-mod.md): Doctor checkups, loader setup, and scenario scripts.
- [Status](STATUS.md): what each domain covers today.
- [Running the oracle](guides/running-the-oracle.md)

## Reference

- [Evidence domains](reference/domains.md)
- [Evidence manifest and PIN format](reference/evidence.md)
- [Cross-project contracts](reference/contracts.md): format schemas, the hook-surface IDL, the generator and the drift check
- [Lint knowledge export](reference/lint-knowledge.md): lint-knowledge 1 schema, exporter and source provenance
- [Minecraft 1.2.5 reference and porting plan](reference/mc-1.2.5.md)
- [Minecraft 1.2.5 to Beta 1.7.3 era-delta census](reference/era-delta.md)
- [Minecraft Beta 1.7.3 mod-surface census](reference/mod-surface-b1.7.3.md)
- [Minecraft 1.2.5 mod-surface census](reference/mod-surface-1.2.5.md)
- [Minecraft 1.2.5 bridge backport surface](reference/backport-surface-1.2.5.md)
- [Minecraft 1.2.5 mod-scoped Protocol 29 suite](reference/protocol-1.2.5.md)
- [Oracle interface](reference/oracle-interface.md)
- [Gate CLI](reference/gate.md)
- [Environment variables](reference/environment.md): every `WORLDLINE_` variable the code reads, its default and its effect
- [Continuous integration](reference/ci.md): GitHub Actions jobs, caching, changed-oracle planning and game lanes
- [Release packaging and distribution](reference/releases.md): engine jars, source provider bundles, Central dry-run validation, CLI zip, and notices audit
- [Harness JVM flags](reference/harness-jvm.md): default game JVM flags, class data sharing and compile reuse
- [Game JDK](reference/game-jdk.md): the canonical Temurin 8 twin JDK, where PINs and receipts record it, and the reseal
- [Cross-JDK verification matrix](reference/cross-jdk-matrix.md): Temurin 8 versus JDK 21 full-mode hash comparison and root-cause ledger
- [Playtest reference](reference/testkit.md): every Playtest reference page, grouped by what you look up
- [Playtest config file reference](reference/playtest/config-reference.md): every key of `playtest.toml` and the user config, and the planned 2.0 keys
- [Playtest machine map](reference/playtest/machine-map.md): the TOML file that names a mod machine's slots, tanks and energy
- [Playtest Java spec API](reference/playtest/api-reference/java-api.md): specs, `TestContext`, assertions, selectors, UI and providers
- [Playtest UI, providers and runner](reference/playtest/api-reference/ui-and-runtime-api.md): the UI tree, waits, runtime providers and `TestRunner`
- [Playtest CLI](reference/playtest/api-reference/cli.md): Gradle tasks, `playtest` commands, run options and exit codes
- [Playtest scenario and trace formats](reference/playtest/api-reference/file-formats.md): `.scenario` files (`playtest-scenario 1`), `.fixture` files, and today's `worldline-scenario 2`, compiled targets and `worldline-diff`
- [Playtest project files](reference/playtest/api-reference/project-files.md): snapshots, artifacts and reports
- [Playtest frozen situations](reference/playtest/frozen-situations.md): the 1,239 Beta 1.7.3 situations with a frozen result, and how to run them against a mod or another engine
- [Playtest scenario API](reference/playtest/api-reference/scenario-api.md): building, parsing and running scenarios from your own Java tools
- [Playtest Gradle plugin](reference/playtest/api-reference/gradle-plugin.md): the 2.0 tasks and `playtest {}` block, and today's tasks, extension and discovery
- [Playtest error codes](reference/playtest/api-reference/error-codes.md)
- [Playtest server matrix](reference/playtest/server-matrix.md): every Beta 1.7.3 server command and property with its Playtest API
- [Playtest rename map](reference/playtest-rename-map.md): identifiers that still say TestKit
- [Trace formats](reference/trace-formats.md): compiled targets, probe traces and `worldline-diff 2` reports
- [Playtest capability matrix](reference/playtest/capability-parity.md): every engine capability, the Playtest surface that reaches it and its proof
- [Vanilla behaviours](reference/playtest/vanilla-behaviours/index.md): what a behaviour and a family are, replaying one and what must match
- [Vanilla behaviours: Mobs](reference/playtest/vanilla-behaviours/mobs.md)
- [Vanilla behaviours: Player](reference/playtest/vanilla-behaviours/player.md)
- [Vanilla behaviours: Items and tools](reference/playtest/vanilla-behaviours/items.md)
- [Vanilla behaviours: Blocks](reference/playtest/vanilla-behaviours/blocks.md)
- [Vanilla behaviours: Redstone](reference/playtest/vanilla-behaviours/redstone.md)
- [Vanilla behaviours: Nature](reference/playtest/vanilla-behaviours/nature.md)
- [Vanilla behaviours: World](reference/playtest/vanilla-behaviours/world.md)
- [External-server conformance](reference/external-conformance.md)
- [Subsystem census](reference/subsystem-census.md)
- [Unreachable code ledger](reference/unreachable-code.md): provably dead bytecode across b1.7.3 and 1.2.5 and raw vs reachable coverage
- [Float and double recompile defects](reference/recompile-fp-arithmetic.md): constant-unfolding and FP reassociation audit across b1.7.3 and 1.2.5
- [Cross-oracle consistency checks](reference/cross-oracle-checks.md): automated cross-domain checks, audited findings and artifact gaps
- [Sensitivity Atlas](reference/sensitivity-atlas.md): 15-domain fault-injection sensitivity campaign, blind-spot closures and survivor reasons
- [Sensitivity sweep](reference/sensitivity-sweep.md): the Atlas over every frozen case with optimizer-model defects, the blind-spot map, and what Lazuli can rely on
- [Credits](reference/credits.md): the projects Worldline stands on, their licenses and the fixes sent upstream
- [Entity and item census](reference/census-entities-items.md): observed entity and item behavior TSVs
- [Server simulation](reference/server-simulation.md): the server lockstep recorder, `lockstep-script 1` and `lockstep-trace 1`
  - [Server simulation formats](reference/server-simulation/formats.md)
  - [Server simulation loader variants](reference/server-simulation/variants.md)
  - [Server simulation determinism](reference/server-simulation/determinism.md)
  - [Server simulation evidence](reference/server-simulation/evidence.md)
  - [Server simulation coverage](reference/server-simulation/coverage.md)
  - [Server simulation for Minecraft 1.2.5](reference/server-simulation/minecraft-1.2.5.md)
- [Babric and Ornithe comparison](reference/babric-vs-ornithe.md): Babric/StationAPI versus Ornithe/Calamus gen2 server lockstep twins
- [StationAPI divergence causes](reference/stationapi-divergences.md): bisection of StationAPI lockstep divergences
- [Worldline command line](reference/cli.md): every `worldline` command and its exit codes
- [Knowledge Atlas](reference/atlas.md): search which situations have a proof and what is still open.
- [Forced states](reference/forced-states.md): the parts, stored values and direct calls that reach the branches no play
  leads to
- [Client simulation](reference/client-simulation.md): the client lockstep recorder, `client-script` and `client-trace`
  - [Client simulation formats](reference/client-simulation/formats.md)
  - [Client simulation evidence](reference/client-simulation/evidence.md)
  - [Client simulation coverage](reference/client-simulation/coverage.md)
  - [Client simulation in a real window](reference/client-simulation/window.md)
  - [Client simulation connect mode](reference/client-simulation/connect.md)
  - [Client simulation loader variants](reference/client-simulation/variants.md)
  - [Client simulation for Minecraft 1.2.5](reference/client-simulation/minecraft-1.2.5.md)
  - [Client simulation seams](reference/client-simulation/seams.md)
- [Worldgen](reference/worldgen.md): the terrain recorder, `terrain-trace 1`
- [Saves](reference/saves.md): the save-format recorder, `saves-digest 1` and `saves-schema 1`
- [Mod scan](reference/mod-scan.md): `modscan-report 1`, `mod-inventory 1` and `mod-conflicts 1`
- [Doctor](reference/pack-doctor.md): `worldline doctor` commands, checks, the optimization lab, and the report, manifest and heal formats
- [Cross-era bridge evidence](reference/cross-era-bridge.md): a 1.2.5 mod on Beta 1.7.3 through the lazuli-loader bridge, compared with its native era
- [Minecraft 1.2.5 mod variants](reference/mods-1.2.5.md): Forge 3.3.8.152 loader-neutral and 1.2.5 server mod variants
- [Mod tiers](reference/mod-tiers.md): verified, surface-covered and unverified, the machine behaviour a verified mod covers, and name-free counts
- [Probe mods](reference/probe-mods.md): first-party ModLoader and StationAPI probe mods and loader descriptors
- [Rendering](reference/rendering.md): the render recorder, `render-scene 1`, frame hashes and tolerance statistics
- [Wire](reference/wire.md): the wire-transcript recorder, `wire-trace` and the crossplay modes
- [Real-time](reference/realtime.md): wall-clock timing of the server and client, `realtime-bands 1` and the candidate check
- [StationAPI headless client](reference/stationapi-headless.md): windowless Mesa EGL client boot and inline resource and tag reloads

## Concepts

- [Architecture](concepts/architecture.md)
- [Twins](concepts/twins.md)
- [Recompile defects](concepts/recompile-defects.md)
- [Evidence policy](concepts/evidence-policy.md)
- [Mods](concepts/mods.md)

## Guides

- [Getting started](guides/getting-started.md): fresh clone to passing `verify-fast`, and every `local/` input
- [Running the oracle](guides/running-the-oracle.md)
- [Verifying changes quickly](guides/verifying-changes-quickly.md): verify-fast, the incremental gate and receipts
- [Diagnosing harness failures](guides/diagnosing-harness-failures.md): what each gate, lockstep and protocol failure prints, where its logs are, and how to rerun one case
- [Rendering frames on the oracle](guides/rendering-frames.md): render scenes on the official client, read render evidence and freeze a frame
- [Using Worldline for your mod](guides/use-it-for-your-mod.md): the Doctor and scenario scripts across ModLoader, Forge, StationAPI, and Ornithe
- [How Lazuli consumes the evidence](guides/lazuli.md)
- [Testing a mod with Playtest](guides/testing-a-mod.md)
- [Mods on their real loader](guides/loader-variants.md): run a real loader archive as a variant of the server recorder, freeze and verify it
- [How Playtest works](guides/playtest/overview/what-is-playtest.md): who it is for, specs and scenarios, from a test to a result
- [Playtest runtimes](guides/playtest/overview/runtimes.md)
- [Install Playtest](guides/playtest/getting-started/install.md)
- [Write your first test](guides/playtest/getting-started/first-spec.md)
- [Writing tests](guides/playtest/writing-tests/writing-tests.md)
- [Test in the game](guides/playtest/getting-started/first-game-run.md)
- [Your first scenario](guides/playtest/getting-started/first-scenario.md)
- [Using matchers](guides/playtest/learn/using-matchers.md): the matcher catalogue, `softly` and `because`
- [Game assertions](guides/playtest/learn/game-assertions.md): the player, inventories, regions, entities and `given`
- [Machines: slots, tanks and energy](guides/playtest/learn/machines.md): slot roles, machine maps, tanks, energy and adapters
- [Waiting for the game](guides/playtest/learn/ticking-the-game.md): ticks, time-aware assertions and sequences
- [State machines and model testing](guides/playtest/learn/state-machines.md): models, generated action sequences and shrinking
- [Snapshots and vanilla](guides/playtest/learn/snapshots-and-vanilla.md): saved values, updating them and `toMatchVanilla`
- [Testing in practice](guides/playtest/learn/testing-in-practice.md): what to test, test shape, bug fixes test-first and a worked example
- [Debugging failing tests](guides/playtest/learn/debugging-tests.md): reading a failure, running one test, usual causes and tools
- [Writing tests with AI](guides/playtest/learn/writing-tests-with-ai.md): context, prompts, reviewing and common mistakes
- [Setup and teardown](guides/playtest/learn/setup-and-teardown.md): hooks by scope, their order and saving evidence on failure
- [Worlds and fixtures](guides/playtest/learn/worlds-and-fixtures.md): seeds, structure and code fixtures, named and group fixtures
- [Rotations and sealed areas](guides/playtest/learn/rotations-and-sealed-areas.md): four rotations, `--verify` across seeds and sealed fixtures
- [Environments and batches](guides/playtest/learn/environments-and-batches.md): named world conditions and tests that share a world
- [World actions](guides/playtest/learn/world-actions.md): use blocks, redstone, breaking with tools, forced ticks and spawning
- [Client input](guides/playtest/learn/client-input.md): keys, typing, cursor, scroll, screens and buttons
- [Servers and players](guides/playtest/learn/servers-and-players.md): a first server test and where the server guides are
- [Test on a server](guides/playtest/servers/overview.md): singleplayer or the dedicated server, and what the server and each client see
- [Players and slots](guides/playtest/servers/players-and-slots.md): joining, `max-players`, refused logins and reconnecting
- [Admin commands](guides/playtest/servers/admin-commands.md): kick, ban, op, the whitelist and `runCommand`
- [Chat and console](guides/playtest/servers/chat-and-console.md): player chat, `say` and `tell`, reading the server console
- [Saves and restarts](guides/playtest/servers/saves-and-restarts.md): `save-all`, `save-off`, `reopen`, stop and start
- [Server properties](guides/playtest/servers/server-properties.md): the `server.properties` keys Beta 1.7.3 reads and how to set them
- [Test context](guides/playtest/authoring/test-context.md): everything `ctx` gives a game test
- [Custom matchers](guides/playtest/authoring/custom-matchers.md): `@Matcher` methods and failure messages that read well
- [Extensions](guides/playtest/authoring/extensions.md): context extensions, packaging with ServiceLoader and publishing for addons
- [Declarative checks](guides/playtest/authoring/declarative-checks.md): block, metadata and slot checks in TOML or a scenario
- [Required and optional tests](guides/playtest/authoring/required-and-optional.md): `optional()`, k of n seeds and the exit code
- [Configure Playtest](guides/playtest/configuration/configure-playtest.md): `playtest.toml` recipes, from the minimal file to modpacks
- [Playtest user config](guides/playtest/configuration/user-config.md): machine settings and which setting wins
- [Move to playtest.toml](guides/playtest/configuration/migrate.md): from `worldline-test.properties` and `worldline.toml`
- [Mods in Java specs](guides/playtest/testing-your-mod/java-specs.md)
- [Test a modpack](guides/playtest/testing-a-modpack/modpacks.md)
- [Maintain a modpack](guides/playtest/modpacks/maintain-a-modpack.md): pick mods, download them, budgets, updates and CI
- [Checks before the game starts](guides/playtest/modpacks/loader-preflight.md): the lazuli loader's preflight conflicts and their fixes
- [Case anatomy](guides/playtest/cases-and-fixtures/case-anatomy.md)
- [Freezing and verifying](guides/playtest/cases-and-fixtures/freezing-and-verifying.md)
- [Determinism hazards](guides/playtest/cases-and-fixtures/determinism.md): the calls the scan flags, allowing a safe one and the traps
- [Inputs](guides/playtest/scripts-and-inputs/scenario-inputs.md)
- [Driving a UI](guides/playtest/scripts-and-inputs/driving-a-ui.md)
- [Screenshots and visual regression](guides/playtest/screenshots-and-renders/renders.md)
- [Reading results](guides/playtest/reports/reading-results.md)
- [Sharing a report](guides/playtest/reports/sharing-a-report.md)
- [Running Playtest in CI](guides/playtest/ci/running-in-ci.md): any CI server, with or without Gradle, caching and strict runs
- [Playtest on GitHub Actions](guides/playtest/workflow/github-actions.md): the workflow, cached game files, reports and annotations
- [Playtest determinism contract](guides/playtest/workflow/determinism.md): what Playtest fixes, what breaks it and how a break is caught
- [Playtest common errors](guides/playtest/troubleshooting/common-errors.md)
- [Checking a mod or pack](guides/pack-doctor.md): Doctor checkups, private author reports, world healing and the optimization lab
- [Protocol determinism audit](guides/protocol-determinism.md)
- [Foreign UI contract](guides/foreign-ui.md): make a UI library's screens drivable from Playtest specs

## Archive

- Worldline 1.x: the previous documentation is kept unchanged in the git tag `docs-history-1.x`
  (`git show docs-history-1.x:docs/history/1.x/<page>`).
- [Removed in 2.0](history/1.x/REMOVED.md): stays in the tree because frozen evidence cites it.
