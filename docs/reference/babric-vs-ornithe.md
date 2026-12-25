---
title: Babric and Ornithe lockstep comparison
description: Evidence-backed comparison of the Babric (StationAPI) and Ornithe (Calamus gen2) Beta 1.7.3 server-simulation and client-simulation twins.
status: stable
since: 2.0
---

# Babric and Ornithe lockstep comparison

Worldline runs two Fabric/Knot runtime-namespace twins against the official Minecraft Beta 1.7.3
server JAR (`033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d`) and client JAR
(`af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c`) on JDK `21.0.13+9`:

- **Babric (`stationapi`, `stationapi+probe`):** `fabric-loader-0.19.3` with
  `babric-intermediary-b1.7.3` and `stationapi-2.0.0-alpha.6.5`.
- **Ornithe (`ornithe`, `ornithe+probe`):** `fabric-loader-0.19.3` with
  `calamus-intermediary-gen2-b1.7.3` and no mods (loader-neutral), or with the first-party probes
  `worldline-probe-ornithe` (server) and `worldline-probe-ornithe-client` (client, native-era).

Both variants share the exact same `fabric-loader-0.19.3`, ASM `9.10.1` suite, and
`sponge-mixin-0.17.3` binaries, isolating the differences between Babric+StationAPI and
Ornithe/Calamus gen2. No native Calamus gen2 server release of StationAPI is published yet
(community interoperability currently relies on runtime bytecode converters rather than a native
Ornithe StationAPI build), so `ornithe` and `ornithe+probe` establish the verified Ornithe
baseline before a future `babric+stationapi` versus `ornithe+stationapi` port comparison.

## 1. Loader and game-provider stack

| Dimension | `stationapi` (Babric/Knot) | `ornithe` (Ornithe/Calamus gen2) | Root cause |
| --- | --- | --- | --- |
| Main class | `net.fabricmc.loader.impl.launch.knot.KnotServer` | `net.fabricmc.loader.impl.launch.knot.KnotServer` | Both ecosystems launch on upstream Fabric Loader (`0.19.3`) and its built-in `MinecraftGameProvider`; Ornithe needs no separate game-provider JAR |
| Loader archives | `fabric-loader-0.19.3`, `babric-intermediary-b1.7.3`, `stationapi-2.0.0-alpha.6.5` (in `mods/`, with 33+ nested jars) | `fabric-loader-0.19.3`, `calamus-intermediary-gen2-b1.7.3` | `ornithe` is a pure loader variant without StationAPI |
| Runtime libraries | 15 pinned JARs (ASM x5, sponge-mixin, log4j-api/core/slf4j18-impl, slf4j-api, guava, failureaccess, gson, commons-lang3, commons-io) | 6 pinned JARs for `ornithe` (ASM x5, sponge-mixin); +3 (`guava`, `failureaccess`, `gson`) for `ornithe+probe` | Matches `meta.ornithemc.net/v3/versions/gen2/fabric-loader/b1.7.3/0.19.3/server/json`; Fabric Loader logs without log4j/slf4j when no mod requires them, while Sponge Mixin needs Gson and Guava only once a mixin config is loaded |
| Loader JVM flags | None from loader meta; harness adds `-Dworldline.stationapi.bootstrapJar`, `-javaagent:stationapi-agent.jar`, `-XX:+UnlockExperimentalVMOptions`, `-XX:hashCode=2` | `-Dfabric.fixPackageAccess=true`, `-Dfabric.gameVersion=b1.7.3` (declared as `loader.jvm.1..2` in PIN); no extra agent, no `-XX:hashCode=2` | Ornithe Meta generation-2 profiles emit both `-Dfabric.*` flags; `-XX:hashCode=2` and the reload agent are required only by StationAPI internals |
| Driver hooks (`loader.hooks`) | `stationapi` (10 private `MinecraftServer` mixin handlers invoked by `LockstepLoaderHooks`) | `none` | Fabric's `EntrypointPatch` invokes mod entrypoints inside `MinecraftServer.<init>()`; pure Ornithe adds no custom `MinecraftServer` lifecycle mixins |

## 2. Mapping namespaces and coverage

Both mapping archives are Tiny v2 (`mappings/mappings.tiny`) with header
`tiny\t2\t0\tintermediary\tclientOfficial\tserverOfficial`. Ornithe Maven publishes both an
unclassified Tiny v1 JAR (`calamus-intermediary-gen2-b1.7.3.jar`, 70,914 bytes) and a Tiny v2
JAR (`calamus-intermediary-gen2-b1.7.3-v2.jar`, 60,180 bytes, SHA-256
`534b5afd5e53f1cfb9cdd40265eccd18915b959cbb4495271b6243553a9c3dd7`); Worldline pins the `:v2`
archive so `LockstepRemap` and `fabric-loader-0.19.3` consume the exact same file.

