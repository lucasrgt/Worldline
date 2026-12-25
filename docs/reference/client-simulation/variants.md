---
title: Client simulation loader variants
description: The loaders and probe mods that run on the client lockstep.
status: stable
since: 2.0
---

# Client simulation loader variants

Part of [Client simulation](../client-simulation.md).

## Loader variants

Client loader and mod variants live under `evidence/b1.7.3/<variant>/client-simulation/` with
schema-3 PINs and are verified by `java oracles/client-simulation/ClientLockstep.java verify-VARIANT`
(or `freeze-VARIANT`, with optional `CLIENTSTEP_CASE=<name>` and `CLIENTSTEP_COLLECT=1` for
collecting new hazard call sites).

### Mechanics

- **Instrumentation (`agent/`):** Variant runs attach `ClientstepAgent` (`-javaagent`), which
  intercepts loaded classes across both jar-mod overlays and Fabric Knot classloaders. It rewrites
  `System.currentTimeMillis()`, `System.nanoTime()`, `new Date()`, and `new Random()` sites
  (tracking per-method vanilla site counts so Mixin-injected `new Random()` sites inside existing
  constructors draw from `ClientstepRandom.createMod` without perturbing vanilla seeds), and
  refuses any unreviewed nondeterminism hazard (`ClientstepHazards`) not listed in the variant PIN.
- **Jar-mod overlays (`loader.launch=jar-mod`):** `ClientstepVariant` places overlays in reverse
  PIN order (`loader.N` before `loader.1` before `minecraft.jar`) so layered loaders such as
  Forge 1.0.6 shadow ModLoaderMP and ModLoader cleanly, stages pinned mods into `.minecraft/mods`,
  and boots `ModLoader.OnTick` / `ModLoaderMp.initialize` through `ClientstepLoaderHooks`. Once
  `ModLoader.init()` replaces `mc.entityRenderer` with `EntityRendererProxy`, the vanilla
  `updateCameraAndRender` frame call invokes `ModLoader.OnTick` directly each frame without double
  ticking.
- **Knot and intermediary twin (`loader.launch=knot`):** `ClientstepIntermediaryRemap` builds each
  intermediary driver twin mechanically from the variant's pinned Tiny v2 mappings
  (`babric-intermediary-b1.7.3` or `calamus-intermediary-gen2-b1.7.3`, `clientOfficial -> intermediary`),
  relocating `Clientstep*` into the mappings' default-class package (`net/minecraft/Clientstep*`
  for Babric; `net/minecraft/unmapped/Clientstep*` for Ornithe Calamus gen2) so package-private and
  protected game members remain accessible. `ClientstepKnot` isolates each mapping archive into a
  content-keyed `intermediary-<hash>` twin directory under a file lock and launches
  `net.fabricmc.loader.impl.launch.knot.KnotClient`, with `ClientstepAgent` redirecting
  `AppletMain#main` to `loader.main` and `ClientstepLoaderHooks.beforeClient` setting
  `AppletLauncher.gameDir` before `Minecraft.<init>` runs `EntrypointPatch`. For `stationapi`, it
  adds `-Djava.util.concurrent.ForkJoinPool.common.parallelism=0` (keeping Caffeine maintenance
  inline), `-XX:hashCode=2`, and the StationAPI reload agent; `ClientstepAgentRewriter` wraps the
  `ISaveHandler` returned by `FlattenedWorldStorage.method_1009` for `world flat` scripts so
  `Minecraft.saveLoader` stays a concrete `FlattenedWorldStorage`, while `GL11` texture/max-size
  stand-ins and `Drawable`/`SharedDrawable` under `headless/org/lwjgl/opengl/` satisfy Arsenic's
  startup queries without native LWJGL. For `ornithe`, `loader.hooks=none` needs only Ornithe Meta's
  `-Dfabric.fixPackageAccess=true` and `-Dfabric.gameVersion=b1.7.3`.
- **lazuli-loader (`loader.hooks=lazuli-loader`):** the lazuli-loader's client archive is a Fabric mod
  beside the game under Ornithe's Knot, as on the server ([lazuli-loader](../server-simulation/variants.md#lazuli-loader-knot-ornithe-host)).
  With no adapter archive it injects no hook site: `lazuli-loader` runs the vanilla cases against
  vanilla, and `lazuli-loader+probe` runs `ornithe+probe`'s case with the loader's `mod` line added.
  `equivalent.variant` (`ClientstepEquivalence`) checks a variant against another loader's frozen
  evidence with the server's rules ([cross-loader equivalence](../server-simulation/variants.md#cross-loader-equivalence)):
  the same hash for a loader-neutral case, the same masked hash (`equivalent.<case>.sha256`) for a
  native-era one.
