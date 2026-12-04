---
title: Minecraft 1.2.5 mod variants
description: Architecture, loader-neutral comparison, nondeterminism handling, privacy boundary, and coverage methodology for Minecraft 1.2.5 Forge server mod variants.
status: stable
since: 2.0
---

# Minecraft 1.2.5 mod variants

Minecraft 1.2.5 pre-dates the 1.3 integrated server merge: client and dedicated server ship as
separate JARs with separate obfuscation tables, and Forge 3.x / FML 2.x mods distribute separate
client and dedicated-server archives. Worldline records 1.2.5 mods in their native era as
`server-simulation` variants (`--game 1.2.5`) layered over the official 1.2.5 dedicated server JAR.

## Architecture on JDK 21

1. **Official-only twins (`twins=official,official`, `mapped.twin=none`).** Forge 3.3.8.152 and
   1.2.5 server mods bind directly to obfuscated 1.2.5 server class, field, and method names, so
   RetroMCP's mapped twin cannot load them. Each variant case runs in two fresh official-server
   processes and requires byte-identical traces.
2. **Jar-mod overlay order (`loader.launch=jar-mod`, `loader.hooks=forge125`).** The Forge server
   archive sits ahead of `minecraft-1.2.5-server.jar` on the isolated `URLClassLoader` classpath
   while mod archives sit under `<run>/mods/` and the generated configuration files under
  `<run>/config/`.
   `LockstepAgent` intercepts every loaded class after jar-mod shadowing, verifies every code
   source by SHA-256, rewrites unseeded `java.util.Random` and `Math.random()` sites to the
   deterministic `mod` role (`mod-seed + fnv64(className) + ordinal`), and fails closed on any
   unlisted hazard.
3. **Forge 3.3.8.152 server lifecycle bridge (`OfficialLockstepForge125`).** Forge removes vanilla
   `MinecraftServer.e`, `.g`, and `.m` and replaces them with `forge.DimensionManager`,
   `MinecraftServer.worldTickTimes`, `gp.playerManager`, and `gp.entityTracker`. The driver reproduces
   `MinecraftServer.s()` in order (`ky.a()` before `MinecraftForge` initializes, `onPreLoad`,
   `onLoadComplete`, `initWorld`, chunk preload, `onWorldLoadTick`) and dispatches
   `onPreServerTick` / `onPostServerTick` and per-world `onPreWorldTick` / `onPostWorldTick`.
   Dimensions follow Forge's own iteration: `initWorld` builds the overworld, then walks
   `DimensionManager.getIDs()` (a `Hashtable` keySet, `[1, -1, 0]`) to set up every world and again
   to preload the spawn area of every world, allow-nether or not; `doTick` walks `getIDs()` each
   tick (non-zero ids only with allow-nether) and runs the entity trackers in
   `DimensionManager.getWorlds()` order.
4. **Loader collections keep their own types.** FML's `FMLCommonHandler` stores `tickHandlers`,
   `worldGenerators`, `channelList`, `modChannels`, and `activeChannels` in `HashSet`/`HashMap`
   instances, and `MinecraftForge` stores `itemForMinecart` and `minecartForItem` in `HashMap`s.
   `modChannels` is keyed by `String` channel names, so its order follows `String.hashCode`; the
   others are keyed by identity-hashed objects (handlers, mod containers, connections,
   `ItemStack`s, and `MinecartKey`, which hashes its cart `Class` with `Object.hashCode`). Every
   1.2.5 twin JVM runs with `-XX:hashCode=2`, which gives every identity hash the value 1, so these
   collections iterate in the same order in every process without being replaced.
5. **Socketless Protocol 29 Forge client (`LockstepForgeClient`).** Forge's
   `ForgeHooksServer.handleLoginPacket` checks `Packet1Login.d == 68066119` (`0x040EA747`), sends
   `0xFA` `custom:REGISTER` and `custom:Forge` `PacketModList` (type 2), and defers `finishLogin`
   until the client echoes the mod list with `has4096 = true`. During play, `LockstepForgeClient`
   tracks `custom:Forge` `PacketOpenGUI` (type 5) and `custom:EnderStorage` open-chest packets
   (type 2) so `client.window` updates and `click`/`close` operate directly on mod containers.
   Every `0xFA` packet is logged as `k <client> fa custom:<channel> <bytes> <hash>`.

## Loader-neutral Forge 1.2.5 (`forge-1.2.5`)

The committed loader-neutral variant lives at
`evidence/1.2.5/forge-1.2.5/server-simulation/` (registered in `evidence/manifest.properties`) and
runs all <!-- worldline:value variant.125.forge-1.2.5.server-simulation.cases -->7<!-- /worldline:value --> vanilla 1.2.5 server-simulation cases unchanged with Forge 3.3.8.152 and zero
content mods (`java -Xmx1g tools/harness/Gate.java --server-lockstep verify-forge-1.2.5 --game 1.2.5`).

Every case matches across two fresh official processes, and every case differs deterministically
from vanilla 1.2.5 at setup (tick 0) for two verified loader-introduced reasons recorded in the PIN:

