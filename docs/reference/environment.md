---
title: Environment variables
description: Every WORLDLINE_ environment variable the code reads, its default and its effect.
status: stable
since: 2.0
---

# Environment variables

This page lists every `WORLDLINE_` environment variable that tracked code reads, the value used when it is unset, and what it changes.
Variables with another prefix, such as `CLIENTSTEP_SCRIPT`, are not listed.

## Variables a person sets

| Variable | Default | Effect | Read by |
| --- | --- | --- | --- |
| `WORLDLINE_ARTIFACT_ROOT` | none | Folder whose `b1.7.3/minecraft.jar` and `b1.7.3/minecraft_server.jar` Playtest uses when no flag, JAR variable, `game_files` key or old profile names the JARs. Unset, it uses `.local/oracles/b1.7.3/` in the project. | `platform/projectconfig/src/main/java/worldline/projectconfig/GameFiles.java`; see [Gradle plugin](playtest/api-reference/gradle-plugin.md#official-jars) |
| `WORLDLINE_AWAIT_TELEMETRY_FILE` | none | File to which a JVM that loads `WorldlineSmokeAwait` appends one line of await telemetry when it exits. A failed write only prints `WORLDLINE_AWAIT_TELEMETRY_ERROR=`. | `playtest/await/src/main/java/worldline/test/WorldlineSmokeAwait.java` |
| `WORLDLINE_BUILD_WORKERS` | half the processors, 1 to 16 | Compile threads of the module build and the smoke runner build. The module build rejects a value outside 1 to 16; the smoke runner build clamps it to that range. | `gate/ModuleBuild.java`, `gate/SmokeRunnerBuild.java` |
| `WORLDLINE_CANDIDATE_BASE` | none | No effect. The only read is in a private method that no code calls; the method passes the value to `git cat-file -e` as a revision. | `oracles/protocol/` (the class that validates a smoke descriptor's contract) |
| `WORLDLINE_CANDIDATE_STARTUP_SECONDS` | `180` client connect, `120` real-time, `60` wire | Seconds a candidate server has to print `Done (`. Client `connect-candidate` accepts 180 to 3600; real-time and wire accept 60 to 3600. The wire oracle also adds the value to its run limit. | `oracles/client-simulation/runner/ClientstepConnectRun.java`, `oracles/realtime/runner/RealtimeHost.java`, `oracles/wire/proxy/WireServerHandle.java`; see [client simulation](client-simulation/connect.md#connect-mode), [real-time](realtime.md#verify-and-candidates), [wire](wire.md#stepped-protocol-14-server) |
| `WORLDLINE_CASE_DEPENDENCIES` | `use` | `use`, `record` or `off`; a recording lockstep verify rejects another value. `record` logs the classes each passing case loads and writes its source set to `dependencies.tsv`. `off` keys every case on every source. | `oracles/harness/CaseDependencies.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_CASE_FORCE` | none | `1` makes a lockstep ledger verify replay the cases that already hold a `PASS` under their current key. | `oracles/harness/CaseSuiteRun.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_CASE_ONLY` | `.*` | Regular expression that a case id must match in full. A client or server lockstep verify replays only those cases, and a value that selects none fails. A freeze refuses it or runs every case. | `oracles/harness/CaseSuiteRun.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_CASE_RETRIES` | `2` | How many times a lockstep ledger verify replays a failed case alone; 0 to 5. | `oracles/harness/CaseSuiteRun.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_CASE_STORE` | `off` | Store of the shared case cache and the fleet queue: `off` or empty for none, a `gs://` prefix reached through `gcloud storage`, or a directory resolved against the repository root. | `oracles/harness/CaseStore.java`; see [evidence](evidence.md#case-ledgers), [gate](gate.md#fleet) |
| `WORLDLINE_CHANGED_PLAN` | none | `1` makes `java gate/Gate.java --changed` print the oracles it selects and start none of them. | `gate/ChangedOracles.java`; see [verifying changes quickly](../guides/verifying-changes-quickly.md#commands) |
| `WORLDLINE_CLIENT_JAR` | none | Official client JAR. Playtest takes it after an explicit flag and before `game_files`; a relative path starts at the project folder. The distribution CLI's `runtime prepare` tries it first and requires the pinned SHA-256. | `platform/projectconfig/src/main/java/worldline/projectconfig/GameFiles.java`, `release/cli/src/worldline/release/WorldlineDistCli.java`; see [Gradle plugin](playtest/api-reference/gradle-plugin.md#official-jars) |
| `WORLDLINE_CONNECT_CANDIDATE` | none | Server executable that the Beta 1.7.3 client lockstep selector `connect-candidate:NAME` runs the official client against. The selector fails unless it names an executable file. | `oracles/client-simulation/runner/ClientstepRunner.java`; see [client simulation](client-simulation/connect.md#connect-mode) |
| `WORLDLINE_CONTROL_DIR` | `worldline/locks` under `%LOCALAPPDATA%` on Windows and under `$XDG_RUNTIME_DIR` elsewhere, or under the JVM temporary directory when that is unset | Directory of the host-wide gate locks (the verify slots, their queue and the runtime lock) and, in its `cache/` folder, of the gate's module, smoke runner and test caches. | `gate/Gate.java`; see [CI](ci.md#github-workflow-jobs) |
| `WORLDLINE_DIFF_TERRAIN` | none | Local full terrain trace of the Beta `m111` overworld seed. `test_frozen_terrain_column` checks its SHA-256 against the frozen digest and then diffs an edited copy; unset, the test is skipped. | `oracles/harness/replay/test_trace_diff.py` |
| `WORLDLINE_EVENTS` | `file` | `file`, `stdout` or `off`; another value fails. `file` appends a JSON line per case event to `.worldline/events/SUITE.jsonl`, `stdout` also prints it, `off` writes nothing. A fleet worker's commands default to `stdout`. | `oracles/harness/CaseEvents.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_EXTERNAL_JOBS` | `1`; `2` in the terrain oracle | Scenarios that `--external-conformance` and `--qualify protocol` run at once; 1 to 16. The terrain oracle reads it as the number of game JVMs at once and clamps it to 1 or 2. | `oracles/protocol/ExternalConformance.java`, `oracles/worldgen/runner/TerrainProcess.java`; see [external conformance](external-conformance.md), [worldgen](worldgen.md#commands) |
| `WORLDLINE_EXTERNAL_SERVER` | none | Server executable that `--external-conformance` starts in place of the official JAR; it must be an executable file. While it is set, the gate refuses its other commands, except `--changed` and the hook commands. | `oracles/protocol/ExternalConformance.java`; see [external conformance](external-conformance.md) |
| `WORLDLINE_EXTERNAL_TIMEOUT_SECONDS` | `120` | Cap in seconds on each scenario's own time budget in `--external-conformance`; 1 to 3600. `--qualify` does not apply it. | `oracles/protocol/ExternalConformance.java`; see [external conformance](external-conformance.md) |
| `WORLDLINE_FLEET_BATCH` | `4` | How many cases of one entry a `--fleet work` worker claims and runs at a time. Read as an integer, with no range check. | `oracles/harness/CaseFleetCommand.java`; see [gate](gate.md#fleet) |
| `WORLDLINE_FLEET_BRL_PER_USD` | `5.8` | Reais per US dollar. `--fleet vm-plan` and `vm-start` use it to print the cost bound in reais and to compare the bound with `WORLDLINE_FLEET_CAP_BRL`. | `oracles/harness/CaseFleetCloud.java` |
| `WORLDLINE_FLEET_CAP_BRL` | `5` | Highest cost bound in reais that `--fleet vm-start` accepts. Above it the command fails before it runs any step of its plan. | `oracles/harness/CaseFleetCloud.java`; see [gate](gate.md#fleet) |
| `WORLDLINE_FREEZE_FULL` | none | `1` makes a client or server lockstep freeze run every case on both twins twice. Unset, a case whose earlier 4/4 proof still holds is confirmed by one official run. | `oracles/harness/FreezeProof.java`; see [verifying changes quickly](../guides/verifying-changes-quickly.md#freezing-only-what-is-new) |
| `WORLDLINE_GAME_JAVA` | none | Read in place of `WORLDLINE_TWIN_JAVA` when that variable is unset or blank. | `oracles/harness/TwinJava.java`; see [game JDK](game-jdk.md) |
| `WORLDLINE_GAME_JDK` | none | JDK home whose `bin/java` the Playtest CLI takes when the `game_jdk` key is empty, instead of fetching Temurin 8; a folder with no `bin/java` fails. The path goes into a system property that no code reads. | `platform/cli/src/main/java/worldline/cli/RuntimeAcquisition.java` |
| `WORLDLINE_GATE_WAIT_SECONDS` | `7200` | Seconds a gate run waits for each of its locks (the worktree lock, a verify slot, the runtime lock) before it fails. Read as an integer, with no range check. | `gate/Gate.java` |
| `WORLDLINE_HOME` | none | Checkout or distribution folder. The CLI's `doctor` command runs the Doctor script under it and fails if there is none. The distribution CLI's `runtime prepare` looks under it for the client JAR and mapped classes. | `platform/cli/src/main/java/worldline/cli/DoctorCommand.java`, `release/cli/src/worldline/release/WorldlineDistCli.java`; see [Doctor](pack-doctor.md) |
| `WORLDLINE_JAVA8_HOME` | none | Java 8 home for the `m767-modloader-forge-testkit-provider` runner, which fails unless it names a directory. The runner passes it to the legacy client preparation and, as `worldline.legacy.java8Home`, to the test runs. | `oracles/protocol/runners/M767ModloaderForgePlaytestProviderCycle.java` |
| `WORLDLINE_JVM_DEFAULT_FLAGS` | `1` | `0` drops the harness's default JVM flags from the game and oracle JVMs it starts; a non-empty value other than `0` or `1` fails. The real-time oracle sets `0` for its runner. | `oracles/harness/JvmThroughput.java`; see [harness JVM flags](harness-jvm.md#default-flags) |
| `WORLDLINE_LEGACY_BASE_WORKSPACE` | `local/workspaces/b1.7.3` | Base workspace that the `m767-modloader-forge-testkit-provider` runner passes to the legacy client preparation as `BASE_WORKSPACE`. It must be a directory. | `oracles/protocol/runners/M767ModloaderForgePlaytestProviderCycle.java` |
| `WORLDLINE_LEGACY_LOADER_ARTIFACTS` | none | Directory that the `m767-modloader-forge-testkit-provider` runner passes to the legacy client preparation as `ARTIFACT_DIR`. The runner fails unless it names a directory. | `oracles/protocol/runners/M767ModloaderForgePlaytestProviderCycle.java` |
| `WORLDLINE_LOCKSTEP_CASE` | none | Name of one case. A server lockstep `verify-VARIANT` runs only it and checks it only in fast mode; `baseline-ID` compares only it. A name that matches no case fails, and a variant freeze refuses it. | `oracles/server-simulation/ServerLockstepVariants.java`; see [server simulation](server-simulation/variants.md#mod-variants) |
| `WORLDLINE_LOCKSTEP_COLLECT` | none | Needs `WORLDLINE_LOCKSTEP_CASE`, and fast mode refuses it. `1` makes the twin of a Knot variant print each unlisted hazard as `LOCKSTEP_AGENT_UNLISTED` and go on instead of stopping. | `oracles/server-simulation/ServerLockstepKnot.java`; see [server simulation](server-simulation/variants.md#stationapi-server-knot) |
| `WORLDLINE_LOCKSTEP_COVERAGE` | none | `1` runs the first process of one server lockstep twin under the JaCoCo agent from `local/jacoco/` and writes coverage reports. Fast mode is refused with it. | `oracles/server-simulation/ServerLockstepCoverage.java`; see [server simulation](server-simulation/coverage.md#coverage) |
| `WORLDLINE_LOCKSTEP_COVERAGE_TWIN` | `official` | `mapped` makes a vanilla coverage run measure the mapped twin. Any other value measures the official twin. | `oracles/server-simulation/ServerLockstepCoverage.java`; see [server simulation](server-simulation/coverage.md#coverage) |
| `WORLDLINE_LOCKSTEP_DESCRIPTORS` | none | Directory, resolved against the repository root, that a server lockstep variant also searches for the `ID.properties` descriptor of a loader, library or mod. | `oracles/server-simulation/ServerLockstepLocalFiles.java`; see [server simulation](server-simulation/variants.md#local-only-third-party-mod-variants) |
| `WORLDLINE_LOCKSTEP_DUMP` | none | Directory into which a Beta 1.7.3 server lockstep twin writes each setup chunk as `CX.CZ.bin`: the block ids followed by the metadata. The trace does not change. | `oracles/server-simulation/common/LockstepObserver.java`; see [server simulation](server-simulation/formats.md#trace-format-lockstep-trace-1) |
| `WORLDLINE_LOCKSTEP_EVIDENCE_ROOT` | none | Directory, resolved against the repository root, from which a variant's PIN is read as `GAME/VARIANT/server-simulation/PIN`, instead of from `evidence/` or `local/evidence/`. The Doctor sets it for its trial runs. | `oracles/server-simulation/ServerLockstepLocalFiles.java`; see [server simulation](server-simulation/variants.md#local-only-third-party-mod-variants) |
| `WORLDLINE_LOCKSTEP_GAME` | `b1.7.3` | Game of the server lockstep when `--game` is not given: `b1.7.3` or `1.2.5`. | `oracles/server-simulation/ServerLockstep.java`; see [server simulation](server-simulation.md) |
| `WORLDLINE_LOCKSTEP_MOD_IDS` | none | Ids that the `modgen-VARIANT-SEED` selector adds to its generated script, written as `blocks=A,B;items=C;entities=D`. A group with another name is skipped. | `oracles/server-simulation/ServerLockstepScripts.java`; see [server simulation](server-simulation/variants.md#local-only-third-party-mod-variants) |
| `WORLDLINE_LOCKSTEP_MOD_REGISTRY` | none | File, resolved against the repository root, with `r` registry lines. `modgen-VARIANT-SEED` takes from it the block, item and entity ids of the variant's mods that are registered exactly once. | `oracles/server-simulation/ServerLockstepScripts.java`; see [server simulation](server-simulation/variants.md#local-only-third-party-mod-variants) |
| `WORLDLINE_LOCKSTEP_PARALLEL` | half of `WORLDLINE_SLOTS`, at most 4 | Evidence scripts that a server or client lockstep `verify`, `freeze` or coverage run starts at once; 1 to 4. Each game JVM still waits for a slot. | `oracles/harness/GameSlots.java`; see [server simulation](server-simulation.md) |
| `WORLDLINE_LOCKSTEP_PROCESSES` | `2` | Twin JVMs of one server lockstep case that run at once; 1 to 4. | `oracles/server-simulation/ServerLockstep.java`; see [server simulation](server-simulation.md) |
| `WORLDLINE_LOCKSTEP_SCRIPT` | none | Script, resolved against the repository root, that `--server-lockstep run` plays. `run` fails without it. | `oracles/server-simulation/ServerLockstep.java`; see [server simulation](server-simulation.md) |
| `WORLDLINE_LOCKSTEP_SCRIPT_OUT` | none | File, resolved against the repository root, that `modgen-VARIANT-SEED` writes its script to. Unset, the script goes to the lockstep output folder under `.worldline/lockstep/`. | `oracles/server-simulation/ServerLockstepScripts.java`; see [server simulation](server-simulation/variants.md#local-only-third-party-mod-variants) |
| `WORLDLINE_LOCKSTEP_TIMEOUT_SECONDS` | `14400` | Time limit in seconds of one whole client lockstep run; 60 to 172800. | `oracles/client-simulation/ClientLockstep.java` |
| `WORLDLINE_MAPPED_CLASSES` | none | Mapped Beta 1.7.3 client classes folder that the distribution CLI's `runtime prepare` tries first. It is used only if it holds `net/minecraft/src/AxisAlignedBB.class`. | `release/cli/src/worldline/release/WorldlineDistCli.java` |
| `WORLDLINE_PREREQUISITES` | none | `skip` turns the gate's `prerequisites` step off. | `gate/Prerequisites.java`; see [gate](gate.md#default-gate-steps) |
| `WORLDLINE_PSI_MAX` | `40` | Linux CPU pressure (PSI `some avg10`, percent) above which a free game JVM slot is held back, for at most 10 minutes; 0 to 100, and `0` turns the check off. The system property `worldline.psi.max` wins. | `oracles/harness/GameSlots.java`; see [gate](gate.md#game-jvm-slots) |
| `WORLDLINE_QUALIFY_CHANGED_PLAN` | none | `1` makes `--qualify-changed` print its plan and run nothing. | `gate/pins/ChangedDomains.java`; see [gate](gate.md) |
| `WORLDLINE_QUALIFY_COMPILE_ONLY` | none | `1` makes `--qualify protocol` and `--external-conformance` compile and link the selected scenarios and run none. `--qualify` then writes no ledger line and no receipt. | `oracles/protocol/ProtocolQualify.java`, `oracles/protocol/ExternalConformance.java` |
| `WORLDLINE_QUALIFY_FORCE` | none | `1` makes `--qualify protocol` replay the rows that already pass under their current key. | `oracles/protocol/ProtocolQualify.java`; see [evidence](evidence.md#protocol-ledger) |
| `WORLDLINE_QUALIFY_ONLY` | `.*` | Regular expression that a scenario id must match in full for `--qualify protocol` to replay its row. A value that selects no row fails. | `oracles/protocol/ProtocolQualify.java`; see [evidence](evidence.md#protocol-ledger) |
| `WORLDLINE_QUALIFY_RETRIES` | `2` | How many times `--qualify protocol` replays a failed row alone; 0 to 5. | `oracles/protocol/ProtocolQualify.java`; see [evidence](evidence.md#protocol-ledger) |
| `WORLDLINE_RENDER_COVERAGE` | none | `append` makes `RenderOracle.java coverage-official` keep the execution data and dumped classes of earlier runs. Unset, it clears them first. | `oracles/rendering/runner/RenderOfficialCoverage.java`; see [mod surface](mod-surface-b1.7.3.md#usage) |
| `WORLDLINE_RUN_ID` | start time in milliseconds and process id of the JVM | Value of the `run` member in every case event. Set one value for several commands to mark their events as one round; an empty value counts as unset. | `oracles/harness/CaseEvents.java`; see [diagnosing harness failures](../guides/diagnosing-harness-failures.md#flaky-cases) |
| `WORLDLINE_SAVES_COVERAGE_TWIN` | mapped twin | Twin that `SavesOracle.java coverage` measures: `official` for the official server JAR alone, `both` for the mapped twin and then the official JAR. Any other value measures the mapped twin alone. | `oracles/saves/inspector/SavesCoverage.java`; see [saves](saves.md) |
| `WORLDLINE_SAVES_JOBS` | `2` | Game JVMs of one save case that run at once. A value below 1 counts as 1 and a value above 2 counts as 2. | `oracles/saves/inspector/SavesRunner.java`; see [saves](saves.md) |
| `WORLDLINE_SERVER_JAR` | none | Official server JAR. Playtest takes it after an explicit flag and before `game_files`; a relative path starts at the project folder. | `platform/projectconfig/src/main/java/worldline/projectconfig/GameFiles.java`; see [Gradle plugin](playtest/api-reference/gradle-plugin.md#official-jars) |
| `WORLDLINE_SIDE_UNDER_TEST` | none | `1` lets the first attempt of a vanilla lockstep case run one twin alone, twice, against the frozen hash, when only that twin's inputs changed since the case last passed. | `oracles/harness/CaseSides.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_SLOTS` | `8` | Number of host-wide game JVM slots; 1 to 64. | `oracles/harness/GameSlots.java`; see [gate](gate.md#game-jvm-slots) |
| `WORLDLINE_SMOKE_CHILD_TIMEOUT_SECONDS` | `300` | Time limit in seconds of a child process that a smoke runner starts through `SmokeSupport.capture` without a limit of its own; 1 to 3600. | `oracles/protocol/SmokeSupport.java` |
| `WORLDLINE_SMOKE_EOF_BACKOFF_MILLIS` | `5000` | Pause in milliseconds before a smoke is tried again after an EOF failure; 0 to 60000. | `oracles/protocol/SmokeRetry.java` |
| `WORLDLINE_SOUND_RESOURCES` | `local/resources` | Sound resources folder for the client lockstep's real-window mode. Its files are copied into each run's `.minecraft/resources`, and it must hold a `newsound/` folder. | `oracles/client-simulation/runner/ClientstepWindowResources.java`; see [client simulation](client-simulation/window.md#launch) |
| `WORLDLINE_TERRAIN_ENTITIES` | none | `1` adds an `entities=` token to the chunk records of a 1.2.5 terrain trace, like the twin's `--observe-entities` argument. A terrain sensitivity run then compares with a fresh official run. | `oracles/worldgen/common/TerrainConfig.java`; see [sensitivity atlas](sensitivity-atlas.md#opt-in-observation-keys) |
| `WORLDLINE_TERRAIN_NOISE` | none | `1` adds a `noise=` token to the chunk records of a terrain trace: a digest of the density field the generator computes for the chunk. A terrain sensitivity run then compares with a fresh official run. | `oracles/worldgen/common/TerrainNoise.java`; see [sensitivity sweep](sensitivity-sweep.md#blind-spot-closures) |
| `WORLDLINE_TEST_CACHE` | `on` | `off`, in any letter case, makes the gate's `tests` step run every suite. Otherwise a suite with a stored pass for its fingerprint is not run again. `off` also analyses the JARs of the `unreachable-ledger` step again. | `gate/TestReceiptCache.java`, `census/unreachable/UnreachableFindingsCache.java` |
| `WORLDLINE_TEST_CACHE_RECHECK_PERCENT` | `0` | Share, in percent, of the suites with a stored pass that the `tests` step runs again anyway; 0 to 100. A hash of the seed, the suite and its fingerprint picks them. | `gate/TestReceiptCache.java` |
| `WORLDLINE_TEST_CACHE_RECHECK_SEED` | the current UTC date | Seed of the sample that `WORLDLINE_TEST_CACHE_RECHECK_PERCENT` takes. The same seed picks the same suites. | `gate/TestReceiptCache.java` |
| `WORLDLINE_TEST_TIMEOUT_SECONDS` | `180` | Time limit in seconds of one test suite JVM in the gate's `tests` step; 1 to 3600. | `gate/TestBuild.java` |
| `WORLDLINE_TEST_WORKERS` | `4` | Threads that compile test modules and run test suites in the gate's `tests` step; 1 to 16. | `gate/TestBuild.java` |
| `WORLDLINE_TWIN_JAVA` | none | JDK home or `java` executable for the game JVMs; the harness stays on JDK 21. Unset, the game runs on the harness JDK. Evidence is frozen on it only when it is the canonical game JDK. | `oracles/harness/TwinJava.java`; see [game JDK](game-jdk.md) |
| `WORLDLINE_VERIFY` | `full` | `fast` runs the official JAR once per case and compares it with the frozen hash, as `--fast` does. `full` runs both twins twice. Any other non-empty value fails. Freeze, seal, qualify and coverage commands refuse `fast`. | `oracles/harness/VerifyMode.java`; see [verifying changes quickly](../guides/verifying-changes-quickly.md) |
| `WORLDLINE_VERIFY_PROCESS_TIMEOUT_SECONDS` | `600` | Time limit in seconds of each check process the default gate starts: harness checks, packaging tools, the Doctor tests and `tokei`; 1 to 7200. | `oracles/harness/ProcessCapture.java` |
| `WORLDLINE_VERIFY_SLOTS` | half the processors, 1 to 4 | Number of host-wide slots for gate runs; 1 to 32. A default gate, `--runtime` or `--changed` run holds one `verify-slot-N.lock` of the control directory while it works. | `gate/Gate.java` |
| `WORLDLINE_WINDOW_SERIAL` | none | `1` makes the client lockstep's real-window mode run the two processes of a twin one after the other instead of at the same time. | `oracles/client-simulation/runner/ClientstepWindowTwins.java` |
| `WORLDLINE_WIRE_CLIENT_TIMEOUT_SECONDS` | `120` | Seconds the wire oracle waits for a client process to exit; 1 to 3600. `--client-timeout` and the system property `worldline.wire.client.timeout.seconds` take precedence. | `oracles/wire/proxy/WireClientTimeout.java`; see [wire](wire.md#two-way-crossplay-modes) |

## Variables the harness sets for its own processes

These variables are plumbing between harness processes, their self-tests and probes. A person does not set them for a normal run; each row says what sets it.

| Variable | Effect | Read by |
| --- | --- | --- |
| `WORLDLINE_CONTAINER_ISOLATED` | Must be `1` for `WORLDLINE_TRACKED_FILES` to be accepted. No tracked code sets it. | `oracles/protocol/SmokeTrackedFiles.java` |
| `WORLDLINE_DOCTOR_PROG` | Program name in the Doctor's usage and error text. The CLI's `doctor` command sets it to `worldline doctor`, which is also the value used when it is unset. | `loaders/packdoctor/pack_doctor.py` |
| `WORLDLINE_GATE_CONTROL` | The gate's control directory, set by the gate for the tools and the verification process it starts. Their module, smoke runner and test caches go under its `cache/` folder; unset, under `.worldline/cache/`. | `gate/ModuleBuild.java`, `gate/SmokeRunnerBuild.java`, `gate/TestBuild.java` |
| `WORLDLINE_GATE_INTERNAL` | `gate/FairLeaseCommand.java` sets `true` for the `Gate.java --internal` phase it starts while it holds the gate locks. The phase refuses to run without it. | `gate/Gate.java` |
| `WORLDLINE_HARNESS_CP` | Class path of the compiled gate and harness classes. The gate sets it for its verification process, which starts its check JVMs and self-test workers from it. | `gate/RepositoryVerify.java` |
| `WORLDLINE_MODSCAN_CLASSES` | Folder where ModScan compiles its tool classes, instead of `.worldline/modscan/classes`. `loaders/packdoctor/test_modscan_lock.py` points it at a temporary folder. | `census/mod-surface/modscan/ModScan.java` |
| `WORLDLINE_PRIVATE_DISPLAY` | The private X display of a real-window run. The window runner sets it for each game process, and the driver refuses to start unless `DISPLAY` equals it. | `oracles/client-simulation/driver/ClientstepWindowMain.java`; see [client simulation](client-simulation/window.md#private-display) |
| `WORLDLINE_PRODUCT_ROOT` | Compiled modules folder in place of `.worldline/build/classes`; `SmokeSupport`, `Run` and `Replay` refuse one outside `.worldline/`. With it set, `--qualify` builds no modules. Set by `protocol_candidate.py` and a CLI test. | `oracles/protocol/SmokeSupport.java` |
| `WORLDLINE_PROTOCOL_CAPTURE` | Capture run name set by `protocol_candidate.py`. It must match `replay-[a-z0-9_-]+` and needs `WORLDLINE_EXTERNAL_SERVER`. External conformance then works in `.worldline/external-conformance/NAME/` and keeps its logs. | `oracles/protocol/ProtocolCandidateRun.java`; see [external conformance](external-conformance.md#score-a-candidate-against-the-frozen-protocol-suites) |
| `WORLDLINE_PROTOCOL_CASE_DIR` | Build folder of one scenario of a capture run, set for that scenario's child process. `protocol_candidate.py`, started as the server, writes a launch record there and then runs the staged candidate. | `oracles/protocol/protocol_candidate.py`; see [external conformance](external-conformance.md#score-a-candidate-against-the-frozen-protocol-suites) |
| `WORLDLINE_RUNNER_CLASS_LOG` | Class-load log of the runner JVM. The gate and `ClientLockstep` set it under `WORLDLINE_CASE_DEPENDENCIES=record`. A passing case adds it to its own logs; without it no dependency set is recorded. | `oracles/harness/CaseRun.java`; see [evidence](evidence.md#case-ledgers) |
| `WORLDLINE_SENSITIVITY_CONTROL` | File with a control observation that an earlier run of the same case verified. It replaces the control run when its SHA-256 equals the expected hash. Set by `oracles/harness/sensitivity/run.py`. | `oracles/harness/SensitivityRun.java`; see [sensitivity sweep](sensitivity-sweep.md) |
| `WORLDLINE_SENSITIVITY_DIR` | Folder of one sensitivity run; it must lie under `.worldline/sensitivity` or `local/reports/sensitivity-atlas`. The `control` and `candidate` outputs go there. Set by the scripts in `oracles/harness/sensitivity/`. | `oracles/harness/SensitivityRun.java` |
| `WORLDLINE_SENSITIVITY_MUTANT` | Id of the mutation. The candidate run passes it to the lockstep agent as `sensitivity:ID`. Set by the scripts in `oracles/harness/sensitivity/`. | `oracles/harness/SensitivityRun.java` |
| `WORLDLINE_SENSITIVITY_SHA256` | Expected SHA-256 of the frozen observation: 64 lower-case hex digits, or the run fails. A control that does not hash to it ends the run. Set by `oracles/harness/sensitivity/run.py`. | `oracles/harness/SensitivityRun.java` |
| `WORLDLINE_SLOTS_DIR` | Folder of the game JVM slot locks, instead of `~/.cache/worldline/slots`. `GameSlotsTest` sets it for its workers, and `WireBudgetProbe` runs only when it is set and `WORLDLINE_SLOTS` is `2`. | `oracles/harness/GameSlots.java` |
| `WORLDLINE_TRACKED_FILES` | Manifest file that lists the tracked paths, read instead of `git ls-files`. It must lie under `.worldline/runtime-fabric/` and needs `WORLDLINE_CONTAINER_ISOLATED=1`. No tracked code sets it. | `oracles/protocol/SmokeTrackedFiles.java` |
| `WORLDLINE_VERIFY_EVIDENCE` | Folder that a fast server lockstep verify reads its evidence from, instead of the committed one; full mode refuses it. `VerifyFastCanary` sets it to a copy with one changed hash. | `oracles/harness/VerifyMode.java` |

## Variables a candidate program receives

`playtest run SCENARIO --candidate=CMD` starts `CMD` with these variables (`playtest/runner/src/main/java/worldline/testkit/ExternalCandidateExecutor.java`); see the [scenario API](playtest/api-reference/scenario-api.md#domainscenariorunner).
No tracked code reads them.

| Variable | Value |
| --- | --- |
| `WORLDLINE_SCENARIO_DOMAIN` | Id of the scenario's evidence domain, such as `server-simulation`. |
| `WORLDLINE_SCENARIO_FILE` | Absolute path of the scenario file. It is set only when the run has one. |
| `WORLDLINE_SCENARIO_FORMAT` | Target format of the compiled scenario, such as `client-script 1`. |
| `WORLDLINE_SCENARIO_INPUT` | Absolute path of the compiled scenario file. |
| `WORLDLINE_SCENARIO_NAME` | Name of the scenario. |
| `WORLDLINE_SCENARIO_OUTPUT` | Absolute path of `candidate.trace` in the work directory. The runner reads the candidate's trace from this file, or from its standard output when the file is absent. |
| `WORLDLINE_SCENARIO_VARIANT` | Id of the scenario's variant. |
| `WORLDLINE_SCENARIO_WORKDIR` | Absolute path of the run's work directory. |

## Set and never read

Tracked code sets these variables for a child process, and no tracked code reads them.

- `WORLDLINE_GATE_ACTIVE`: `gate/Gate.java` sets `true` for its verification process.
- `WORLDLINE_RUNTIME_LEASE`: `gate/Gate.java` and `gate/FairLeaseCommand.java`, each behind a flag that every caller passes as `false`.
- `WORLDLINE_RUNTIME_LEASE_STARTED`: `gate/FairLeaseCommand.java`, behind the same flag.
- `WORLDLINE_WIRE_GAME`: `oracles/wire/proxy/WireRunner.java`, for the wire client process.
- `WORLDLINE_WIRE_HOST`: `oracles/wire/proxy/WireRunner.java`, for the wire client process.
- `WORLDLINE_WIRE_PORT`: `oracles/wire/proxy/WireRunner.java`, for the wire client process.
- `WORLDLINE_WIRE_SEEDS`: `oracles/wire/proxy/WireServerHandle.java`, for a `--stepped-server` candidate.
- `WORLDLINE_WIRE_STATE_OUT`: `oracles/wire/proxy/WireRunner.java`, for the wire client process.
- `WORLDLINE_WIRE_USERNAME`: `oracles/wire/proxy/WireRunner.java`, for the wire client process.

The wire client process can be an external `--client` command; see [wire](wire.md#two-way-crossplay-modes).

## Names that are not variables

These `WORLDLINE_` names are whole string literals in the code and are not environment variables.

- `WORLDLINE_API_MISMATCH`: text that `oracles/protocol/runners/ModCycle.java` requires in the output of an API inspection.
- `WORLDLINE_DEBUG_`: the prefix of the rows that `oracles/protocol/runners/DebugCycle.java` reads.
- `WORLDLINE_FORGE_PROTO_PROBE_LOADED`: a log line that `oracles/protocol/protocol125/Protocol29Server.java` waits for.
- `WORLDLINE_PD_JARMOD_TAG`: the name of a field that `loaders/probes/packdoctor/ProbeJarBuilder.java` adds to a class.
- `WORLDLINE_STATIONAPI_PROBE_REGISTERED`: a log line that `loaders/probes/stationapi/SmokeStationApiProbe.java` waits for.
- `WORLDLINE_VERIFY_INSTALL`: a line that `platform/cli/src/main/java/worldline/cli/InstallVerifier.java` prints.

The gate step `env-reference` (`gate/EnvReferenceCheck.java`) fails when a `WORLDLINE_` name in the code has
no entry on this page, or an entry names nothing in the code.
