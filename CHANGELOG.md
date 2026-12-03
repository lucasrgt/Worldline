# Changelog

## 2.0.0

Worldline 2.0 is a deterministic evidence oracle for Minecraft Beta 1.7.3 and Minecraft 1.2.5. It
runs the untouched official client and dedicated-server JARs without a window and freezes
reproducible outputs as evidence.

### Evidence

- **Manifest and layout:** Evidence is grouped under `evidence/<game>/<variant>/<domain>/` with
  one SHA-256 `PIN` per entry ([evidence format](docs/reference/evidence.md)).
  [evidence/manifest.properties](evidence/manifest.properties) seals `30` entries: `20` for
  Beta 1.7.3 and `10` for Minecraft 1.2.5.
- **Eight domains** ([domains](docs/reference/domains.md)):
  - `server-simulation`: `59` Beta 1.7.3 cases (`evidence/manifest.properties`,
    `receipts/freeze.properties`; `PIN` records `2665/3288` official methods across `44` runs) and
    `31` Minecraft 1.2.5 cases (`4490/5587` official methods; `-XX:hashCode=2`).
  - `client-simulation`: `75` Beta 1.7.3 manifest entries (`controlled-client-tick`, `45` headless
    scripts, `12` real-window cases with OpenAL Soft wave capture and sound manifest, `17` connect-mode
    multiplayer scripts) and `32` Minecraft 1.2.5 cases (`26` headless, `6` connect-mode).
  - `protocol`: `577` Beta 1.7.3 Protocol 14 scenarios (`481` replayable; `461/481` pass in
    [receipt.properties](evidence/b1.7.3/vanilla/protocol/receipt.properties)) and `33` mod-scoped
    Minecraft 1.2.5 Protocol 29 scenarios (`33/33` pass on canonical `temurin-1.8.0_514-b01` in
    [receipt.properties](evidence/1.2.5/vanilla/protocol/receipt.properties)).
  - `wire`: Protocol 14 (`64/71` dirs, `64/64` reachable) and Protocol 29 (`78/85` dirs, `78/78`
    reachable) single-client and two-client session transcripts, plus crossplay and wire-barrier models.
  - `lighting`: `1` Beta 1.7.3 mid-update server lighting pair
    ([PIN](evidence/b1.7.3/vanilla/lighting/PIN)).
  - `worldgen`: `61` Beta 1.7.3 terrain traces (`1400/1427` reachable mapped branches in
    [PIN](evidence/b1.7.3/vanilla/worldgen/PIN)) and `67` Minecraft 1.2.5 terrain traces
    (`3802/4095` reachable mapped branches in [PIN](evidence/1.2.5/vanilla/worldgen/PIN)).
  - `saves`: `22` Beta 1.7.3 McRegion cases with `26` NBT schemas (`tools/harness/saves/evidence/`)
    and `23` Minecraft 1.2.5 Anvil/McRegion-upgrade cases with `33` NBT schemas
    (`evidence/1.2.5/vanilla/saves/`).
  - `rendering`: `202` Beta 1.7.3 render scenes (`1338` frames), region statistics, light/sky visual
    criteria, and `options.txt` round-trip (`docs/reference/rendering.md`, unpinned).
- **Loaders, probes and variants:** ModLoaderMP (`modloadermp`, `modloadermp+probe` server and
  client), Forge `1.0.6` client (`forge-1.0.6`), StationAPI (`stationapi`, `stationapi+probe` server
  and client with headless Mesa EGL boot), Ornithe / Fabric Loader `0.19.3` + Calamus gen2
  (`ornithe` and `ornithe+probe` on Beta 1.7.3 server/client and Minecraft 1.2.5 server/client),
  and Forge `3.3.8.152` server (`forge-1.2.5`). First-party probe mods live under `mods/probes/`;
  third-party archives, descriptors, configs and reports stay strictly inside ignored `local/`
  ([using Worldline for your mod](docs/guides/use-it-for-your-mod.md)).
- **Censuses, audits and ledgers:** Mechanical unreachable-code ledger (`tools/harness/subsystems/unreachable.tsv`),
  cross-oracle consistency checks (`33` checks), cross-JDK matrix (`R1`-`R8`), float/double
  recompile defect audit, functional census (`1,310` applicable claims), subsystem census (`391`
  items), client run-loop (`221` b1.7.3 / `261` 1.2.5 rows) and server-main (`49` / `66` rows)
  censuses, entity/item census, Calamus gen2 era-delta correspondence, and community mod-surface
  gap ledgers. See the [docs index](docs/README.md).

### Toolchains and Tooling

- **Default gate and CI:** `java tools/harness/Gate.java` validates consumer contracts, `30` PIN
  hashes, front-mattered doc indexing (`DocsCheck`), `30` package owners (`responsibilities`),
  commit history (`CommitPolicy`), ratchets (`617` frozen smokes, `7` suppressions, `45` duplicated
  bodies), collection-swap checks, contract formats, `CrossCheck`, `UnreachableLedgerCheck`,
  Pack Doctor tests, module/adapter builds, TestKit release lock, and host tests.
- **Fast verification and execution control:** `Gate.java --changed` (`verify-fast` running the
  official JAR once per case after a fail-closed canary), incremental `FreezeProof` across `4/4`
  receipts, `--qualify-changed`, canonical Temurin 8 game JDK pin + `--reseal-jdk`, `ObservedHashes`,
  host-wide `GameSlots`, candidate server stepping (`WORLDLINE_CONNECT_CANDIDATE`,
  `WORLDLINE_WIRE_SEEDS`, `WORLDLINE_CANDIDATE_STARTUP_SECONDS`), and fault/sensitivity runner
  (`tools/harness/sensitivity/run.py`).
- **Patched decompiler and pinned mappings:** RetroMCP-Java `9ece383` with Fernflower NaN-bias and
  FP-reassociation patches (`tools/toolchains/fernflower-fp-{nan,assoc}.patch`), bootstrapped via
  `tools/toolchains/Bootstrap.java`, alongside SHA-256-pinned mapping descriptors under `mappings/`.
- **Cross-project contracts:** Schema-checked `.format` specs under `contracts/formats/`,
  `tools/contracts/Contracts.java check` (`5,338` census bindings and `119` neutral hooks), and a
  drift self-test (`11` rejected mutations).
- **Pack Doctor:** `tools/packdoctor/pack-doctor` (`check`, `--runtime`, `--baseline`,
  `report --author`, `diff`, `heal`, `integrity`, and `doctor.py` minimizer).
- **TestKit `0.3.1`:** Java 8 scenario API, `worldline-scenario 2` plain-text DSL, twin runner,
  external `--candidate` diffing (`worldline-diff 2`), Gradle plugin
  (`io.github.lucasrgt.worldline.test`), project extensions (`worldline/extensions/`), and worked
  examples in `testkit/examples/`.
- **Foreign UI:** Generic foreign UI test contract under `adapters/b173-client/contract-src/foreignui/testing/`,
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
