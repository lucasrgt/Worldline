# Changelog

## 2.0.0

Worldline 2.0 is a deterministic evidence oracle for Minecraft Beta 1.7.3 and Minecraft 1.2.5. It
runs the untouched official client and dedicated-server JARs without a window and freezes
reproducible outputs as evidence.

### Evidence

- **Manifest and layout:** Evidence is grouped under `evidence/<game>/<variant>/<domain>/` with
  one SHA-256 `PIN` per entry ([evidence format](docs/reference/evidence.md)).
  [evidence/manifest.properties](evidence/manifest.properties) seals <!-- worldline:value manifest.entries -->51<!-- /worldline:value --> entries: <!-- worldline:value manifest.b173.entries -->37<!-- /worldline:value --> for
  Beta 1.7.3 and <!-- worldline:value manifest.125.entries -->14<!-- /worldline:value --> for Minecraft 1.2.5.
- **Nine domains** ([domains](docs/reference/domains.md)):
  - `server-simulation`: <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> Beta 1.7.3 cases (`evidence/manifest.properties`,
    `receipts/seal.properties`; `PIN` records <!-- worldline:value cov.b173.server.all.raw_methods.compact -->2846/3288<!-- /worldline:value --> official methods across <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> runs) and
    <!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> Minecraft 1.2.5 cases (<!-- worldline:value cov.125.server.all.raw_methods.compact -->4491/5587<!-- /worldline:value --> official methods; `-XX:hashCode=2`).
  - `client-simulation`: <!-- worldline:value manifest.b173.vanilla.client-simulation.cases -->186<!-- /worldline:value --> Beta 1.7.3 manifest entries (`controlled-client-tick`, <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->136<!-- /worldline:value --> headless
    scripts, <!-- worldline:value manifest.b173.vanilla.client-simulation.window -->14<!-- /worldline:value --> window entries, <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->36<!-- /worldline:value --> connect-mode
    multiplayer scripts), <!-- worldline:value manifest.125.vanilla.client-simulation.cases -->35<!-- /worldline:value --> Minecraft 1.2.5 cases (<!-- worldline:value manifest.125.vanilla.client-simulation.headless -->28<!-- /worldline:value --> headless, <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->7<!-- /worldline:value --> connect-mode), plus `client-seams` in both versions.
  - `protocol`: <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> Beta 1.7.3 Protocol 14 scenarios (<!-- worldline:value protocol.b173.replayable -->577<!-- /worldline:value --> replayable; <!-- worldline:value protocol.b173.receipt.passed_of_replayed -->577/577<!-- /worldline:value --> pass in
    [receipt.properties](evidence/b1.7.3/vanilla/protocol/receipt.properties)), <!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> mod-scoped
    Minecraft 1.2.5 Protocol 29 scenarios (<!-- worldline:value protocol.125.receipt.passed_of_scenarios -->33/33<!-- /worldline:value --> pass on canonical <!-- worldline:value pin.125.vanilla.protocol.jdk -->temurin-1.8.0_514-b01<!-- /worldline:value --> in
    [receipt.properties](evidence/1.2.5/vanilla/protocol/receipt.properties)), and Forge `1.2.5` protocol scenarios ([PIN](evidence/1.2.5/forge-1.2.5/protocol/PIN)).
  - `wire`: Protocol 14 (<!-- worldline:value pin.b173.vanilla.wire.cov.packet-dirs -->64/71<!-- /worldline:value --> dirs, <!-- worldline:value pin.b173.vanilla.wire.cov.reachable-packet-dirs -->64/64<!-- /worldline:value --> reachable) and Protocol 29 (<!-- worldline:value pin.125.vanilla.wire.cov.packet-dirs -->78/85<!-- /worldline:value --> dirs, <!-- worldline:value pin.125.vanilla.wire.cov.reachable-packet-dirs -->78/78<!-- /worldline:value -->
    reachable) single-client, two-client and 16-client session transcripts, plus crossplay, wire-barrier models, and Beta 1.7.3 single-client lockstep replay.
  - `lighting`: <!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> Beta 1.7.3 server lighting cases
    ([PIN](evidence/b1.7.3/vanilla/lighting/PIN)).
  - `worldgen`: <!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> Beta 1.7.3 terrain traces (<!-- worldline:value cov.b173.worldgen.reach_branches.compact -->1400/1411<!-- /worldline:value --> reachable mapped branches in
    [PIN](evidence/b1.7.3/vanilla/worldgen/PIN)) and <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> Minecraft 1.2.5 terrain traces
    (<!-- worldline:value cov.125.worldgen.reach_branches.compact -->3802/4069<!-- /worldline:value --> reachable mapped branches in [PIN](evidence/1.2.5/vanilla/worldgen/PIN)).
  - `saves`: <!-- worldline:value saves.b173.cases -->28<!-- /worldline:value --> Beta 1.7.3 McRegion cases with <!-- worldline:value saves.b173.schemas -->36<!-- /worldline:value --> NBT schemas (`evidence/b1.7.3/vanilla/saves/`)
    and <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> Minecraft 1.2.5 Anvil/McRegion-upgrade cases with <!-- worldline:value saves.125.schemas -->57<!-- /worldline:value --> NBT schemas
    (`evidence/1.2.5/vanilla/saves/`).
  - `rendering`: <!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> Beta 1.7.3 render scenes (<!-- worldline:value render.b173.total_frames -->1,430<!-- /worldline:value --> frames), region statistics, light/sky/Vulkan visual
    criteria, and `options.txt` round-trip (`docs/reference/rendering.md`, unpinned).
  - `realtime`: 18 wall-clock properties of the Beta 1.7.3 server and client frozen as tolerance
    bands, each with an ablation that lands outside its band ([real-time](docs/reference/realtime.md)).