- **Modded scripts (`client-script 2`):** Native-era cases declare `client-script 2` with pinned
  `loader`, `mod`, `mod-seed` and `mod-trace 1` header lines. `ClientstepModTrace` records the
  pinned loader/mod header, a setup registry snapshot (`r` lines for blocks, items, entities and
  tile entities), per-tick tile-entity additions/updates/removals (`te`/`te-` with canonical NBT
  SHA-256) and mod entity NBT hashes (`nbt=`) on `e` lines. `ClientstepChunks` caches StationAPI
  `FlattenedChunk` sections per `ChunkSection` palette/storage/metadata fingerprint so extended
  block IDs (`>= 256`) and vanilla IDs trace cleanly at full speed.

### Beta 1.7.3 client loader-neutrality results

Every loader-neutral variant executes all <!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value --> vanilla client-simulation cases in two isolated
processes (2 official for `jar-mod`, 2 intermediary for `knot`) and diffs the agreed trace against
the frozen vanilla reference.

| Variant | Launch / Twins | 2-Proc MATCH | Byte-identical to vanilla | Divergent cases | Audited hazards |
| --- | --- | --- | --- | --- | --- |
| `modloadermp` | `jar-mod` (`official,official`) | <!-- worldline:value variant.b173.modloadermp.client-simulation.cases -->35<!-- /worldline:value -->/<!-- worldline:value variant.b173.modloadermp.client-simulation.cases -->35<!-- /worldline:value --> | 7/<!-- worldline:value variant.b173.modloadermp.client-simulation.cases -->35<!-- /worldline:value --> (`beds`, `exploring`, `feel-hazards`, `feel-weather-portal`, `fluids`, `portal`, `settings-keys`) | 28/<!-- worldline:value variant.b173.modloadermp.client-simulation.cases -->35<!-- /worldline:value --> | 10 sites |
| `stationapi` | `knot` (`intermediary,intermediary`) | <!-- worldline:value variant.b173.stationapi.client-simulation.cases -->35<!-- /worldline:value -->/<!-- worldline:value variant.b173.stationapi.client-simulation.cases -->35<!-- /worldline:value --> | 4/<!-- worldline:value variant.b173.stationapi.client-simulation.cases -->35<!-- /worldline:value --> (`basics`, `basics-logic-only`, `exploring`, `settings-keys`) | 31/<!-- worldline:value variant.b173.stationapi.client-simulation.cases -->35<!-- /worldline:value --> | 198 sites + 8 archives |
| `forge-1.0.6` | `jar-mod` (`official,official`) | <!-- worldline:value variant.b173.forge-1.0.6.client-simulation.cases -->35<!-- /worldline:value -->/<!-- worldline:value variant.b173.forge-1.0.6.client-simulation.cases -->35<!-- /worldline:value --> | 1/<!-- worldline:value variant.b173.forge-1.0.6.client-simulation.cases -->35<!-- /worldline:value --> (`settings-keys`) | 34/<!-- worldline:value variant.b173.forge-1.0.6.client-simulation.cases -->35<!-- /worldline:value --> | 24 sites |
| `ornithe` | `knot` (`intermediary,intermediary`) | <!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value -->/<!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value --> | <!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value -->/<!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value --> (every headless vanilla client script, `trace 1..5`) | 0/<!-- worldline:value variant.b173.ornithe.client-simulation.cases -->35<!-- /worldline:value --> | 6 sites |

