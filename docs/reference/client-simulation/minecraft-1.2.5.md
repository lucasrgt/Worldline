---
title: Client simulation for Minecraft 1.2.5
description: The 1.2.5 client: trace, run loop, evidence and coverage.
status: stable
since: 2.0
---

# Client simulation for Minecraft 1.2.5

Part of [Client simulation](../client-simulation.md).

## Minecraft 1.2.5 (mod-surface-scoped)

Passing `--game 1.2.5` runs the mod-surface-scoped Minecraft 1.2.5 client lockstep driver
(`oracles/client-simulation/driver125/`) against official `minecraft-1.2.5-client.jar`
(`c1c3740a912ef523a8bd46605ab5708643498330140cba175c7ce6f177e468e1`) and the RetroMCP-recompiled
1.2.5 mapped client (`local/workspaces/1.2.5/minecraft/bin`), with `b1.7.3` remaining the default.
Scope is governed strictly by the bytecode mod-surface census in
[`docs/reference/mod-surface-1.2.5.md`](../mod-surface-1.2.5.md) and
`census/mod-surface/mod-surface-1.2.5.tsv`: vanilla-only audio, music/ambient perception,
standalone menus, and achievement/stats sync (`calling_mods = 0`) are excluded.

```text
java -Xmx1g oracles/client-simulation/ClientLockstep.java --game 1.2.5 verify
java -Xmx1g oracles/client-simulation/ClientLockstep.java --game 1.2.5 connect-verify
CLIENTSTEP_COVERAGE=1 java -Xmx1g oracles/client-simulation/ClientLockstep.java --game 1.2.5 coverage-official
CLIENTSTEP_COVERAGE=1 CLIENTSTEP_COVERAGE_KEEP=1 java -Xmx1g oracles/client-simulation/ClientLockstep.java --game 1.2.5 connect-coverage-official
```

### 1.2.5 trace

