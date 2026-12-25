# Worldline

Worldline runs the official Minecraft Beta 1.7.3 and 1.2.5 JARs without a window and freezes
what they do as evidence, so reimplementations and mods can verify against the original game.

## What it proves

A domain recorder runs each scripted world, player, network session, save or render scene in fresh
JVMs on the untouched official JAR and on a mapped RetroMCP or intermediary twin
([twins](docs/concepts/twins.md)). Dual-twin domains require four byte-identical outputs (`2` official,
`2` mapped/intermediary); `protocol` and `wire` run the official server twice (`twins=official`).
`realtime` times the official JARs in wall-clock time and freezes tolerance bands instead of hashes.

Each frozen entry has one `PIN` sealing the `evidence.sha256` hash, the SHA-256 of the official JARs
(plus loader, mod and config hashes for variants), `divergence=0`, and JaCoCo coverage floors
([evidence policy](docs/concepts/evidence-policy.md)). Together with loader and first-party probe
variants (`ModLoaderMP`, `Forge`, `StationAPI`, `Ornithe`),
[evidence/manifest.properties](evidence/manifest.properties) seals <!-- worldline:value manifest.entries -->51<!-- /worldline:value --> entries (<!-- worldline:value manifest.b173.entries -->37<!-- /worldline:value --> Beta 1.7.3,
<!-- worldline:value manifest.125.entries -->14<!-- /worldline:value --> Minecraft 1.2.5). Reimplementations such as [Lazuli](https://github.com/lucasrgt/lazuli-mc) and
[mod tests](docs/guides/use-it-for-your-mod.md) replay the same scripts and compare against that record.

## Evidence domains

| Domain | What is recorded | Beta 1.7.3 | 1.2.5 |
| --- | --- | --- | --- |
| `server-simulation` | Dedicated server world, tick by tick | [<!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->112<!-- /worldline:value --> frozen cases](evidence/b1.7.3/vanilla/server-simulation/receipts/seal.properties) (`evidence/manifest.properties`; [PIN](evidence/b1.7.3/vanilla/server-simulation/PIN): <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->112<!-- /worldline:value -->-case coverage <!-- worldline:value cov.b173.server.all.raw_methods.compact -->2721/3288<!-- /worldline:value --> methods) | [<!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> cases](evidence/1.2.5/vanilla/server-simulation/PIN) (<!-- worldline:value cov.125.server.all.raw_methods.compact -->4491/5587<!-- /worldline:value --> methods, <!-- worldline:value cov.125.server.sim.reach_branches.compact -->12540/14522<!-- /worldline:value --> reachable simulation branches) |
| `client-simulation` | Client tick, movement, physics and events | [controlled-client-tick, <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->120<!-- /worldline:value --> headless scripts, <!-- worldline:value manifest.b173.vanilla.client-simulation.window -->14<!-- /worldline:value --> window entries, <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->36<!-- /worldline:value --> connect scripts](evidence/b1.7.3/vanilla/client-simulation/PIN) (<!-- worldline:value manifest.b173.vanilla.client-simulation.cases -->170<!-- /worldline:value --> cases in `evidence/manifest.properties`, plus `client-seams`) | [<!-- worldline:value manifest.125.vanilla.client-simulation.headless -->28<!-- /worldline:value --> headless and <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->7<!-- /worldline:value --> connect cases](evidence/1.2.5/vanilla/client-simulation/PIN) (<!-- worldline:value manifest.125.vanilla.client-simulation.cases -->35<!-- /worldline:value --> cases, plus `client-seams`) |
| `protocol` | Server scenarios checked against client receipts | [<!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> frozen scenarios](evidence/b1.7.3/vanilla/protocol/PIN) (<!-- worldline:value pin.b173.vanilla.protocol.cov.replayable -->577/577<!-- /worldline:value --> replayable; <!-- worldline:value protocol.b173.receipt.passed_of_replayed -->577/577<!-- /worldline:value --> pass in [receipt](evidence/b1.7.3/vanilla/protocol/receipt.properties)) | [<!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> Protocol 29 scenarios](evidence/1.2.5/vanilla/protocol/PIN) (<!-- worldline:value protocol.125.receipt.passed_of_scenarios -->33/33<!-- /worldline:value --> pass in [receipt](evidence/1.2.5/vanilla/protocol/receipt.properties), <!-- worldline:value pin.125.vanilla.protocol.jdk -->temurin-1.8.0_514-b01<!-- /worldline:value -->) |
| `wire` | Full packet transcripts of client and server sessions | [Protocol 14 base and rare single/two-client sessions](evidence/b1.7.3/vanilla/wire/PIN) (<!-- worldline:value pin.b173.vanilla.wire.cov.packet-dirs -->64/71<!-- /worldline:value --> dirs, <!-- worldline:value pin.b173.vanilla.wire.cov.reachable-packet-dirs -->64/64<!-- /worldline:value --> reachable; single-client lockstep replay) | [Protocol 29 base and rare single/two-client sessions](evidence/1.2.5/vanilla/wire/PIN) (<!-- worldline:value pin.125.vanilla.wire.cov.packet-dirs -->78/85<!-- /worldline:value --> dirs, <!-- worldline:value pin.125.vanilla.wire.cov.reachable-packet-dirs -->78/78<!-- /worldline:value --> reachable) |
| `lighting` | Stored sky and block light between queued updates | [<!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> lighting cases](evidence/b1.7.3/vanilla/lighting/PIN) | none |
| `worldgen` | Chunk generation, population and lighting | [<!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> terrain traces](evidence/b1.7.3/vanilla/worldgen/PIN) (<!-- worldline:value cov.b173.worldgen.reach_branches.compact -->1400/1411<!-- /worldline:value --> reachable branches) | [<!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> terrain traces](evidence/1.2.5/vanilla/worldgen/PIN) (<!-- worldline:value cov.125.worldgen.reach_branches.compact -->3802/4069<!-- /worldline:value --> reachable branches) |
| `saves` | Region/Anvil files, level and player data, NBT schemas | [<!-- worldline:value saves.b173.cases -->28<!-- /worldline:value --> save cases, <!-- worldline:value saves.b173.schemas -->36<!-- /worldline:value --> schemas](evidence/b1.7.3/vanilla/saves/PIN) (`evidence/b1.7.3/vanilla/saves/`) | [<!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> save cases, <!-- worldline:value saves.125.schemas -->57<!-- /worldline:value --> schemas](evidence/1.2.5/vanilla/saves/PIN) (`evidence/1.2.5/vanilla/saves/`) |
| `realtime` | Wall-clock timing of the server and client, frozen as tolerance bands | [18 properties](evidence/b1.7.3/vanilla/realtime/PIN) ([real-time](docs/reference/realtime.md)) | none |
| `rendering` | Headless client frame pixels and `options.txt` round-trip | [recorded, not pinned](docs/reference/rendering.md) (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> scenes, <!-- worldline:value render.b173.total_frames -->1,430<!-- /worldline:value --> frames) | none |

Frozen cases run <!-- worldline:value account.b173.server.tested_pct -->100.0%<!-- /worldline:value --> of the reachable branches of the Beta 1.7.3 server and <!-- worldline:value account.b173.client.tested_pct -->100.0%<!-- /worldline:value --> of the
client's game code. Every other branch is proved dead. The
[branch account](docs/reference/unreachable-code.md#branch-account-tested-dead-or-listed-beta-173) says how many
of them only a [forced state](docs/reference/forced-states.md) reaches. It also lists the bundled libraries, which have no tests of their own.

See [evidence domains](docs/reference/domains.md) and [status](docs/STATUS.md) for coverage, mod
variants (`modloadermp`, `forge-1.0.6`, `forge-1.2.5`, `stationapi`, `ornithe`, `+probe`), and open items.

## Run `verify-fast` in five minutes

1. Check the repository without game JARs (needs JDK 21, `python3` and `tokei` on `PATH`;
   `java gate/Prerequisites.java` lists what a machine still lacks):

```text
java -Xmx1g contracts/tools/Contracts.java check
java -Xmx1g gate/Gate.java
java gate/Gate.java install-hooks
```

2. Supply official JARs, toolchain checkouts, mappings and loader archives in gitignored `local/`,
then verify runtime descriptors (full `local/` inventory in
[getting started](docs/guides/getting-started.md)):

```text
java toolchains/acquire/Acquire.java b1.7.3 all
java toolchains/acquire/Acquire.java 1.2.5 all
java toolchains/Bootstrap.java workspace
java -Xmx1g gate/Gate.java --runtime
```

3. Run `verify-fast` (official JAR once per case against frozen SHA-256 hashes, preceded by a
fail-closed canary; see [verifying changes quickly](docs/guides/verifying-changes-quickly.md)):

```text
WORLDLINE_LOCKSTEP_PARALLEL=2 WORLDLINE_EXTERNAL_JOBS=2 \
  java -Xmx1g gate/Gate.java --changed
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_CASE=world-only \
  java -Xmx1g gate/Gate.java --server-lockstep verify
```

Mod and pack authors can start with [using Worldline for your mod](docs/guides/use-it-for-your-mod.md).
The [docs index](docs/README.md) lists every page, and [CHANGELOG](CHANGELOG.md) records the 2.0 release.

## Legal

Worldline never distributes Mojang JARs, assets, decompiled sources or third-party mod archives. It
commits only its own code, descriptors, hashes and records. See [LICENSE](LICENSE) and
[security](SECURITY.md).

## Credits and licenses

Worldline stands on many open projects: see [credits](docs/reference/credits.md) and
[third-party notices](THIRD_PARTY_NOTICES.md).