Measured against official `minecraft-b1.7.3-server.jar` (444 classes, 1,751 fields, 3,417 methods)
and `minecraft-b1.7.3-client.jar` (747 classes):

| Metric | `babric-intermediary-b1.7.3` | `calamus-intermediary-gen2-b1.7.3` | Root cause |
| --- | --- | --- | --- |
| Total Tiny v2 class rows | 719 (`both=719`, `clientOnly=0`, `serverOnly=0`) | 719 (`both=403`, `clientOnly=275`, `serverOnly=41`) | Babric fills both `clientOfficial` and `serverOfficial` on every row; Calamus gen2 leaves the absent side empty |
| Official server classes mapped | 444 / 444 (0 missing, 275 extra) | 444 / 444 (0 missing, 0 extra) | Exact 1-to-1 server class bijection in Calamus gen2; Babric includes 275 client-only classes (e.g. `argo/*`, `net/minecraft/client/*`) in `serverOfficial` |
| Official client classes mapped | 678 / 747 (41 extra) | 678 / 747 (0 extra) | Unmapped client classes are third-party/unobfuscated libraries (`jcraft`, `paulscode`, `argo` audio/codec); Calamus omits the 41 server-only classes from `clientOfficial` |
| Renamed server fields (on JAR classes) | 1,751 (+19 identity rows = 1,770) | 1,751 (+0 identity rows = 1,751) | Both rename every obfuscated server field; Babric also emits identity rows for unobfuscated names |
| Renamed server methods (on JAR classes) | 1,351 (+153 identity rows = 1,504) | 1,351 (+1 identity row = 1,352) | Both rename the same 1,351 obfuscated server methods; Babric emits 153 identity rows (`values`, `valueOf`, `run`, `toString`, `main`, etc.) |
| Symbol naming scheme | `net/minecraft/class_N`, `field_N`, `method_N` | `net/minecraft/unmapped/C_XXXXXXXX`, `f_XXXXXXXX`, `m_XXXXXXXX` | Sequential counter names (Babric) versus stable 8-digit hashed IDs (Calamus gen2) |
| Server target packages | 7 (`net/minecraft`, `net/minecraft/server`, plus duplicated client/argo packages) | 2 (`net/minecraft/unmapped`, `net/minecraft/server`) | `net/minecraft/server/MinecraftServer` keeps its package in both; all default-package server classes move to `net/minecraft` (Babric) or `net/minecraft/unmapped` (Calamus gen2) |

## 3. Remapping mechanics and twin generation

`LockstepRemap` compiles the 45 official twin classes (`OfficialLockstep*.class`) once and
generates `IntermediaryLockstep*.class` strictly from the variant's pinned Tiny v2 archive and
the official server JAR class hierarchy (never hand-written):

- `LockstepRemap` resolves the `intermediary` and `serverOfficial` (falling back to `official`)
  columns from the Tiny v2 header dynamically.
- All 20 reflective private-field strings in `OfficialLockstep*.java` (e.g. `MinecraftServer.p`,
  `dj.g`/`Q`/`E`, `lq.a`/`bn`/`bv`, `ga.b`/`d`, `jh.b`, `iq.a`, `lr.a`/`b`) resolve uniquely in
  both Babric (`field_N`) and Calamus gen2 (`f_XXXXXXXX`).
- `LockstepAgent` intercepts `net/minecraft/server/MinecraftServer.main` identically in both
  namespaces because `MinecraftServer` is unmoved in both mappings.
- At launch, Fabric Loader remaps `minecraft-b1.7.3-server.jar` to
  `.fabric/remappedJars/minecraft-1.0.0-beta.7.3-0.19.3/server-intermediary.jar` (450 ZIP entries
  in both), producing two distinct deterministic content hashes:
  - Babric: `52ae760ad69c8910db864376295db39d722d7bd44cd5eeb4d6a5479fef80e07f`
  - Ornithe: `c880ab2034649a484f0c0f3b5618b2929fcebf700896fb5ee126593457f5737e`
- **Package-access widening:** official `minecraft-b1.7.3-server.jar` contains 31 package-private
  classes, 85 package-private fields, and 158 package-private methods in the default package.
  Ornithe's `-Dfabric.fixPackageAccess=true` tells Fabric Loader's TinyRemapper to widen
  package-private declarations so classes moved across packages (`net/minecraft/unmapped/*`
  versus `net/minecraft/server/*`, and named Feather subpackages) do not fail with
  `IllegalAccessError`.

## 4. Mixin and agent hazards