The 1.2.5 driver writes `client-trace` 1 to 3 (the script's `trace` key) with the line set of
those levels, changed as follows:

- `config` starts with `game=1.2.5`;
- the `setup` and `t` summaries gain `tiles=<loadedTileEntityList size>` after `entities=`;
- `p` gains `sprint=<0|1>` after `sneak=`, and after `dead=` `food=<level>:<saturation bits>:<exhaustion
  bits>:<timer>`, `xp=<level>:<total>:<bar bits>`, `cap=<disableDamage><flying><allowFlying><creative>`
  (four `0|1` digits) and, with active potions, `fx=<id:amplifier:duration,...>`;
- `te <x> <y> <z> <name> <nbt hash>` for each tile entity that is new or changed, and
  `te- <x> <y> <z>` for each that is gone;
- `e` lines of experience orbs end with `xp=.. age=..`, of thrown potions with `potion=<damage>`, and
  of minecarts with `type=.. fuel=..`;
- from level 2, with `render frames`, `rf ents=<n> tiles=<n>` counts what the frame rendered, and `cam` has no
  `hurt=` field; from level 3, the `a` animation lines carry `head=`;
- `d` digests add `biomes=<sha256>` of the chunks' biome arrays.

`contracts/formats/client-trace.format` lists these lines as the blocks labelled `125`.

### 1.2.5 determinism neutralizations

Each is declared as a `hazard.N` (or `jvm.options`) line in
`evidence/1.2.5/vanilla/client-simulation/PIN`, as the 1.2.5 server, wire and saves PINs declare theirs.

- Every 1.2.5 twin JVM runs with `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2` (every identity
  hash is 1). `World.scheduledTickSet` stays the game's `HashSet` of `NextTickListEntry`; its bins
  turn into trees whose equal hashes are ordered by identity hash, so this makes the tie-break the
  same in all four processes. No game collection is replaced.
- `ClientstepRewriter` adds `Comparable<Self>` to `ChunkCoordIntPair` (`sj`), the same compareTo
  over `(x, z)` the 1.2.5 `LockstepAgent` `comparable` policy writes. `hashCode` and `equals` are
  untouched. The client's `PlayerUsageSnooper` is only started by `Minecraft.startGame`
  (`func_52004_D`), which the headless boot does not make, so it needs no hook.
- `ClientstepBoot` waits for `ThreadedFileIOBase.threadedIOInstance.waitForFinish()` after each
  world load and before the trace ends, and `ClientstepMain` drains it after each singleplayer tick;
  `AnvilChunkLoader.writeNextIO()` pops chunks before disk write finishes, so per-tick draining
  avoids unload-reload races across long teleport paths while fixing the timing to one the real
  client can have.
- `ClientstepBuild` extracts `argo/**/*.class` from RetroMCP's `deobfuscated.jar` beside mapped
  resources because RetroMCP omits `argo` from `minecraft/bin`.

### 1.2.5 run loop

One driver iteration is one 1.2.5 frame with exactly one tick. In 1.2.5 `Minecraft.run` only wraps
the loop; each frame is `Minecraft.runGameLoop`. The driver makes the same calls in the same order
as the b1.7.3 driver (section Run loop), checked against the 1.2.5 RetroMCP sources and the official
1.2.5 client JAR:

- before the tick: `AxisAlignedBB.clearBoundingBoxPool`, `Vec3D.initialize`, the queued inputs,
  `isGamePaused`, `ticksRan + 1`, `Minecraft.runTick`;
- after it (`ClientstepMain.frameEnd`, `Minecraft.java:589-651`): `RenderBlocks.fancyGrass`,
  `SoundManager.setListener`, one `World.updatingLighting` drain, `Display.update` (the input poll;
  with F7 held vanilla moves it after the toast, and the driver does too), third person off inside
  an opaque block (`thirdPersonView = 0`, an int in 1.2.5), `PlayerController.setPartialTime(0)`
  and the vanilla `EntityRenderer.updateCameraAndRender(0)`, `GuiAchievement.updateAchievementWindow`
  and `screenshotListener`.

The window is 854 x 480 (`Minecraft.startMainThread`, `Minecraft.java:1743-1746`), so the GUI scale
is 2 and GUI clicks invert `GuiScreen.handleMouseInput` to window pixels. The frame is the whole
vanilla `updateCameraAndRender`: the lightmap, the mouse look, `renderWorld` (`ActiveRenderInfo`,
`setCurrentChunkOver` at the camera, `EntityRenderer.java:714`, the frustum, renderer updates,
sky, clouds, `renderEntities` with the tile-entity renderers, whose mob spawner renderer creates its
display entity, `TileEntityMobSpawnerRenderer.java:15`, particles, `drawSelectionBox`, which sets
the targeted block's bounds, `RenderGlobal.java:1269`, weather and the hand), the overlay and the
open screen's `drawScreen` at the polled pointer (`GuiIngameMenu.drawScreen` quick-saves the level).
`turn` is mouse motion handed over by the poll and applied by the frame's mouse look (at the
default sensitivity the factor is exactly 1); `hover` moves the pointer with an LWJGL motion event.
`rejoin` clicks through the pause menu, the title screen and the world list over four ticks
(`GuiIngameMenu`, `GuiMainMenu`, `GuiSelectWorld`, `GuiSlot.drawScreen`), and flat worlds load
through `Minecraft.startWorld` with the flat save format, as generated ones do; the client's
spawn preload is vanilla (`Minecraft.preloadWorld` inside `changeWorld`). A 1.2.5 script may not
use seed 0: `GuiCreateWorld` keeps its random seed when the seed parses to 0.

1.2.5 differences the census records:

- `Minecraft.runTick` calls `World.tick` on the singleplayer world; packets are processed in
  `WorldClient.tick`, which a singleplayer client never has;
- hunger and sprint run inside `runTick` (`FoodStats` in the player update; sprint from the
  double-tapped forward key, `KeyBinding` state set from the polled key events), and the held
  right button (`Mouse.isButtonDown(1)`, eating and bows, `Minecraft.java:1211-1240`) reads the
  polled button state;
- `Profiler` sections wrap the loop; they time only the F3 profiler chart, off unless F3 and the
  chart are both on, and the driver skips them;
- the 1.2.5 sound boundary never loads a sound library (`SoundManager.loaded` stays false), so the
  vanilla music countdown and listener return at once; sounds are recorded by name.

`census/run-loop/run-loop-census-1.2.5.tsv` is the 1.2.5 census: every call and field write of
`Minecraft.run`, `Minecraft.runGameLoop`, `Minecraft.runTick`, `EntityRenderer.updateCameraAndRender`
and `EntityRenderer.renderWorld` in the official 1.2.5 client JAR, in RetroMCP 1.2.5 names, plus
every vanilla method a `driver125` boundary overrides, with one status column (`clientstep`).
`RunLoopCensusCheck` checks it in the default gate as it checks the b1.7.3 census, against the
1.2.5 JAR and `local/workspaces/1.2.5/conf/mappings.tiny` when they are present.

### Frozen 1.2.5 scripts (`evidence/1.2.5/vanilla/client-simulation/`)

Bound in schema-2 `evidence/1.2.5/vanilla/client-simulation/PIN` (all <!-- worldline:value manifest.125.vanilla.client-simulation.headless -->28<!-- /worldline:value --> headless and <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->7<!-- /worldline:value --> connect
scripts verified 4/4 MATCH: 2 official + 2 mapped headless JVMs, `-Xmx1g`, max 2 concurrent game
processes; connect mode pairs the client with the untouched 1.2.5 official server via
`oracles/client-simulation/server125/ClientstepServer125.java`):

| Script | Mod-used 1.2.5 surfaces exercised | Frozen SHA-256 |
| --- | --- | --- |
| `basics-125` | Movement, sprinting, digging, Anvil `y > 128`, `FoodStats`, XP orbs/levels, `PotionEffect`, `PlayerCapabilities`, `ItemMap`/`MapData`/`WorldSavedData`, multi-pass/3D items, `GuiIngame`, Anvil rejoin | `c142df78556b1d6e54d6be1d562a8ac02228006decefc318f56b09d40a305f0e` |
| `blocks-tesr-fx-125` | `RenderBlocks`, `ColorizerFoliage`, TESRs (chest, enchanting table, sign, mob spawner, moving piston), redstone/pistons, `RenderGlobal.playRecord`, `Explosion`, `EffectRenderer` (`EntityFlameFX`, `EntityReddustFX`, `EntitySpellParticleFX`) | `49148ad1f9a0dae6ed0411359cd438e41dbfc6a3a33803117d5ad14529e3399f` |
| `containers-gui-125` | `GuiInventory` 2x2 craft + tooltips (`EnumRarity`, `Item.addInformation`, `ChestItemRenderHelper`, `RenderItem`), `GuiCrafting`, `GuiChest` + `InventoryLargeChest` + `ModelChest`, `GuiFurnace` + `SlotFurnace`, `GuiDispenser`, `GuiEnchantment` + `EnchantmentNameParts` + `ModelBook` + NBT, `GuiBrewingStand` | `0175b4342ac8bb77475d5024219fd36bbe13463a81c133932ca51796e9209ab4` |
| `cov-blocks-nature-fx-125` | Cocoa, vines, farmland/crops, mushrooms, lilies, snow/ice, biome particles | `116ac176caaca491b4cbfa2f8839ade391806924f1e39b6bc488eaf86245d69b` |
| `cov-blocks-redstone-125` | Redstone dust junctions, torches, repeaters, pistons, pressure plates, doors, TNT | `f5f63c399fceef395cb466c196a8430fea5657364c3ce780eea6ffb8e18e7f38` |
| `cov-blocks-tail-125` | Trapdoors, fence gates, ladders, slabs/stairs, sand/gravel fall, beds, fire | `39bc7ac077d52a6e681337911c8eedf036800525d516217ffc78d23c72d2d2f2` |
| `cov-blocks-tail2-125` | Nether portal ignition, chests/large chests, detector/powered rails, rejoin | `459902804704ac5c3e143949f87fcdfbd0c6c0077e57dde4b0e73997519da5b1` |
| `cov-brewing-gui-tail-125` | `PotionHelper` ingredient chains, `TileEntityBrewingStand`, `GuiBrewingStand` shift-clicks | `c4c78a972262e85b5e4ad60234c68b1494851eff5a7be9569840d126f90a5c6d` |
| `cov-community-gaps-125` | `ItemRecord` tooltip, potion status icons, `F5` `ItemTool.isFull3D`, `F2` `ScreenShotHelper`, bed sleep/wake UI | `20e145fd9e74b32c2635e07f1d450e6fa65ba68436fb480cd22483843d37ddde` |
| `cov-creative-containers-125` | `PlayerControllerCreative`, `GuiContainerCreative`, `ContainerCreative`, armor/crafting slots | `a77ef57a0f4237047719880d2d7029ce55b6a208013983d886c8257b02a547e8` |
| `cov-end-mechanics-125` | `EntityDragon` phases/damage, `EntityEnderCrystal`, `BlockDragonEgg`, `EntityXPOrb`, `GuiWinGame` | `290d533674b76ee61c49b97774a73374f98af38ec5d50e6ffb85c2aed327a72e` |
| `cov-entities-ai-125` | New 1.x AI tasks (`PathNavigate`, melee/ranged/panic/tempt), wolves, mobs | `1fb89423009d3af22af6103dc1588d074e9efc8111303595be88cb7a7237da0c` |
| `cov-gameplay-tail-125` | `PlayerControllerSP`, tool tiers, bow draw/arrows, fishing hook, eating/food | `949ea23f2e786cb2581f44a5a06e9783a837a4a431c34cea163cbe7e0273d28a` |
| `cov-gameplay-tail2-125` | Enchantment table level/lapis/book clicks, anvil height lighting, weather | `a6416abb4c1e2ab1f11672a23191058da9280dc068d13d300821c77e9aa92444` |
| `cov-gameplay-tail3-125` | Dispenser matrix, redstone decay, fluid spread, rails, `VillageCollection`/`VillageSiege` | `5e1f2dc487868e785d88a5bf5565633cc91f043d64fc20eb720ba405084e0013` |
| `cov-gui-menus-125` | `GuiMainMenu`, `GuiOptions`, `GuiAchievements`, `GuiSlot`, `GuiSlotServer` (`127.0.0.1:1`), `GuiTextField` | `ed19bb85b040f7c130bf027205c3e9dc2dc3fbc2f98dffaf1051c820f7d2c42c` |
| `cov-last-look-around-125` | A small room at the bottom of the world: a new look every tick, so the exact end of each ray is recorded, then TNT that throws animals around | `f972660189ecf2388ee8b75f620b983d3359d8f41266cb749324205b35db2273` |
| `cov-mechanisms-vehicles-125` | Minecart furnace/chest/rider physics, boats, dispensers, pressure-activated tracks | `e88129dfd8244a50855437528bf20619c919c2bc0cec7525f012f4b7b4893e92` |
| `cov-nether-fortress-125` | `ChunkProviderHell`, `ComponentNetherBridge*`, `EntityBlaze`, `EntityMagmaCube` | `c10caa8a92cdaf339be2b44ee7a10b987a7c68f6778793109d41b2d7bd52ee97` |
| `cov-potions-entities-tail-125` | `PotionHelper` extended splash chains, `EntityOcelot` tempt/tame/breed, wolves, cows | `8d9ed1f3fac4b4206e773e2bce270fb8e6259ac8561e3279c9fe1a4ccb2e14bb` |
| `cov-structures-tail-125` | `StructureStronghold*` library/portal room, mineshafts, `ComponentStronghold*` | `8116e8d1cfc6ce5b4d323f41a84f66d68bab510692242a71ac3cb542b9c89118` |
| `cov-village-125` | Seed 5 villages, door registration, villager mating, `EntityAIPlay`, `VillageSiege` | `b424615f95e3cd093f150fe139e6309ef1d708d35e1775eb28f9030989822d94` |
| `cov-village-components-125` | `ComponentVillageHall`, `WoodHut`, `House4_Garden`, church, smithy, farm pieces | `76c3c317b10ca1ca15b2b5d947b7eb9e48911095d4c72fed181f6bed136d2ebc` |
| `cov-world-dimensions-125` | Overworld Eye of Ender, Nether (`WorldProviderHell`, `Teleporter`), End (`ChunkProviderEnd`, `EntityEnderCrystal`) | `4518d3b51e600b4078947aa73b487cf9834d0c60d8a828d04cfa2618d2f4abf0` |
| `cov-worldgen-structures-125` | `ChunkProviderGenerate`, caves/ravines, swamps, jungles, dungeons, strongholds | `e44e24dd84d53d69074e427b08cd905fce7748ea01d64857c8a23d9781fdb1b1` |
| `entities-anim-render-125` | Mod-referenced 1.2.5 models, renderers, `RenderBiped`, `PathNavigate`/AI, `EntitySheep` grazing/dye/shear, projectiles (`EntityArrow`, `EntityThrowable`, `EntityPotion`), `GuiButton`/`GuiGameOver` respawn | `4d5d683fe26ef2b7de64366ce9fb687bf1d495dd3b616b7faabf8a8a5290b3ac` |
| `generated-world-125` | Generated Anvil world (`WorldChunkManager`, `BiomeGenBase`, `GenLayer`, `ChunkProviderGenerate`), sky/clouds/moon phase, rain/thunder/lightning, real Anvil region save/rejoin | `af4e2dc8a97597ba1fb8cf127c6371d78fc56f4d3f2f06580149b52c29593643` |
| `minecarts-rails-125` | `BlockRail`, `RailLogic`, normal/chest/furnace `EntityMinecart`, `ModelMinecart`, `RenderMinecart`, powered/detector/curved/sloped rails, riding | `6ecec2825585b80cbaea552c6a63c97361f9aee50a10356f0814a8e005712274` |
| `sound-wheel-125` | `observe-sound-params` (`se` volume/pitch), hotbar scroll wheel, post-focus swing/dig, movement step sounds | `8e821e9f1b6adf52c57777f94565ce52f1a4be4a7afbcda3c43f3f8340b0b18a` |
| `connect/mp-community-gaps-125` | `GuiChat` link click (`GuiChatConfirmLink` / `GuiConfirmOpenLink` / `GuiYesNo`), clipboard copy, peer bed orientation | `7a853d433a2344f2a1d1012a00cab9d79d09ed28b3787b6bdb0520de0e9c6757` |
| `connect/mp-nether-world-125` | `WorldClient`, `Packet9Respawn`, `Packet54PlayNoteBlock`, `Packet61DoorChange`, `Packet39AttachEntity`, `Packet131MapData`, `Packet25EntityPainting`, `Packet60Explosion` | `fb6d01a3382373f0b5cb67b7446bea5925244b2c4dd5f9a706dadeef8e338cae` |
| `connect/mp-packets-entities-125` | `NetClientHandler` Protocol 29 mob/object/experience/effect/weather/health/velocity/equipment packets | `035bc4575c3b1c250862860787145d6b268a418d1f771d2645861db95639e4aa` |
| `connect/mp-peer-creative-125` | `EntityOtherPlayerMP`, peer animations, `PlayerControllerMP` creative inventory packets | `571379b401460edde16eed5679f35056fd00851a63b3363040747dfde5ae6934` |
| `connect/mp-tail-125` | `GuiSleepMP`, `GuiEditSign` (`Packet130`), container window updates, sprint/sneak/block actions | `76c19157ee52e979aa24c47b527306c4e88d38c07e60ba2e0b243f93f372d37a` |
| `connect/mp-tail2-125` | `PlayerControllerMP` survival dig/break + creative delay/drop, `GuiChat` tab/history/scroll, `GuiGameOver` respawn, Nether portal entry | `097c1709a37c0f4e2882622e0a742cd8f403a3d68342b0088599b8c9add9e93f` |
| `connect/mp-world-windows-125` | `GuiConnecting`, `GuiDownloadTerrain`, chest/furnace/dispenser/enchanting/brewing MP windows | `24eb2c36910581e305aa5c4410274a14fd88574cbeb0778230a18e1dc8fff850` |

### Official 1.2.5 client JAR coverage (JaCoCo 0.8.12, 6 baseline runs -> <!-- worldline:value manifest.125.vanilla.client-simulation.cases -->35<!-- /worldline:value --> merged runs)

| Category | Classes | Instructions BEFORE -> AFTER | Branches BEFORE -> AFTER | Methods BEFORE -> AFTER |
| --- | ---: | --- | --- | --- |
| `gl` | <!-- worldline:value cov.125.client.cat.gl.classes -->21<!-- /worldline:value --> | `172/2,940` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.gl.instructions.comma_compact -->208/3,101<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.gl.instructions.pct -->6.7%<!-- /worldline:value -->) | `9/212` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.gl.branches.comma_compact -->11/218<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.gl.branches.pct -->5.0%<!-- /worldline:value -->) | `18/91` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.gl.methods.comma_compact -->21/94<!-- /worldline:value --> |
| `library` | <!-- worldline:value cov.125.client.cat.library.classes -->42<!-- /worldline:value --> | `540/3,954` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.library.instructions.comma_compact -->0/2,830<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.library.instructions.pct -->0.0%<!-- /worldline:value -->) | `36/269` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.library.branches.comma_compact -->0/202<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.library.branches.pct -->0.0%<!-- /worldline:value -->) | `22/246` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.library.methods.comma_compact -->0/208<!-- /worldline:value --> |
| `logic` | <!-- worldline:value cov.125.client.cat.logic.classes -->694<!-- /worldline:value --> | `117,621/241,540` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.instructions.comma_compact -->204,399/240,293<!-- /worldline:value --> (48.7% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.instructions.pct -->85.1%<!-- /worldline:value -->) | `9,333/23,845` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches.comma_compact -->17,477/23,886<!-- /worldline:value --> (39.1% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches.pct -->73.2%<!-- /worldline:value -->) | `3,257/5,725` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.methods.comma_compact -->4,880/5,741<!-- /worldline:value --> |
| `network` | <!-- worldline:value cov.125.client.cat.network.classes -->89<!-- /worldline:value --> | `393/12,883` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.instructions.comma_compact -->8,912/12,985<!-- /worldline:value --> (3.1% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.instructions.pct -->68.6%<!-- /worldline:value -->) | `6/843` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.branches.comma_compact -->454/843<!-- /worldline:value --> (0.7% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.branches.pct -->53.9%<!-- /worldline:value -->) | `3/639` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.methods.comma_compact -->463/656<!-- /worldline:value --> |
| `render` | <!-- worldline:value cov.125.client.cat.render.classes -->150<!-- /worldline:value --> | `49,201/79,540` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.instructions.comma_compact -->71,397/81,646<!-- /worldline:value --> (61.9% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.instructions.pct -->87.4%<!-- /worldline:value -->) | `2,076/3,885` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.branches.comma_compact -->3,014/3,905<!-- /worldline:value --> (53.4% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.branches.pct -->77.2%<!-- /worldline:value -->) | `545/742` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.methods.comma_compact -->676/743<!-- /worldline:value --> |
| `sound` | <!-- worldline:value cov.125.client.cat.sound.classes -->80<!-- /worldline:value --> | `63/43,482` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.sound.instructions.comma_compact -->63/43,491<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.sound.instructions.pct -->0.1%<!-- /worldline:value -->) | `0/4,174` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.sound.branches.comma_compact -->0/4,174<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.sound.branches.pct -->0.0%<!-- /worldline:value -->) | `3/913` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.sound.methods.comma_compact -->3/914<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.125.client.all.classes -->1,076<!-- /worldline:value -->** | **<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.all.instructions.comma_compact -->284,979/384,346<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.all.instructions.pct -->74.1%<!-- /worldline:value -->)** | **<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.all.branches.comma_compact -->20,956/33,228<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.all.branches.pct -->63.1%<!-- /worldline:value -->)** | **<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.all.methods.comma_compact -->6,043/8,356<!-- /worldline:value -->** |
| **`mod-used` (census)** | **<!-- worldline:value cov.125.client.mod_used.classes -->204<!-- /worldline:value -->** | **`93,907/150,501` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.mod-used.instructions.comma_compact -->128,922/151,204<!-- /worldline:value --> (62.4% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.mod-used.instructions.pct -->85.3%<!-- /worldline:value -->)** | **`6,224/12,595` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.mod-used.branches.comma_compact -->9,659/12,986<!-- /worldline:value --> (49.4% -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.mod-used.branches.pct -->74.4%<!-- /worldline:value -->)** | **`2,080/2,903` -> <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.mod-used.methods.comma_compact -->2,652/2,975<!-- /worldline:value -->** |