Exact bytecode-verified divergence causes (each case's exact first tick is recorded in its PIN):

- **`modloadermp` (`modloader-b1.7.3` + `modloadermp-client-b1.7.3`):** All 28 divergences have
  the same root cause. `ModLoader-B1.7.3.zip` replaces `EntityItem` (`hl.class`) with a 2011
  recompiled class whose constructor stores `(double) 0.2F` as `0.2000000029802322d`
  (`0x3fc999999fffffff`) instead of Notch's `0.20000000298023224d` (`0x3fc99999a0000000`),
  lowering `motionY` by 1 ULP on the first spawned `EntityItem` (including dispenser-spawned items
  in `gui`). The seven scripts that never spawn an `EntityItem` are byte-identical to vanilla.
- **`stationapi` (`fabric-loader-0.19.3` + `babric-intermediary-b1.7.3` + `stationapi-2.0.0-alpha.6.5`):**
  The 31 divergences split cleanly into two causes, while `basics`, `basics-logic-only`,
  `settings-keys` and the 3,980-tick generated-world walk `exploring` match vanilla byte-for-byte:
  1. **Arsenic texture binders (16 cases, tick 0):** Every `trace 2..5` script diverges at setup on
     `tfx` lines because `station-renderer-arsenic` (`MinecraftMixin#stationapi_stopVanillaTextureBinders`)
     replaces the nine vanilla `TextureFX` binders with Arsenic atlas binders.
  2. **`FlattenedChunk` null-section skylight under elevated roofs (15 cases, ticks 4..7):** Every
     `trace 1` `world flat` script that builds the tick-4 elevated stone platform (`y=82..87`,
     chunk section 5) above the flat ground (`y=0..63`, sections 0..3) leaves section 4 (`y=64..79`)
     unallocated (`null`). `FlattenedChunk.updateHeightMap` only clears skylight on already-allocated
     sections (`if (section != null)`), and `FlattenedChunk.getSavedLightValue` returns
     `Sky.defaultLightValue` (`15`) for `null` sections, altering shaded `World.rand` draws
     (`BlockGrass.updateTick` and mob spawn checks, 4 cases at tick 4) and frame-end lighting-queue
     dirty renderer rebuilds (`renders=`, 11 cases at ticks 6..7).
- **`forge-1.0.6` (`forge-1.0.6-client-b1.7.3` over `modloader-b1.7.3` + `modloadermp-client-b1.7.3`):**
  **Headless boot verdict: succeeds cleanly headless**
  (`CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false`, 35/35 2-process official
  MATCH, zero native LWJGL calls reached). `settings-keys` matches vanilla byte-for-byte; the
  remaining 34 cases diverge due to 2011 MCP/Jad 7-digit float constant truncation in Forge's
  recompiled base classes plus ModLoader's `hl.class`:
  1. `EntityLiving` (`ls.class`) `moveEntityWithHeading`: `0.54600006f -> 0.5460001f` (+1 ULP) and
     `0.16277136f -> 0.1627714f` (+3 ULPs) shifts horizontal ground movement (13 cases).
  2. `EntityLiving` (`ls.class`) `getLook`: `0.017453292f -> 0.01745329f` and
     `3.1415927f -> 3.141593f` shifts angled `getMouseOver` ray-trace hit vectors (4 cases:
     `cov-world-interactions`, `feel-weather-portal`, `gui`, `portal`).
  3. `EntityLiving` (`ls.class`) `onUpdate`: `3.1415927f -> 3.141593f` shifts
     `EntityLiving.renderYawOffset` by 1 ULP on Ghast motion (1 case: `cov-nether-combat`).
  4. `EntityPlayer` (`gs.class`) `dropPlayerItemWithRandomChoice`: `3.1415927f -> 3.141593f` shifts
     dropped `EntityItem` horizontal launch velocity (1 case: `stat-counters`).
  5. Inherited `ModLoader-B1.7.3` `EntityItem` (`hl.class`): 1-ULP `motionY` truncation (15 cases).
- **`ornithe` (`fabric-loader-0.19.3` + `calamus-intermediary-gen2-b1.7.3`):** **35/35 byte-identical
  to frozen vanilla** (`0` divergences across `client-trace 1` through `5`, `0` archive wildcards,
  6 MixinExtras bootstrap sites inside `fabric-loader-0.19.3!mixinextras-fabric-0.5.4.jar`): under
  `KnotClient` and Calamus gen2 remapping every trace equals vanilla on the same JDK. `CrossCheckVariants` (`spawn.b173.ornithe-client-vs-vanilla`)
  compares the variant, which runs on JDK 21, with the official hashes on JDK 21 (`jdk21-hashes.txt`). The Java 8
  hashes of vanilla differ by the `threads` line and by the last bit of some angles ([causes](../cross-jdk-matrix.md)).
  See [Babric and Ornithe lockstep comparison](../babric-vs-ornithe.md#8-client-lockstep-knotclient-comparison).

### First-party client probe variants

| Variant | Case | Twins | Frozen SHA-256 | Surfaces exercised |
| --- | --- | --- | --- | --- |
| `modloadermp+probe` | `probe-surfaces` | `official,official` | `100b8c196d72b006b3739348f0ba5ab1831e83c4dab731daba7d0b834d9df3c1` | Block 210, item 12010, entity 110 (`WorldlineProbeWalker`), tile entity `WorldlineProbeTE` (`GenerateSurface` + placement), block metadata pulses, item damage `0->1->2`, workbench crafting, `EntityRendererProxy` -> `ModLoader.OnTick` -> `OnTickInGame`, mod entity `nbt=` |
| `stationapi+probe` | `probe-surfaces` | `intermediary,intermediary` | `6f427f2465d89740768e7516b9a38ac6d1b4d017127229ee833096f754fbb650` | Extended block 256 in `FlattenedChunk`, item 2258, entity `worldline:probe_walker`, tile entity `worldline:probe_block_entity` (`WorldGenEvent.ChunkDecoration` + placement), block metadata pulses, item damage `0->1->2` (with singleplayer `0xFE` loopback), workbench crafting, mod entity `nbt=` |
| `ornithe+probe` | `probe-surfaces` | `intermediary,intermediary` | `6c9e3392a4dc9fad4bc650f732b06963772b570307453d5a1ff50fcaed2f90f5` | Fabric `main` + `client` entrypoints (`init=1`), `MinecraftTickMixin` tick counter, `ChunkGeneratorMixin` decoration (`WorldlineProbeTE`), block 210 metadata pulses, item 12010 damage `0->1->2` + `ProbePacket` `0xE7` loopback + `GuiIngame` HUD chat lines (`trace 2`), 3x3 workbench crafting of `12010:1:0`, entity 110 (`WorldlineProbeWalker`) `nbt=`, intact vanilla `TextureFX` hashes |