| Variant | Archive wildcards (`hazard.archive.N`) | Individual sites (`hazard.N`) | Neutralized workarounds | Root cause |
| --- | --- | --- | --- | --- |
| `ornithe` | 0 | 6 (all in `fabric-loader-0.19.3!mixinextras-fabric-0.5.4.jar`) | None | Pure Fabric Loader + Calamus gen2 applies no mixins to game classes and loads no third-party caches or thread pools |
| `ornithe+probe` | 1 (`mixinextras-fabric-0.5.4.jar`, 13 sites touched during mixin weaving) | 0 (0 in probe classes, 0 added to game classes) | None | First-party probe uses only seeded `Random(long)` and deterministic Mixin injectors/invokers |
| `stationapi` / `stationapi+probe` | 8 (`datafixerupper`, `fastutil`, `gson`, `guava`, `log4j-api`, `log4j-core`, `mixinextras`, `slf4j-api`) | 122 (19 Caffeine incl. `ForkJoinPool.commonPool` and `ThreadLocalRandom`, 2 UnsafeEvents, 7 mixin-added game-class hazards in `class_8`/`class_31`/`class_57`, 93 StationAPI module sites, 1 `commons-lang3`) | StationAPI headless agent (inline `Util.createWorker`), `-XX:hashCode=2`, `loader.mod-seed` | StationAPI bundles modern reload pipelines, Caffeine caches, fastutil `Reference2IntOpenHashMap` registry sync, and extensive game mixins |

This comparison proves that the hazard surface and determinism workarounds in `stationapi` come
from StationAPI and its nested dependencies, not from Fabric Loader, Knot, or bytecode remapping.

## 5. Startup, registry, packet, and trace neutrality versus vanilla

| Check | `stationapi` (19 frozen cases) | `ornithe` (19 frozen cases) | Root cause |
| --- | --- | --- | --- |
| Exact vanilla trace match | 5 / 19 (`arrow-explosion`, `block-physics`, `generated-inputs`, `mushroom-spread`, `world-only`) | **19 / 19** (all nineteen vanilla cases) | Pure Ornithe injects no extra worlds, packets, chunk formats, or gameplay mixins |
| Masked packet-only differences (`neutral.difference`) | 0 / 19 (6 before the writer schedule) | **0 / 19** | StationAPI sends an extra 0xFE managed packet at login; on the Beta 1.7.3 writer schedule that overflows the 5120-byte socket buffer and delivers `Packet1Login` a tick early, moving all post-login cases to tick-3 divergences |
| Simulation divergences (`neutral.divergence`) | 14 / 19: three sky-world at setup (`nether`, `generated-17320110802`, `generated-17320110803`) and eleven at tick 3 (extra 0xFE login overflow; two also hit the sky world, and `mp-blocks-containers-world` also hits the `BonemealAPI` grass-bonemeal difference in tick 290) | **0 / 19** | Extra 0xFE login packet overflows the 5120-byte buffer; dimension 1 (sky) draws from `Math.random()` and entity IDs; `DyeItemMixin`/`BonemealAPI` replaces vanilla grass bonemeal. The empty `BlockTags`/`ItemTags` divergences (`block-physics`, furnace, crafting) came from the twins skipping `StatList.init()` before `MinecraftServerMixin#stationapi_loadData` and are gone. See [StationAPI divergence root causes](stationapi-divergences.md) |

## 6. Probe lifecycle comparison (`stationapi+probe` versus `ornithe+probe`)

| Surface | `stationapi+probe` (`loaders/probes/stationapi`) | `ornithe+probe` (`loaders/probes/ornithe`) |
| --- | --- | --- |
| Build pipeline | Gradle 9.5.1 + Fabric Loom 1.17.20 + Babric Loom Extension 1.17.4 + biny (`10,720` B) | Standalone `RemapServerJar` + `javac --release 17 -proc:none` against pinned server JAR, Calamus gen2, Fabric Loader, Sponge Mixin (`14,835` B, offline, cross-timezone reproducible) |
| Entrypoints | `stationapi:event_bus` + `stationapi:event_bus_server` (UnsafeEvents) | Standard Fabric `main` (`ModInitializer`) + `server` (`DedicatedServerModInitializer`) |
| Game hooks | StationAPI event bus (`BlockRegistryEvent`, `WorldGenEvent.ChunkDecoration`, `PlayerLoginEvent`, etc.) | Direct Sponge Mixin `@Invoker` (TileEntity, EntityList, CraftingManager, Packet) and `@Inject` (OverworldChunkGenerator, PlayerManager, EntityMap, EntityTrackerEntry) |
| Block / Item IDs | Flattened extended IDs (`block 256`, `item 2258`, 65536-byte chunk ID arrays) | Vanilla Beta 1.7.3 ID space (`block 210`, `item 12010`, 32768-byte chunk ID arrays) |
| Entity tracking | Unnumbered `worldline:probe_walker` with `@HasTrackingParameters(64, 5)` | Numbered entity `110` (`WorldlineProbeWalker`), tracked via `EntityMapMixin` (range 64, interval 5) and `EntityTrackEntryMixin` (`AddEntityPacket`) |
| 3x3 workbench crafting | Does not craft (workbench placement fails under StationAPI, open item) | Crafts `12010:1:0` cleanly into hotbar on tick 110 |
| Custom server->client packets (`k` lines) | `0xFE` (`stationapi:0`, `:12`, `:15`, `:6..9`, `:16/worldline:probe_event`) | `0xE7` (`k 0 e7 - 73 ...` on login; `k 0 e7 - 79 ...` on each item right-click) |