Headless alone (<!-- worldline:value manifest.125.vanilla.client-simulation.headless -->28<!-- /worldline:value --> runs) covers `logic` `199,034 / 240,293` (82.8%) instructions and
`16,931 / 23,886` (70.9%) branches (`network` 8.3% instructions / 5.2% branches). Adding the <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->7<!-- /worldline:value -->
connect runs brings `logic` to <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.instructions.comma -->204,399 / 240,293<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.instructions.pct -->85.1%<!-- /worldline:value -->) instructions and <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches.comma -->17,477 / 23,886<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches.pct -->73.2%<!-- /worldline:value -->)
branches (<!-- worldline:value cov.125.client.cat.logic.reach_branches -->17,477 / 23,304<!-- /worldline:value --> = **<!-- worldline:value cov.125.client.cat.logic.reach_branches.pct -->75.0%<!-- /worldline:value -->** after subtracting the <!-- worldline:value cov.125.client.cat.logic.dead_b -->582<!-- /worldline:value --> dead `logic` branches verified by
`UnreachableLedgerCheck --strict` in `census/unreachable/unreachable.tsv`), and `network` to
<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.instructions.comma -->8,912 / 12,985<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.instructions.pct -->68.6%<!-- /worldline:value -->) instructions and <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.branches.comma -->454 / 843<!-- /worldline:value --> (<!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.branches.pct -->53.9%<!-- /worldline:value -->) branches:

