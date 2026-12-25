---
title: Probe mods
description: First-party ModLoader, StationAPI and Ornithe probe mods for Beta 1.7.3: build recipes, verified hashes, loader and mod descriptors, and headless load checks.
status: stable
since: 2.0
---

# Probe mods

This page specifies Worldline's first-party Beta 1.7.3 probe mods, their
reproducible build recipes, the hash-pinned loader and mod descriptor catalog,
fail-closed local verification and the headless load-check results.

No official Mojang binaries, loader archives, compiled `.jar`/`.class` files,
assets, or decompiled sources are committed to this repository.

## 1. Probe Mod Matrix

Both probe families exercise the same seven deterministic mod integration
surfaces against official Minecraft Beta 1.7.3:

| Feature | ModLoader + ModLoaderMP (`loaders/probes/modloader/`) | StationAPI / Babric (`loaders/probes/stationapi/`) |
| --- | --- | --- |
| Entrypoint | `mod_WorldlineProbe extends BaseModMp` (default package, obfuscated b1.7.3) | `worldline.probe.stationapi.WorldlineProbeMod` + `WorldlineProbeServerListener` (`fabric.mod.json` id `worldline`) |
| Block (random + scheduled tick) | `WorldlineProbeBlock` (ID `210` via `@MLProp`, delay `10`, random tick enabled, advances metadata + pulses TE) | `ProbeBlock` (`worldline:probe_block`, delay `10`, `setTickRandomly(true)`, advances metadata + pulses BE) |
| Item (right-click use) | `WorldlineProbeItem` (shifted ID `12010` via `@MLProp`, increments damage, schedules probe block tick, emits `0xE6`) | `ProbeItem` (`worldline:probe_item`, increments damage, schedules probe block tick, emits `0xFE`) |
| TileEntity / BlockEntity (NBT + ticking) | `WorldlineProbeTileEntity` (`"WorldlineProbeTE"`, persists `probeTicks`, `pulseCount`, `probeTag`) | `ProbeBlockEntity` (`worldline:probe_block_entity`, persists `probeTicks`, `pulseCount`, `probeTag`) |
| Entity (seeded random walk) | `WorldlineProbeEntity` (entity ID `110`, seed `0x574C50524F424501L`, replays RNG from `walkSteps` in NBT) | `ProbeWalkerEntity` (`worldline:probe_walker`, seed `0x574C50524F424501L`, `@HasTrackingParameters(64, 5)`) |
| Worldgen hook | `BaseMod.GenerateSurface` single deterministic ore placement into stone at `(chunkX+7, 32+floorMod(chunkX*31+chunkZ*17,16), chunkZ+7)` | `WorldGenEvent.ChunkDecoration` identical deterministic single-block ore placement into `Block.STONE` |
| Recipe | Shaped recipe: cobblestone ring + redstone center -> `WorldlineProbeItem` | `CraftingRegistry.addShapedRecipe`: cobblestone ring + redstone center -> `worldline:probe_item` |
| Custom packet | `Packet230ModLoader` (`0xE6`, `packetType=1`) sent server -> client on `HandleLogin` and item right-click | `MessagePacket` (`0xFE`, `worldline:probe_event`) sent server -> client on `PlayerLoginEvent` and item right-click |
| Configuration | Fixed `loaders/probes/modloader/config/mod_WorldlineProbe.cfg` (`@MLProp` explicit IDs) | Namespaced IDs under `worldline:*` (`fabric.mod.json`) |

### Why ModLoaderMP ships distinct server and client probe JARs

Official Minecraft Beta 1.7.3 client (`minecraft-b1.7.3-client.jar`) and server
(`minecraft-b1.7.3-server.jar`) use distinct obfuscation tables (for example,
`Block` is `uu` on client vs `na` on server; `Packet` is `ki` vs `gt`;
`TileEntity` is `ow` vs `jh`). Consequently `loaders/probes/modloader/` builds two
side-specific JARs (`worldline-probe-modloader-server.jar` and
`worldline-probe-modloader-client.jar`) from `loaders/probes/modloader/server/`
and `loaders/probes/modloader/client/`, sharing the exact same fixed config file
`loaders/probes/modloader/config/mod_WorldlineProbe.cfg`.

### Historical Beta 1.7.3 ModLoaderMP archive note