## 7. Foundation for validating StationAPI's move to Ornithe

Because `ornithe` matches vanilla byte-for-byte on all nineteen `server-simulation` cases with zero
loader workarounds, it separates **loader/mapping neutrality** from **API-layer behavior**:

1. Any future `ornithe+stationapi` variant plugs into the same `ServerLockstepKnot` pipeline by
   combining `calamus-intermediary-gen2-b1.7.3` with a native Ornithe StationAPI JAR and
   `loader.hooks=stationapi`.
2. Comparing `stationapi` (Babric) traces against `ornithe+stationapi` traces directly isolates
   behavioral drift introduced during the StationAPI port (first divergent tick and field), with
   Calamus gen2 remapping already proven neutral.
3. The isolated `stationapi` behavioral differences (extra 0xFE login packet buffer overflow,
   sky-dimension `Math.random()` / entity-ID draw, implicit `StatList.init()` ordering for
   `TagManagerLoader`, `DyeItemMixin` / `BonemealAPI` grass-bonemeal divergence, `stationapi+probe`
   workbench placement, and Caffeine `ForkJoinPool.commonPool` / `ThreadLocalRandom` hazards)
   remain the checklist to verify across the port (see
   [StationAPI divergence root causes](stationapi-divergences.md)).

## 8. Client lockstep (`KnotClient`) comparison

Both ecosystems also run headlessly against official `minecraft-b1.7.3-client.jar`
(`af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c`, 747 classes including 69
unobfuscated `com/jcraft/*` and `paulscode/*` audio classes) through Fabric Loader's `KnotClient`
(`ClientstepKnot`, [Client simulation](client-simulation.md)). `ClientstepIntermediaryRemap`
mechanically derives the intermediary driver package from the pinned Tiny v2 mappings
(`net/minecraft/ClientstepMain` for Babric; `net/minecraft/unmapped/ClientstepMain` for Calamus
gen2), and `ClientstepKnot` isolates each mapping archive into a content-keyed
`intermediary-<16hex>` twin directory published atomically under a file lock.

### 8.1 Client stack, mappings, headless/EGL requirements, and JDK pins

| Dimension | `stationapi` (Babric `KnotClient`) | `ornithe` (Ornithe Calamus gen2 `KnotClient`) | Root cause |
| --- | --- | --- | --- |
| Main class and entry redirect | `KnotClient`; `ClientstepAgent` redirects `AppletMain#main` -> `net/minecraft/ClientstepMain` | `KnotClient`; `ClientstepAgent` redirects `AppletMain#main` -> `net/minecraft/unmapped/ClientstepMain` | Same `fabric-loader-0.19.3` `AppletMain` entry; `ClientstepLoaderHooks.beforeClient` sets `AppletLauncher.gameDir` before `Minecraft.<init>` runs `EntrypointPatch` |
| Client mapping coverage (`clientOfficial`) | 678 / 747 client JAR classes mapped (+41 server-only entries in Tiny v2); 2,713 renamed fields (+2 identity); 2,075 renamed methods (+41 identity); 6 packages (`net/minecraft`, `net/minecraft/client`, `net/minecraft/isom`, `argo/{format,jdom,saj}`) | 678 / 747 client JAR classes mapped (0 extra client entries); 2,713 renamed fields (+0 identity); 2,070 renamed methods (+1 identity); 3 packages (`net/minecraft/unmapped`, `net/minecraft/client`, `net/minecraft/isom`) | Both cover every obfuscated client class and leave `com/jcraft/*` and `paulscode/*` unmapped |
| Remapped `client-intermediary.jar` content SHA-256 | `9f94e8454f4ca38cbf04841de8c742ce688385000b8211addc790cec73a97611` | `ace2e39767c8217605b8fa4ecd16cbbad93170cbd29a12404c741231e4676f2e` | Distinct deterministic TinyRemapper outputs under `.fabric/remappedJars/minecraft-1.0.0-beta.7.3-0.19.3/client-intermediary.jar` |
| Runtime libraries and heap | 15 pinned JARs + `stationapi-2.0.0-alpha.6.5` (33+ nested JARs); `-Xmx1g` | 6 pinned JARs (`ornithe`: ASM x5 + `sponge-mixin-0.17.3`); +3 (`guava`, `failureaccess`, `gson`) for `ornithe+probe`; `-Xmx1g` | Pure Ornithe loads no logging facade, Caffeine, Fastutil, or DataFixerUpper unless a mod adds them |
| Display / EGL / LWJGL requirements | 100% headless (`CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false`); no X11/Wayland/EGL needed in clientstep (requires `GL11` texture/max-size and `Drawable`/`SharedDrawable` stand-ins for Arsenic startup queries) | 100% headless (`CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false`); no X11, Wayland, Mesa EGL, or extra GL stand-ins beyond vanilla clientstep | Pure Ornithe invokes no extra OpenGL or LWJGL probes beyond vanilla Beta 1.7.3 |
| Workarounds and JVM flags | `-Djava.util.concurrent.ForkJoinPool.common.parallelism=0`, `-javaagent:stationapi-agent.jar`, `-XX:hashCode=2`, `loader.mod-seed`, `loader.hooks=stationapi` (6 Minecraft mixin lifecycle calls), `FlattenedWorldStorage` wrapper, `FlattenedChunk` section reader | `-Dfabric.fixPackageAccess=true`, `-Dfabric.gameVersion=b1.7.3`; `loader.hooks=none`; no extra agent, no `-XX:hashCode=2`, no `ForkJoinPool` override, no storage wrapper | Every StationAPI client workaround neutralizes StationAPI internals (Caffeine pools, fastutil identity maps, flattened chunks), not `KnotClient` |
| Minimum JDK and pinned JDK | JDK 17+ (StationAPI bytecode), pinned `temurin-21.0.13+9` | JDK 8+ for `ornithe` (`--release 8` clientstep driver), JDK 17+ for `ornithe+probe` (`--release 17` probe bytecode); both sealed on `temurin-21.0.13+9` | Pure Ornithe ships Java 8 compatible loader/mappings; `JvmThroughput` one-core flags are trace-invariant |