- **Loaders, probes and variants:** ModLoaderMP (`modloadermp`, `modloadermp+probe` server and
  client), Forge `1.0.6` client (`forge-1.0.6`), StationAPI (`stationapi`, `stationapi+probe` server
  and client with headless Mesa EGL boot), Ornithe / Fabric Loader `0.19.3` + Calamus gen2
  (`ornithe` and `ornithe+probe` on Beta 1.7.3 server/client and Minecraft 1.2.5 server/client),
  and Forge `3.3.8.152` server (`forge-1.2.5`). First-party probe mods live under `loaders/probes/`;
  third-party archives, descriptors, configs and reports stay strictly inside ignored `local/`
  ([using Worldline for your mod](docs/guides/use-it-for-your-mod.md)).
- **Censuses, audits and ledgers:** Mechanical unreachable-code ledger (`census/unreachable/unreachable.tsv`),
  cross-oracle consistency checks (`33` checks), cross-JDK matrix (`R1`-`R8`), float/double
  recompile defect audit, functional census (`1,310` applicable claims), subsystem census (`391`
  items), client run-loop (`221` b1.7.3 / `261` 1.2.5 rows) and server-main (`49` / `66` rows)
  censuses, entity/item census, Calamus gen2 era-delta correspondence, and community mod-surface
  gap ledgers. See the [docs index](docs/README.md).

### Toolchains and Tooling

- **Default gate and CI:** `java gate/Gate.java` validates consumer contracts, <!-- worldline:value manifest.entries -->51<!-- /worldline:value --> PIN
  hashes, front-mattered doc indexing (`DocsCheck`), synchronized doc values (`DocValues`), package owners (`responsibilities`),
  commit history (`CommitPolicy`), ratchets (`617` frozen smokes, `7` suppressions, `45` duplicated
  bodies), collection-swap checks, contract formats, `CrossCheck`, `UnreachableLedgerCheck`,
  Pack Doctor tests, module/adapter builds, TestKit release lock, and host tests.
- **Fast verification and execution control:** `Gate.java --changed` (`verify-fast` running the
  official JAR once per case after a fail-closed canary), incremental `FreezeProof` across `4/4`
  receipts, `--qualify-changed`, canonical Temurin 8 game JDK pin + `--reseal-jdk`, `ObservedHashes`,
  host-wide `GameSlots`, candidate server stepping (`WORLDLINE_CONNECT_CANDIDATE`,
  `WORLDLINE_WIRE_SEEDS`, `WORLDLINE_CANDIDATE_STARTUP_SECONDS`), and fault/sensitivity runner
  (`oracles/harness/sensitivity/run.py`).
- **Patched decompiler and pinned mappings:** RetroMCP-Java `9ece383` with Fernflower NaN-bias and
  FP-reassociation patches (`toolchains/fernflower-fp-{nan,assoc}.patch`), bootstrapped via
  `toolchains/Bootstrap.java`, alongside SHA-256-pinned mapping descriptors under `mappings/`.
- **Cross-project contracts:** Schema-checked `.format` specs under `contracts/formats/`,
  `contracts/tools/Contracts.java check` (`5,338` census bindings and `119` neutral hooks), and a
  drift self-test (`11` rejected mutations).
- **Pack Doctor:** `loaders/packdoctor/pack-doctor` (`check`, `--runtime`, `--baseline`,
  `report --author`, `diff`, `heal`, `integrity`, and `doctor.py` minimizer).
- **Playtest (formerly TestKit `0.3.1`):** Java 8 scenario API, `worldline-scenario 2` plain-text DSL,
  twin runner, external `--candidate` diffing (`worldline-diff 2`), Gradle plugin
  (`org.lazuria.playtest`), project extensions (`worldline/extensions/`), and worked examples in
  `playtest/examples/`.
- **Renamed in 2.0:** TestKit is now Playtest. The spec API moved from `worldline.test` to
  `org.lazuria.playtest` (`WorldlineSpec` is `PlaytestSpec`, `Worldline.*` is `Playtest.*`), the
  CLI command is `worldline playtest` (`worldline testkit` works for one release), output keys say
  `WORLDLINE_PLAYTEST_`, and the Gradle plugin is `org.lazuria.playtest` with a `playtest {}` block.
  The [rename map](docs/reference/playtest-rename-map.md) lists every name, alias and kept name.
- **Foreign UI:** Generic foreign UI test contract under `games/b1.7.3/adapters/client/contract-src/foreignui/testing/`,
  with Butter as reference consumer ([guide](docs/guides/foreign-ui.md)).
- **Release documentation:** Added [Getting started](docs/guides/getting-started.md) and
  [Using Worldline for your mod](docs/guides/use-it-for-your-mod.md); updated [README](README.md),
  [credits](docs/reference/credits.md), [domains](docs/reference/domains.md), and [status](docs/STATUS.md).

### Removed

- AeroModelLib, its TestKit contracts, semantic roles, and atlas subsystem.
- The BetaVault item-reference module (`modules/itemref`), which belongs to BetaVault.
- The 1.x pin, swarm, train, container executor, CAS/remote cache, Codebase Semantic Memory, and
  explorer machinery. Previous documentation stays in the git tag `docs-history-1.x`;
  [removed items](docs/history/1.x/REMOVED.md) remains in the tree because frozen evidence cites it.