- Controllers & MP runtime: `PlayerControllerSP` 414/426 instr, 31/44 br; `PlayerControllerCreative`
  129/178 instr, 5/14 br; `PlayerControllerMP` 676/740 instr, 45/70 br; `NetClientHandler`
  2,410/2,839 (84.9%) instr, 162/255 br; `WorldClient` 343/534 instr, 27/62 br;
  `EntityClientPlayerMP` 486/512 instr, 49/58 br; `EntityOtherPlayerMP` 336/401 instr, 20/36 br.
- 1.x containers, brewing & GUI screens: `GuiEnchantment` 821/821 instr, 53/56 br;
  `ContainerEnchantment` 481/575 instr, 64/86 br; `ContainerCreative` 830/841 instr, 45/48 br;
  `GuiContainerCreative` 435/528 instr, 48/74 br; `TileEntityBrewingStand` 502/568 instr, 71/106 br;
  `PotionHelper` 934/1,243 instr, 95/168 br; `GuiWinGame` 618/745 instr, 21/32 br; `GuiChat`
  471/557 instr, 44/64 br; `GuiSlotServer` 264/368 instr, 13/40 br.
- Particles, entities & structures: `EffectRenderer` 609/649 instr, 46/52 br (`EntityFX` 548/552,
  `EntitySpellParticleFX` 198/200, `EntityEnchantmentTableParticleFX` 235/263, `EntityCrit2FX`
  166/172, `EntityHugeExplodeFX` 99/99, `EntityLargeExplodeFX` 339/340); `EntityDragon`
  2,114/2,483 instr, 117/172 br; `VillageCollection` 514/522 instr, 80/86 br; `EntityIronGolem`
  437/527 instr, 21/34 br; `EntityMinecart` 2,556/3,601 instr, 179/330 br; `BlockRedstoneWire`
  1,363/1,502 instr, 167/228 br; `BlockPistonBase` 1,084/1,272 instr, 133/211 br.