### 8.2 Client hazard surface and neutrality across all 35 vanilla scripts

Every loader-neutral client variant runs all 35 vanilla Beta 1.7.3 headless client scripts
(`evidence/b1.7.3/vanilla/client-simulation/*.script`, spanning `client-trace` levels 1 through 5) in two
isolated intermediary `KnotClient` processes and compares each agreed trace against frozen vanilla.

| Metric | `stationapi` (Babric `KnotClient`) | `ornithe` (Ornithe Calamus gen2 `KnotClient`) | Root cause |
| --- | --- | --- | --- |
| 2-process `intermediary` MATCH | 35 / 35 | **35 / 35** | Both are deterministic across fresh `KnotClient` JVMs |
| Byte-identical to frozen vanilla | 4 / 35 (`basics`, `basics-logic-only`, `exploring`, `settings-keys`) | **35 / 35** (every headless client script, `trace 1` through `trace 5`) | Pure Ornithe injects no texture binder replacements, chunk format changes, or gameplay mixins |
| Divergent cases (`neutral.divergence`) | 31 / 35: 16 `trace 2..5` cases at tick 0 (`station-renderer-arsenic` replaces the 9 vanilla `TextureFX` binders) and 15 `trace 1` flat-world cases at ticks 4..7 (`FlattenedChunk` null-section skylight returns 15 under elevated roofs) | **0 / 35** | Confirms that all 31 Babric+StationAPI client divergences originate in StationAPI (`station-renderer-arsenic` and `FlattenedChunk`), not in Fabric Loader `KnotClient` or bytecode remapping |
| Archive wildcards (`hazard.archive.N`) | 8 (`datafixerupper`, `fastutil`, `gson`, `guava`, `log4j-api`, `log4j-core`, `mixinextras`, `slf4j-api`) | **0** (`ornithe`); **1** (`mixinextras-fabric-0.5.4.jar` for `ornithe+probe`) | No StationAPI nested dependency libraries are loaded |
| Individual hazard sites (`hazard.N`) | 198 (`stationapi`); 185 (`stationapi+probe`) | **6** (`ornithe`, all in `fabric-loader-0.19.3!mixinextras-fabric-0.5.4.jar`); **0** (`ornithe+probe`, 0 in probe classes, 0 added to game classes) | Matches the exact 6 MixinExtras bootstrap sites seen on `KnotServer` |

### 8.3 First-party client probe execution (`stationapi+probe` versus `ornithe+probe`)

