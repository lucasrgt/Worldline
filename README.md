# Worldline

Worldline runs the official Minecraft Beta 1.7.3 and 1.2.5 JARs without a window and freezes
what they do as evidence, so reimplementations and mods can verify against the original game.

## What it proves

A domain recorder runs each scripted world, player, network session, save or render scene in fresh
JVMs on the untouched official JAR and on a mapped RetroMCP or intermediary twin
([twins](docs/concepts/twins.md)). Dual-twin domains require four byte-identical outputs (`2` official,
`2` mapped/intermediary); `protocol` and `wire` run the official server twice (`twins=official`).

Each frozen entry has one `PIN` sealing the `evidence.sha256` hash, the SHA-256 of the official JARs
(plus loader, mod and config hashes for variants), `divergence=0`, and JaCoCo coverage floors
([evidence policy](docs/concepts/evidence-policy.md)). Together with loader and first-party probe
variants (`ModLoaderMP`, `Forge`, `StationAPI`, `Ornithe`),
[evidence/manifest.properties](evidence/manifest.properties) seals `30` entries (`20` Beta 1.7.3,
`10` Minecraft 1.2.5). Reimplementations such as [Lazuli](https://github.com/lucasrgt/lazuli-mc) and
mod tests replay the same scripts and compare against that record.

## Evidence domains

| Domain | What is recorded | Beta 1.7.3 | 1.2.5 |
| --- | --- | --- | --- |
| `server-simulation` | Dedicated server world, tick by tick | [59 frozen cases](evidence/b1.7.3/vanilla/server-simulation/receipts/freeze.properties) (`evidence/manifest.properties`; [PIN](evidence/b1.7.3/vanilla/server-simulation/PIN): `44`-case coverage `2665/3288` methods) | [31 cases](evidence/1.2.5/vanilla/server-simulation/PIN) (`4490/5587` methods, `12537/14728` reachable simulation branches) |
| `client-simulation` | Client tick, movement, physics and events | [controlled-client-tick, 45 headless scripts, 12 real-window cases, 17 connect scripts](evidence/b1.7.3/vanilla/client-simulation/PIN) (`75` cases in `evidence/manifest.properties`) | [26 headless and 6 connect cases](evidence/1.2.5/vanilla/client-simulation/PIN) (`32` cases) |
| `protocol` | Server scenarios checked against client receipts | [577 frozen scenarios](evidence/b1.7.3/vanilla/protocol/PIN) (`481/577` replayable; `461/481` pass in [receipt](evidence/b1.7.3/vanilla/protocol/receipt.properties)) | [33 Protocol 29 scenarios](evidence/1.2.5/vanilla/protocol/PIN) (`33/33` pass in [receipt](evidence/1.2.5/vanilla/protocol/receipt.properties), `temurin-1.8.0_514-b01`) |
| `wire` | Full packet transcripts of client and server sessions | [Protocol 14 base and rare single/two-client sessions](evidence/b1.7.3/vanilla/wire/PIN) (`64/71` dirs, `64/64` reachable) | [Protocol 29 base and rare single/two-client sessions](evidence/1.2.5/vanilla/wire/PIN) (`78/85` dirs, `78/78` reachable) |
| `lighting` | Stored sky and block light between queued updates | [1 mid-update case](evidence/b1.7.3/vanilla/lighting/PIN) | none |
| `worldgen` | Chunk generation, population and lighting | [61 terrain traces](evidence/b1.7.3/vanilla/worldgen/PIN) (`1400/1427` reachable branches) | [67 terrain traces](evidence/1.2.5/vanilla/worldgen/PIN) (`3802/4095` reachable branches) |
| `saves` | Region/Anvil files, level and player data, NBT schemas | [22 save cases, 26 schemas](evidence/b1.7.3/vanilla/saves/PIN) (`tools/harness/saves/evidence/`) | [23 save cases, 33 schemas](evidence/1.2.5/vanilla/saves/PIN) (`evidence/1.2.5/vanilla/saves/`) |
| `rendering` | Headless client frame pixels and `options.txt` round-trip | [recorded, not pinned](docs/reference/rendering.md) (`202` scenes, `1338` frames) | none |

See [evidence domains](docs/reference/domains.md) and [status](docs/STATUS.md) for coverage, mod
variants (`modloadermp`, `forge-1.0.6`, `forge-1.2.5`, `stationapi`, `ornithe`, `+probe`), and open items.

## Run `verify-fast` in five minutes

1. Check the repository without game JARs (needs JDK 21 and `tokei` on `PATH`):

```text
java -Xmx1g tools/contracts/Contracts.java check
java -Xmx1g tools/harness/Gate.java
java tools/harness/Gate.java install-hooks
```

2. Supply official JARs, toolchain checkouts, mappings and loader archives in gitignored `local/`,
then verify runtime descriptors (full `local/` inventory in
[getting started](docs/guides/getting-started.md)):

```text
java tools/artifacts/Acquire.java b1.7.3 all
java tools/artifacts/Acquire.java 1.2.5 all
java tools/toolchains/Bootstrap.java workspace
java -Xmx1g tools/harness/Gate.java --runtime
```

3. Run `verify-fast` (official JAR once per case against frozen SHA-256 hashes, preceded by a
fail-closed canary; see [verifying changes quickly](docs/guides/verifying-changes-quickly.md)):

```text
WORLDLINE_LOCKSTEP_PARALLEL=2 WORLDLINE_EXTERNAL_JOBS=2 \
  java -Xmx1g tools/harness/Gate.java --changed
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_CASE=world-only \
  java -Xmx1g tools/harness/Gate.java --server-lockstep verify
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