Remaining uncovered official 1.2.5 client code falls into clear buckets:

- **Dead code proven in `unreachable.tsv` (<!-- worldline:value unreachable.125.client.dead_branches -->770<!-- /worldline:value --> branches / <!-- worldline:value unreachable.125.client.dead_methods -->180<!-- /worldline:value --> methods total; <!-- worldline:value cov.125.client.cat.logic.dead_b -->582<!-- /worldline:value --> branches / <!-- worldline:value cov.125.client.cat.logic.dead_m -->91<!-- /worldline:value -->
  methods in `logic`):** closed-JAR RTA and bytecode constant proofs (`ChunkProviderLoadOrGenerate`
  84, `EntityRenderer` 22, `Entity` 21, `Minecraft` 17, `LongHashMapEntry` 14, `IntHashMapEntry`
  14, `ChunkProviderEnd` 11, `ComponentStrongholdRightTurn` 10, `World` 8, `ChunkProviderHell` 7,
  `MapGenRavine` 7, `WorldGenBigTree` 7, etc.).
- **Render-only code categorized in `logic`:** `EntityRenderer` non-dead camera/fog/weather draw
  branches (86), `BlockChest.getBlockTexture` (`sn#d`, 90/90 branches — chests use render type 22
  `TileEntityChestRenderer`, never `RenderBlocks.renderStandardBlock`), and UI draw/scroll loops
  (`GuiIngame` 41, `GuiSlot` 38, `GuiAchievements` 36, `GuiSlotServer` 27).