| Surface | `stationapi+probe` (`probe-surfaces`) | `ornithe+probe` (`probe-surfaces`) |
| --- | --- | --- |
| Probe artifact and build | Universal Gradle + Fabric Loom + Babric Loom Extension JAR (`worldline-probe-stationapi`, `10,720` B) | Standalone `RemapServerJar` (`clientOfficial`) + `javac --release 17 -proc:none` (`worldline-probe-ornithe-client`, `13,994` B, offline, deterministic SHA-256 `db5048c8...`); leaves `worldline-probe-ornithe` server JAR (`14,835` B, `3a73ac00...`) unchanged |
| Entrypoints and mixins | `stationapi:event_bus` (`UnsafeEvents`) | Standard Fabric `main` (`ModInitializer`) + `client` (`ClientModInitializer`), plus Sponge Mixin `@Invoker` (`BlockEntity`, `CraftingManager`, `Entities`, `Packet`) and `@Inject` (`OverworldChunkGenerator` decoration, `Minecraft.runTick` client tick counter) |
| Script and trace level | `client-script 2`, `trace 1` (`6f427f24...`) | `client-script 2`, `trace 2` (`6c9e3392...`, 2/2 MATCH, `JvmThroughput` invariant) |
| Blocks, items, entities, crafting | Extended block 256 (`FlattenedChunk`), item 2258, unnumbered `worldline:probe_walker`, `worldline:probe_block_entity`, 3x3 workbench crafting | Vanilla ID space: block 210 (`worldlineProbeBlock`), item 12010 (`worldlineProbeItem`), numbered entity 110 (`WorldlineProbeWalker`), `WorldlineProbeTE`, scheduled block metadata pulses (`210 1`), 3x3 workbench crafting of `12010:1:0` |
| Client-side hook proof in trace | Item damage `0->1->2` (singleplayer `0xFE` loopback), `r`/`te`/`nbt=` lines | Item damage `0->1->2`, `ProbePacket` (`0xE7`) serialize/deserialize loopback, `ClientModInitializer` + `MinecraftTickMixin` + `GuiIngame` HUD chat lines (`worldline:ornithe_probe init=1 ticks=13/27 use=1/2 pkt=0xE7:1/2`), all 9 vanilla `TextureFX` hashes intact (`tfx`), plus `r`/`te`/`nbt=` lines |
| Sealed client PIN `evidence.sha256` | `stationapi`: `3bdf8fea3ab9819df0b24d13c32ccddda5b1bf25a9a23ce332f5d316d69f6a62`; `stationapi+probe`: `27bb9fa8fb36d4df0b6fcd3b4e819b73b3d9a4f491266f963c89ef5445397b38` | `ornithe`: `336b2055993e20c65369bd2f55f3951038cc69db7356b12db61b6c7cc77664c8`; `ornithe+probe`: `3fd7f1694b092c2dbe9e561066a96bbe403ea6d094aa0ade20891acb63895ca0` |

## 9. Ornithe on Minecraft 1.2.5

Variant `ornithe` of game `1.2.5` runs the official 1.2.5 server JAR
(`19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1`) under the same
`fabric-loader-0.19.3` and runtime libraries, with `calamus-intermediary-gen2-1.2.5`
(`4cb7f0a46c883b71eac6754b62c21835ea8c4366cab85b971df5579a01b24969`) and no mods. The loader flags
are Ornithe Meta's generation-2 1.2.5 server profile: `-Dfabric.fixPackageAccess=true` and
`-Dfabric.gameVersion=1.2.5`. Fabric remaps the JAR to
`.fabric/remappedJars/minecraft-1.2.5-0.19.3/server-intermediary.jar`
(`455a8f671b323ce9b7be1f49ab6bd5b988e1f820d2d8d77af5c122716ee37ab5`). The agent meets the same six
MixinExtras sites as on Beta, and nothing else.

All <!-- worldline:value variant.125.ornithe.server-simulation.cases -->31<!-- /worldline:value --> vanilla 1.2.5 `server-simulation` cases equal the frozen vanilla traces byte for byte, with no
`neutral.difference` or `neutral.divergence`; both intermediary runs of each case are identical.

The first runs diverged at `setup` in every case. The root causes were in the harness, not in Ornithe:

| Symptom | Root cause | Fix |
| --- | --- | --- |
| The twin could not be generated | The 1.2.5 twin's Forge class names three fields only Forge adds, which LockstepRemap required in the official JAR | Reflection strings in `OfficialLockstepForge*` that name no official field stay as they are; that class runs only under Forge |
| `NoSuchMethodException` writing NBT | The twin looked up `NBTBase.write` by the name `a`, which LockstepRemap reads as a field | The twin finds the method by signature |
| `NoSuchFieldError` in `ChunkCoordIntPair.compareTo` | The game's agent policy lines (`noop`, `comparable`, `tickset`) used official names, and Knot loads intermediary names | `ServerLockstepKnot.intermediaryPolicy` renames them through the variant's mappings |
| `dist`, `cave` and `rng` differ at `setup` | The twin named its Random roles (`ge` is World) by string, so no game `Random` got its seed under intermediary names | The roles use class literals, which LockstepRemap renames |

The knot command also passes the game's twin options, so a 1.2.5 Knot twin runs with
`-XX:hashCode=2` for the tree bins of `World.scheduledTickSet`, as the official twin does. With these
fixes the vanilla 1.2.5 (<!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> cases), `forge-1.2.5` (<!-- worldline:value variant.125.forge-1.2.5.server-simulation.cases -->7<!-- /worldline:value --> cases) and Beta `ornithe` (<!-- worldline:value variant.b173.ornithe.server-simulation.cases -->19<!-- /worldline:value --> cases) frozen
hashes still verify.