Inspection with `javap` confirmed that MCArchive's `ModLoaderMP 1.7.3 v1.zip`
and `ModLoaderMP Server 1.7.3 v1.zip` reference an earlier Beta obfuscation
table (`ke`/`cy`/`td` on client, `mu`/`gq`/`dh` on server) and do not match
official Beta 1.7.3. Jamioflan's `ModLoaderMp 1.7.3 Unofficial v2` (client) and
`ModLoaderMp 1.7.3 Unofficial Server v2` (server) match official Beta 1.7.3
obfuscation (`ki`/`da`/`ti` and `na`/`gt`/`dj`) and are the pinned artifacts in
`loaders/artifacts/`.

## 2. Reproducible Build Recipes & Verified Hashes

All builds were executed on pinned **Eclipse Temurin JDK `21.0.13+9`** with
`DISPLAY` and `WAYLAND_DISPLAY` unset and memory capped (`-Xmx1g` /
`--max-workers=1`). Determinism is enforced via:

- Fixed bytecode target (`javac --release 8` for ModLoaderMP, Gradle
  `options.release = 17` for StationAPI, strict `-Xlint:all ... -Werror`).
- Sorted ZIP entry ordering (`TreeMap<String, byte[]>`).
- Fixed timezone-independent DOS local timestamp (`2020-01-01T00:00:00`) and
  `Deflater.DEFAULT_COMPRESSION`.
- Fixed `META-INF/MANIFEST.MF` with LF endings and no volatile timestamps.
- Clean build outputs written strictly under `.worldline/probes/` so no `.jar`
  or `.class` files enter the tracked source tree.

### Commands

```bash
export PATH="$HOME/.local/share/jdk/jdk-21.0.13+9/bin:$PATH"
export JAVA_HOME="$HOME/.local/share/jdk/jdk-21.0.13+9"
export GRADLE_OPTS="-Xmx1g"
unset DISPLAY WAYLAND_DISPLAY

# ModLoaderMP server + client probes (2 clean builds each, byte-compared)
java -Xmx512m loaders/probes/modloader/BuildModLoaderProbe.java \
  --side all --out .worldline/probes/build1 --verify-reproducible

# StationAPI universal probe (pinned Gradle 9.5.1 + Loom 1.17.20 + Babric 1.17.4)
java -Xmx512m loaders/probes/stationapi/BuildStationApiProbe.java \
  --out .worldline/probes/build1 --verify-reproducible

# Ornithe server probe (pinned official server JAR + Calamus gen2 + Fabric Loader 0.19.3 + Mixin)
java -Xmx1g loaders/probes/ornithe/BuildOrnitheProbe.java \
  --out .worldline/probes/build1 --verify-reproducible
```

### Verified Probe Build Hashes (Clean Rebuilds + Cross-Timezone)

Each probe JAR was built twice from clean staging directories under both
`TZ=UTC` and `TZ=America/Sao_Paulo` and proved byte-identical via `cmp` and
SHA-256:

| Probe JAR | Bytecode | Bytes | Build 1 & Build 2 SHA-256 (UTC & America/Sao_Paulo) |
| --- | --- | ---: | --- |
| `worldline-probe-modloader-server.jar` | Java 8 (52) | `6586` | `d45c274f4e00133c963e09587cbaa07defba9bfaf0d5e91a156bd4a45094154e` |
| `worldline-probe-modloader-client.jar` | Java 8 (52) | `6597` | `41a718f5427d77bdddf87647b7ac35780da096708be05f352ac3bf63719b0010` |
| `worldline-probe-stationapi-1.0.0.jar` | Java 17 (61) | `10720` | `811ac3579ab51306041a5888883bf5c817838ad39fce6502a60c17da6a46440a` |
| `worldline-probe-ornithe-1.0.0.jar` | Java 17 (61) | `14835` | `3a73ac00e76a1e26acf3d5f3b23b0902e304d2e8cdff71e2e66879501cc5ea53` |

## 3. Artifact Descriptor Schema & Catalog

Descriptors live under `loaders/artifacts/*.properties` and
`loaders/mods/*.properties`. Every descriptor requires the exact 9-key schema:

- `id` — stable artifact identifier
- `era` — Minecraft version era (`b1.7.3`)
- `loader` — loader family (`modloader`, `modloadermp`, `forge`, `stationapi`, `babric`, `fabric-loader`)
- `side` — `client`, `server`, `universal`, or `toolchain`
- `expected.bytes` — exact positive file length in bytes
- `expected.sha256` — 64-character lowercase hexadecimal SHA-256 digest
- `source.url` — canonical upstream HTTPS download URL or `build:<command>` recipe for first-party probes
- `license` — SPDX identifier or explicit attribution/ARR statement
- `redistributable` — `false` for all third-party loaders/mappings; `true` for Worldline first-party MIT probes