- **Audio & display boundaries:** `sound` (`0 / 4,174` branches, requires real OpenAL /
  `SoundSystem` loading, excluded headless) and `gl` (`11 / 218`, LWJGL/applet/canvas plumbing).
- **Non-simulation entry points & legacy paths in `logic`:** `Minecraft` window loop/debug/OS
  plumbing (`runGameLoop` 58, `displayDebugInfo` 22, `toggleFullscreen` 16, crash/resource helpers,
  255 non-dead missed), `TerrainTextureManager` (94, offline isometric map applet),
  `EntityAnimal` non-AI fallback (56, overridden away because every concrete `EntityAnimal` returns
  `isAIEnabled() == true`), `PotionHelper` unused DSL bitmask operators (56), `AnvilSaveConverter`
  (40) + `ChunkLoader` (30) McRegion-to-Anvil converters covered by `1.2.5/vanilla/saves`, and
  headless boundaries (`StatFileWriter` 45, `Profiler` 41, `GameSettings.loadOptions` 51,
  `LoadingScreenRenderer` 16, `Timer` 14).

### RetroMCP 1.2.5 twin-comparison notes

- **FP NaN-flip sites, fixed:** the unpatched RetroMCP decompile flipped NaN behaviour at 106 1.2.5
  client sites (46 classes, 56 methods; 197 sites with the server). The 1.2.5 workspaces are
  rebuilt with the patched decompiler, and the `Mc125Smoke.java audit` count is 0
  ([recompile defects](../../concepts/recompile-defects.md)), so NaN operands no longer split the twins.
- **`TextureFlamesFX.onTick()` float reassociation, fixed:** official `nh.a()` divides by
  `(float)var3 * 1.0600001F`. The unpatched RetroMCP 1.2.5 decompile wrote
  `(float)var3 * 0.1F * 0.1F * 106.0F` (three left-associative `fmul`s, a 1-ULP difference that
  could change an `(int)` pixel byte). The patched decompiler keeps the parentheses,
  `(float)var3 * (0.1F * 0.1F * 106.0F)`, which `javac` folds to the official constant, so both
  `TextureFlamesFX` instances (`fire-0`, `fire-1`) are in the `tfx` digests and match 4/4 like the
  other seven animations.