### 9.1 First-party 1.2.5 server probe (`1.2.5/ornithe+probe/server-simulation`)

`BuildOrnitheProbe.java --game 1.2.5` builds `worldline-probe-ornithe-125` (`14,827` B,
`752740763c7f6acd587d536c279437dbd8d852b72e963f870b6729abf725b86a`) deterministically offline from
the shared Calamus gen2 probe sources plus `loaders/probes/ornithe/src125/`. One Fabric Loader bug
separated 1.2.5 server probes from Beta 1.7.3:

- **Symptom:** Fabric reported patching `MinecraftServer.<init>()V`, yet neither
  `WorldlineOrnitheProbe.onInitialize` nor `WorldlineOrnitheServerProbe.onInitializeServer` ran
  (leaving block 210 and packet `0xE7` unregistered).
- **Root cause:** In `fabric-loader-0.19.3`'s `GameTransformer.locateEntrypoints`, `output`
  (`lambda$locateEntrypoints$1`) stores patched `ClassNode` objects by internal name
  (`net/minecraft/server/MinecraftServer`), while `classSource` (`lambda$locateEntrypoints$0`) looks
  them up by binary name (`net.minecraft.server.MinecraftServer`). On 1.2.5 server (unlike Beta
  1.7.3 server or 1.2.5 client), `BrandingPatch` runs after `EntrypointPatch` because
  `MinecraftServer.getServerModName()` exists; `classSource` missed the patched cache entry, reloaded
  an unpatched `MinecraftServer` from disk, applied `Hooks.insertBranding`, and overwrote
  `EntrypointPatch`'s `Hooks.startServer(null, this)` hook.
- **Fix:** For Knot runs, `LockstepAgent` and `LockstepRewriter.fixGameTransformer` normalize
  `ClassNode.name` from `'/'` to `'.'` in `lambda$locateEntrypoints$1`, matching
  `GameTransformer.addPatchedClass`.

With that fix, `probe-surfaces` (`181e6f26...`, `2/2 intermediary MATCH`, sealed `evidence.sha256`
`fd2a104dbdafa7a6ced634e6a2ad51c9e7689a02eb6e643211ed4726d093b0ef`) registers block 210, item
12010, entity 110, tile entity `WorldlineProbeTE` at `y=32`, crafting, and `0xE7` loopback packets;
Beta `ornithe` (19/19), Beta `ornithe+probe` (1/1), and `1.2.5/ornithe` (31/31) still verify.

### 9.2 Ornithe on 1.2.5 client (`1.2.5/ornithe/client-simulation`)

`ClientstepVariant`, `ClientstepVariants`, `ClientstepVariantTwins`, and `ClientstepKnot` support
`--game 1.2.5` alongside `driver125/ClientstepLoaderHooks.java` (setting `AppletLauncher.gameDir`
before `Minecraft.<init>`). Under `KnotClient` with `calamus-intermediary-gen2-1.2.5`, Fabric
remaps the 1.2.5 client JAR to `.fabric/remappedJars/minecraft-1.2.5-0.19.3/client-intermediary.jar`
(`f5e93fbeca4809c7e1a91519c0e7d6e56446815a150dce251215368383c536d6`).

Initial runs diverged from frozen vanilla in 10 of 26 headless cases (at ticks 1..366 in
`SpawnerAnimals` entity counts and `rng`) because `ClientstepRewriter` gives `ChunkCoordIntPair`
(`sj`) a synthetic `Comparable` over `(x, z)` for vanilla twins, whereas `ClientstepAgent` did not.
Generalizing `ClientstepKnot.policy`, `ClientstepPolicy`, and `ClientstepAgentRewriter` to translate
and apply `comparable sj a b` through `clientOfficial` mappings (`net/minecraft/unmapped/C_97313606`
fields `f_77181208` and `f_93738510`) eliminated every divergence: all 26 headless 1.2.5
`client-simulation` scripts pass `2/2 intermediary MATCH` and match frozen vanilla byte for byte
(sealed `evidence.sha256` `89a174ee1ab318a57456736be5897bc0e7a4b8f5aa34acef28d59aed1767826f`), and
Beta 1.7.3 `ornithe/client-simulation` (35/35) still verifies.

## 10. The lazuli-loader on the Ornithe host