### Loader & Toolchain Descriptors (`loaders/artifacts/`)

| Descriptor | Loader | Side | Bytes | SHA-256 | Redistributable |
| --- | --- | --- | ---: | --- | --- |
| `modloader-b1.7.3.properties` | `modloader` | `client` | `74494` | `78bc1107a2ae78334d1086c7f372601c141b53345f23ce73931ef318df5cf83e` | `false` |
| `modloadermp-client-b1.7.3.properties` | `modloadermp` | `client` | `22323` | `69dc20ce6cb578e0101471ea9a4e270a45f7f771cc46fcbab993bef7e9da4e23` | `false` |
| `modloadermp-server-b1.7.3.properties` | `modloadermp` | `server` | `64437` | `238f220f994819d8ea6a6a9bc2f5dae2edf43169c9038aa59b728dade8b966e8` | `false` |
| `forge-1.0.6-client-b1.7.3.properties` | `forge` | `client` | `229589` | `6f69697a72ccc25ba0ac1dae34c391be67ba60395cdf32dca1170b5bb583e482` | `false` |
| `stationapi-2.0.0-alpha.6.5.properties` | `stationapi` | `universal` | `32652740` | `2f398b25df588026bc9a53d3fcca7e55a449e5aeda670023f3ccd6acab2a1978` | `false` |
| `babric-intermediary-b1.7.3.properties` | `babric` | `universal` | `44953` | `c042865157f4c6adb957b7b191b757419542d8cabbf5b1971125cc19d4566d15` | `false` |
| `babric-loom-extension-1.17.4.properties` | `babric` | `toolchain` | `18666` | `70b5602c088314c5dbe7839f5f3d882bbb2e20a31ca1bf685cee89445ba74b85` | `false` |
| `fabric-loader-0.19.3.properties` | `fabric-loader` | `universal` | `1976502` | `73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958` | `false` |
| `calamus-intermediary-gen2-b1.7.3.properties` | `ornithe` | `universal` | `60180` | `534b5afd5e53f1cfb9cdd40265eccd18915b959cbb4495271b6243553a9c3dd7` | `false` |
| `biny-b1.7.3-e1fe071.properties` | `babric` | `toolchain` | `78819` | `4994f0160fe15dbcaf6a72d4d3ff7ab0f746e716dffd3c05b6e23655542f033d` | `false` |

Additional resolved Gradle build tooling hashes verified in `~/.gradle/caches/`
and `local/toolchains/`:

- `gradle-9.5.1-bin.zip`: SHA-256 `bafc141b619ad6350fd975fc903156dd5c151998cc8b058e8c1044ab5f7b031f`
- `fabric-loom-1.17.20.jar`: `1411394` bytes, SHA-256 `3aa6f0f7107f8f63762b0a014214e9341b7e4a33c05769f3e8783e750d5eb167`

### First-Party Probe Descriptors (`loaders/mods/`)

| Descriptor | Loader | Side | Bytes | SHA-256 | Redistributable |
| --- | --- | --- | ---: | --- | --- |
| `worldline-probe-modloader-server.properties` | `modloadermp` | `server` | `6586` | `d45c274f4e00133c963e09587cbaa07defba9bfaf0d5e91a156bd4a45094154e` | `true` |
| `worldline-probe-modloader-client.properties` | `modloadermp` | `client` | `6597` | `41a718f5427d77bdddf87647b7ac35780da096708be05f352ac3bf63719b0010` | `true` |
| `worldline-probe-stationapi.properties` | `stationapi` | `universal` | `10720` | `811ac3579ab51306041a5888883bf5c817838ad39fce6502a60c17da6a46440a` | `true` |
| `worldline-probe-ornithe.properties` | `ornithe` | `server` | `14835` | `3a73ac00e76a1e26acf3d5f3b23b0902e304d2e8cdff71e2e66879501cc5ea53` | `true` |
| `worldline-probe-examplemod.properties` | `worldline` | `client` | `2852` | `5c145230d77fe6a1663923739f32487cfafc70d736a50faefe87155f49444cde` | `true` |
| `worldline-probe-forge-125-bridge.properties` | `forge` (1.2.5) | `server` | `6050` | `ad26dd3b098c3b8509527460ce44ee89512f0266cdb54ed05bf80ac80eab3ae4` | `true` |