1. **`WorldGenDungeons` (`fq`) replacement.** Forge replaces vanilla `pickCheckLootItem`
   (`nextInt(11)`) and `pickMobSpawner` (`nextInt(4)`) with weighted `nextFloat()` calls in
   `MinecraftForge.getRandomDungeonLoot` and `getRandomDungeonMob`. On `world-only`, 585 of 625
   preloaded chunks are byte-identical to vanilla 1.2.5; all 40 differing chunks lie within one
   chunk of a generated `MobSpawner` dungeon where the weighted draw shifts chest contents, spawner
   mob type, and subsequent chunk-population `SpawnerAnimals` RNG state.
2. **Forge login handshake.** `ForgeHooksServer` sends `custom:REGISTER` and `custom:Forge`
   `PacketModList` and defers `finishLogin` by one tick pending the client reply.

## Pinned descriptors and audit gate

Loader and server mod archives are never committed. Descriptors under `artifacts/loaders/` and
`artifacts/mods/` pin exact byte size, SHA-256, source URL, and `redistributable=false`, and
resolve fail-closed against `local/mods/<sha256>/`:

- Loader: `artifacts/loaders/forge-3.3.8.152-server-1.2.5.properties`
- Server mods:
  - `artifacts/mods/ironchests-server-3.8.0.40-1.2.5.properties`
  - `artifacts/mods/codechickencore-server-0.5.3-1.2.5.properties`
  - `artifacts/mods/enderstorage-server-1.1.3-1.2.5.properties`
  - `artifacts/mods/railcraft-server-5.3.3-1.2.5.properties`

Before pinning any archive, `tools/harness/modscan/ModScan.java scan` audits every class for
`BLOCKING` sites (network, concurrency, native code, process execution), `NEUTRALIZABLE` RNG/clock
sites, and `NEEDS-REVIEW` reflection, file I/O, and hash-iteration sites. Every `LockstepHazards`
site encountered by `LockstepAgent` must be justified in the variant PIN with its concrete key type
or proof of non-influence; any unhandled `BLOCKING` finding refuses pinning.

### Client-only and packaging notes

- **ThaumCraft 2.1.6d** was released for 1.2.5 singleplayer only (no official dedicated server
  build). Bytecode inspection confirms client obfuscation, no `NetworkMod` or server proxy, and
  direct references to `net/minecraft/client/Minecraft`, `ModLoader.getMinecraftInstance()`, and
  `org/lwjgl/opengl/GL11` across 132 of 301 mod classes. It cannot run on the dedicated server
  lockstep and is not pinned.
- **Railcraft 5.3.3 vs 5.4.7b:** Publicly archived 5.4.7b server packages are CraftBukkit/MCPC
  ports; Railcraft 5.3.3 is the pure Forge 3.x dedicated server release for 1.2.5 and is pinned
  above.

## Scripts, local-only privacy boundary, and coverage

- **Committed inputs:** Clean `lockstep-script 4` modded scripts (handcrafted surface scripts plus
  `GeneratedMods125` seeded runs using namespaced mod block/item/entity IDs) and a first-party
  `config.pins` file live under `tools/harness/lockstep/mod-scripts/1.2.5/<variant>/`. No mod
  binaries, decompiled code, third-party configuration files, or third-party traces are committed.
- **Generated mod configuration:** `config.pins` holds only `key=value` lines: `file=REL` and
  `syntax=forge|ccc` start one file, and `CATEGORY/KEY=VALUE` lines pin its values (block, item and
  entity IDs, enabled modules and features, gameplay settings). The PIN names it as
  `mod.config.pins`; `ServerLockstepModConfig` writes the `.cfg` files into each run's own
  `config/` (Forge `Configuration` or CodeChickenCore `ConfigFile` layout, no comments) with the
  same bytes on every run, and `mod.config.sha256` and each script's `mod-config` line hash those
  generated bytes. A script whose `mod-config` differs from the PIN's hash is refused.
- **Local-only third-party outputs:** Until explicitly approved for publication, third-party mod
  PINs, `traces.sha256`, agreed `.trace` files, ModScan TSVs, and per-mod coverage reports remain
  strictly under gitignored `local/evidence/1.2.5/<variant>/server-simulation/` and
  `local/reports/mods-1.2.5/`. `ServerLockstepVariant` resolves a variant's PIN from
  `evidence/<game>/<variant>/server-simulation/PIN` first and falls back to
  `local/evidence/<game>/<variant>/server-simulation/PIN`.
- **Per-mod JaCoCo 0.8.12 coverage (`ServerLockstepModCoverage`).** Running any mod variant with
  `WORLDLINE_LOCKSTEP_COVERAGE=1` attaches JaCoCo 0.8.12 after `LockstepAgent`, merges `.exec`
  files across all scripts of the variant, filters classfiles strictly to each pinned `mod`
  archive's own `.class` entries (using agent-dumped rewritten bytes when loaded and raw archive
  bytes when unloaded), and writes per-class method, line, branch, and instruction counters to
  `local/reports/mods-1.2.5/<variant>-<modId>-coverage.tsv`.