The lazuli-loader (the Java loader of the Lazuli project) runs as a Fabric mod on the same Ornithe
stack: Fabric Loader 0.19.3, Calamus gen2 and Knot. Its `lazuli-loader` variants (server and client)
add only its archive to `ornithe`'s, and its `+probe` variants add it to `ornithe+probe`'s; the
[server](server-simulation/variants.md#lazuli-loader-knot-ornithe-host) and
[client](client-simulation/variants.md#loader-variants) references give the cases and the equivalence check.

## 11. StationAPI on Ornithe through the Lazuli loader bridge

The variants `lazuli-loader+stationapi` and `lazuli-loader+stationapi+probe` (server and client)
run the Babric build of StationAPI on the Ornithe host. Fabric Loader `0.19.3` remaps the game to
`calamus-intermediary-gen2-b1.7.3`, as in `ornithe`; before Fabric reads the mods folder, the Lazuli
loader's StationAPI bridge (`lazuli-loader-stationapi`, PIN key `loader.bridge`) remaps every mod
archive from `babric-intermediary-b1.7.3` to Calamus gen2 and Fabric reads the bridged folder
(`fabric.modsFolder`). The Babric mappings archive stays off the class path.

### 11.1 What the bridge rewrites

- **The join.** Babric and Calamus gen2 classes join through their client or server official names:
  719 classes pair one to one (Babric fills an absent side with the intermediary name, Calamus leaves
  it empty). Members join on owner, official name and descriptor: every one of the 2,860 Babric
  `field_N` and 2,171 `method_N` names names exactly one Calamus member, so a Babric member name can
  be rewritten without its owner. Three Calamus methods (`compare`, `compareTo` and `m_27822537`)
  and one field (`f_98282398`) carry two to five Babric names each, where Babric numbers members of
  unrelated classes apart and Calamus gives them one name; a class that would declare two of them is
  refused.
- **Class files.** Only the constant pool's UTF-8 entries change, so names, descriptors, generic
  signatures, string constants and annotation values (StationAPI writes Mixin targets inline, with no
  refmap) are rewritten by one token rule and the rest of each class file is copied byte for byte.
  The 49 classes of the `argo` JSON library keep unobfuscated member names in Babric that Calamus
  renames; references to them are rewritten by owner (also through a subclass that declares nothing:
  StationAPI calls `JsonRootNode.getFields`, which `JsonNode` declares), and a subclass of, or a Mixin into, an `argo`
  class is refused.
- **Metadata and nesting.** `fabric.mod.json` (injected interfaces), Mixin configs and refmaps,
  access wideners and the 43 archives nested under `META-INF/jars/` are rewritten the same way. A
  nested archive with nothing to rewrite (Caffeine, fastutil, DataFixerUpper) keeps its bytes; a
  rewritten one is stored uncompressed with fixed timestamps, so the bridge output is deterministic
  and the PIN pins it (`loader.bridged.N`): StationAPI `7bd83cbc9a4f77e5...`, the probe
  `aa92a37c357fc443...`. The agents verify each bridged archive and its nested archives against
  those hashes when a class first comes from them.

### 11.2 Equality with native StationAPI

Every case runs twice and both traces must agree. The harness then reads the trace in Babric names
(each `net/minecraft/unmapped/C_N` replaced by its Babric class through the same official-name join,
computed independently in `ServerLockstepBridge`) and requires its SHA-256 to equal the frozen trace
of the native variant (`bridge.native`). A version-3 probe script names its loader archives, and the
trace echoes them, so the bridged scripts differ from the native ones only in two `loader` lines; the
comparison checks that and puts the native script's hash, archive lines and line count back first.

| Variant | Domain | Cases equal to native StationAPI in Babric names | Raw trace equal to native |
| --- | --- | --- | --- |
| `lazuli-loader+stationapi` | `server-simulation` | 19 / 19 (`stationapi`) | 19 / 19 |
| `lazuli-loader+stationapi+probe` | `server-simulation` | 2 / 2 (`stationapi+probe`) | 0 / 2 (the scripts name the bridge archives) |
| `lazuli-loader+stationapi` | `client-simulation` | 35 / 35 (`stationapi`) | 35 / 35 |
| `lazuli-loader+stationapi+probe` | `client-simulation` | 1 / 1 (`stationapi+probe`) | 0 / 1 (the scripts name the bridge archives) |

The loader-neutral variants list the same `neutral.divergence` cases, ticks and causes as the native
variants: the bridge adds none and removes none. The hazard lists are the native ones with Calamus
class names. Locally verified third-party StationAPI mods run the same way under local-only PINs
(`local/evidence`), each equal to its native local variant.

One divergence came up while building the bridge, and its root cause was in the bridge:

| Symptom | Root cause | Fix |
| --- | --- | --- |
| `client-simulation` `stat-achievements` stopped at its first stats checkpoint with `NoSuchMethodError: C_35971787.getFields()` | `station-flattening-v0` `PlayerStatsMixin` calls `argo/jdom/JsonRootNode.getFields`, which `JsonNode` declares. Only `argo` classes that declare a renamed member were bound by owner, so a reference through `JsonRootNode` kept its Babric name | Every class of a package with renamed library members is bound by owner (49 `argo` classes); the bridged StationAPI changed from `a671902a...` to `7bd83cbc...` and the case equals native |