## 4. Fail-Closed Verification (`VerifyArtifacts.java`)

Run from the repository root:

```bash
java loaders/probes/VerifyArtifacts.java
```

The verifier validates schema integrity for every `.properties` file under
`loaders/artifacts/` and `loaders/mods/` and checks that
`local/mods/<expected.sha256>/` contains exactly one regular file matching both
`expected.bytes` and `expected.sha256`. Any missing bucket, unexpected file
count, size mismatch, or SHA-256 mismatch exits with status `1` and prints the
artifact's `source.url`.

Verified results:

- Full local verification: `VERIFY_ARTIFACTS=PASS count=12 modsDir=.../local/mods`
- Missing bucket negative test: `FAIL id=modloader-b1.7.3 reason=missing-bucket ... source.url=...`, exit `1`
- Corrupt file negative test: `FAIL id=modloader-b1.7.3 reason=size-mismatch ... source.url=...`, exit `1`

## 5. Headless Load Smoke Checks

All load checks executed with `DISPLAY` and `WAYLAND_DISPLAY` unset and zero
GUI windows created.

### 5.1 ModLoaderMP Dedicated Server (`SmokeModLoaderProbe.java --side server`)

Unmodified Risugami `ModLoader` reflects on `java.lang.reflect.Field.modifiers`
during `ModLoader.init()`, which requires a Java 8 runtime (matching
`loaders/tools/LegacyLoaderWorkspace.java`). Using local Temurin JRE
`1.8.0_514-b01` under `local/toolchains/jre8/` against official
`minecraft-b1.7.3-server.jar` overlaid with
`ModLoaderMp-1.7.3-Unofficial-Server-v2.zip`:

- Loaded `worldline-probe-modloader-server.jar` from `mods/` and fixed IDs from `config/mod_WorldlineProbe.cfg`.
- Observed `ModLoaderMP Beta 1.6.6v4 Initialized`,
  `WORLDLINE_MODLOADER_PROBE_REGISTERED side=server version=worldline-probe-modloader-1.0.0 blockId=210 itemId=12010 entityId=110 packetId=0xE6 packetType=1 oreYBase=32`,
  and `Mod Loaded: mod_WorldlineProbe worldline-probe-modloader-1.0.0`.
- Generated full Overworld spawn region (`Preparing spawn area: 4%..97%`,
  exercising `GenerateSurface`), reached `Done (20837282007ns)!`, and exited
  cleanly with code `0` after `stop`.

### 5.2 ModLoaderMP Client (`SmokeModLoaderProbe.java --side client`)

Using Temurin JRE `1.8.0_514-b01` against official `minecraft-b1.7.3-client.jar`
overlaid with `ModLoader-B1.7.3.zip` + `ModLoaderMp-1.7.3-Unofficial-v2.zip`,
reusing Worldline's existing `games/b1.7.3/adapters/client/headless-src/` LWJGL stubs
(without modifying `adapters/`):

- Loaded `worldline-probe-modloader-client.jar` from `.minecraft/mods/` and fixed config from `.minecraft/config/mod_WorldlineProbe.cfg`.
- Observed `ModLoader Beta 1.7.3 Initializing...`,
  `ModLoaderMP Beta 1.7.3 unofficial Initialized`,
  `WORLDLINE_MODLOADER_PROBE_REGISTERED side=client version=worldline-probe-modloader-1.0.0 blockId=210 itemId=12010 entityId=110 packetId=0xE6 packetType=1 oreYBase=32`,
  and `Mod Loaded: mod_WorldlineProbe worldline-probe-modloader-1.0.0`.
- Verified `uu.m[210]` (`WorldlineProbeBlock`), `gm.c[12010]`
  (`WorldlineProbeItem`), and `ModLoaderMp.HandleAllPackets` dispatch of packet
  `0xE6`: `WORLDLINE_MODLOADER_PROBE_PACKET_RX side=client packetId=0xE6 type=1 modId=1700460544 ints=4 event=smoke count=1`.
- Exited cleanly with code `0` (`SMOKE_MODLOADER_CLIENT=PASS`).

### 5.3 StationAPI Dedicated Server (`SmokeStationApiProbe.java`)

Using JDK `21.0.13+9` (`-Xmx1g`, `--no-daemon`, `--max-workers=1`, server JVM
`-Xmx512m`) via Gradle `runServer` with `Fabric Loader 0.19.3`,
`StationAPI 2.0.0-alpha.6.5`, and `worldline 1.0.0`:

- Loaded 40 mods (`fabricloader 0.19.3`, `minecraft 1.0.0-beta.7.3`, `stationapi 2.0.0-alpha.6.5`, all 33 `station-*` modules, and `worldline 1.0.0`).
- Initialized both `stationapi:event_bus` (`WorldlineProbeMod`) and `stationapi:event_bus_server` (`WorldlineProbeServerListener`).
- Observed `152 recipes` (151 vanilla + 1 probe shaped recipe) and
  `WORLDLINE_STATIONAPI_PROBE_REGISTERED mod=worldline version=1.0.0 block=worldline:probe_block item=worldline:probe_item blockEntity=worldline:probe_block_entity entity=worldline:probe_walker message=worldline:probe_event packetId=0xFE oreYBase=32`.
- Generated Overworld spawn region (`Preparing spawn area: 12%..97%`,
  exercising `WorldGenEvent.ChunkDecoration`), reached `Done (9573571526ns)!`,
  saved chunks on `stop`, and exited cleanly with code `0` (`SMOKE_STATIONAPI_SERVER=PASS`).

### Scope Boundaries & StationAPI Headless Client

- Live multi-process TCP login between ModLoaderMP client and server is not
  automated; server and client loaders were verified independently in headless mode and `0xE6` client dispatch was exercised via
  `ModLoaderMp.HandleAllPackets`.
- StationAPI client headless boot (Fabric Loader `0.19.3`, StationAPI
  `2.0.0-alpha.6.5`, and `worldline 1.0.0`) runs windowlessly on Mesa EGL
  surfaceless llvmpipe with inline resource/tag reloads via
  `loaders/stationapi/headless/` (see [StationAPI headless](stationapi-headless.md)).
- Forge `1.0.6` client archive is hash-pinned and verified via
  `VerifyArtifacts.java`, while Forge runtime execution remains owned by
  `loaders/modloader-forge/adapter/`.

## 6. Where the probes are recorded

The probes run in the `modloadermp+probe`, `stationapi+probe` and `ornithe+probe`
`server-simulation` variants, and the StationAPI probe also drives
`m620-stationapi-testkit-driver` and `b173-stationapi-world-controls-cycle`. Each
variant PIN binds the probe JAR hash; the Forge 1.2.5 bridge probe runs in `forge-1.2.5+bridgeprobe` (1.2.5) and, through the lazuli-loader bridge, on Beta 1.7.3 ([cross-era bridge evidence](cross-era-bridge.md)); [status](../STATUS.md) says what each covers.

## examplemod

`loaders/probes/examplemod/` is the mod the Playtest docs call `examplemod`. It is a `B173Mod` for the
controlled b1.7.3 client (`--mod`), compiled against the local mapped classes:

| Key | Id | What it is |
| --- | --- | --- |
| `examplemod:ruby_block` | block `200` | A solid full block, hardness `5`, harvestable by hand or pickaxe; drops one `examplemod:ruby` |
| `examplemod:ruby` | item `2000` | A gem item |

Vanilla Beta 1.7.3 uses blocks up to `96` and items up to `359` (records `2256` and `2257`); the
ModLoader probe uses block `210`. The probe ships no textures: the block draws terrain tile `24`
and the item draws item icon column `7`, row `3`, the tiles of the vanilla diamond block and
diamond. `onLoad` registers both and names them with `nameBlock` and `nameItem`; `onDispose`
clears the ids again.

```bash
java -Xmx512m loaders/probes/examplemod/BuildExampleModProbe.java --install --verify-reproducible
```

`playtest/acceptance/PlaytestAcceptance.java` builds it, checks the pin and runs
`playtest/acceptance/ruby/RubyBlockSpec.java` with it.

## Probes in the official client

`playtest/acceptance/OfficialClientAcceptance.java` runs one spec, `playtest/acceptance/mods/ProbeBlockSpec.java`, in
the official client with the client probes of ModLoaderMP, Ornithe and StationAPI from `local/mods`, side by side.
Without a loader it runs
`playtest/acceptance/input/InputSpec.java` and `playtest/acceptance/saves/SaveSpec.java`. Name loaders to run only those:

```bash
java -Xmx1g playtest/acceptance/OfficialClientAcceptance.java
java -Xmx1g playtest/acceptance/OfficialClientAcceptance.java modloadermp ornithe
```
