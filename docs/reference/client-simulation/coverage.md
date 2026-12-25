---
title: Client simulation coverage
description: Which branches of the Beta 1.7.3 client the cases run, by round of cases.
status: stable
since: 2.0
---

# Client simulation coverage

Part of [Client simulation](../client-simulation.md).

## Coverage

`CLIENTSTEP_COVERAGE=1` runs the first official process of every script under the JaCoCo 0.8.12
agent (`local/jacoco/`, as for the server oracle; never committed). The launcher dumps every game
class exactly as it defined it (`-Dclientstep.dump`), so execution data matches the rewritten
bytes; classes that never loaded are analysed from the JAR so the totals cover every class in the JAR (717 have code).
The agent does not change the trace: covered runs still produce the frozen hashes. Output:
`.worldline/clientstep/coverage/` with the `.exec` files, HTML and XML reports and
`classes.tsv` (category, RetroMCP name, official name, covered and total instructions, branches,
methods per class).

Classes are categorised by RetroMCP name (`runner/ClientstepCategory.java`); every
class not matched is game logic:

- **render**: names starting with `Render` (including `RenderGlobal`, `RenderEngine`,
  `RenderBlocks`, `RenderManager` and every entity renderer), `Model`, `Tessellator`,
  `WorldRenderer`, `ItemRenderer`, `MapItemRenderer`, `FontRenderer`, `Frustrum`,
  `ClippingHelper`, `TileEntity*Renderer`, `Texture` (texture packs and animations),
  `ImageBuffer`, `ThreadDownloadImage`, the particle classes (`EntityFX` and its
  `Entity*FX` subclasses), `EffectRenderer`, `ScreenShotHelper`, `ScaledResolution`,
  `PlayerControllerTest`;
- **gl** (window, applet, OpenGL and launcher plumbing): `GLAllocation`, `OpenGlCapsChecker`,
  `OpenGlHelper`, `GameWindowListener`, `Canvas*`, `IsoImageBuffer`, `PanelCrashReport`,
  `MinecraftApplet*`, `MinecraftImpl`, `ThreadSleepForever`, `ThreadDownloadResources`,
  `ThreadCheckHasPaid`, `ThreadRunIsoClient`, `MouseHelper`, `GuiParticle`, `Particle`;
- **sound**: `Sound*`, `CodecMus`, `MusInputStream`;
- **sound** also holds the bundled JOrbis (`com/jcraft/**`) and paulscode (`paulscode/**`)
  libraries; **library** is the bundled JSON parser (`J_*`);
- **network** (unreachable in singleplayer): `Packet*`, `NetHandler`, `NetClientHandler*`,
  `NetworkManager`, `NetworkReader`, `NetworkWriter`, `NetworkMasterThread`, `Thread*Connect*`,
  `ThreadMonitorConnection`, `WorldClient`, `EntityClientPlayerMP`, `EntityOtherPlayerMP`,
  `PlayerControllerMP`, `GuiConnecting`, `GuiDownloadTerrain`, `GuiMultiplayer`,
  `GuiConnectFailed`, `GuiSleepMP`, `StatsSyncher`, `ThreadStatSyncher`.

`EntityRenderer` is counted as logic: `getMouseOver` and `updateRenderer` run every tick and
decide the click target and rain particles.

Merged over the official client JAR (`CLIENTSTEP_COVERAGE=1 ... verify`) across the 22 baseline
scripts (BEFORE) vs all 28 scripts including the six `cov-*` `client-trace 3` scripts (AFTER):

| Category | Classes (`ClientstepCoverage`) | Instructions BEFORE -> AFTER | Branches BEFORE -> AFTER | Methods BEFORE -> AFTER |
| --- | --- | --- | --- | --- |
| logic | 406 | 89736 -> 99381 / 142131 (63.1% -> 69.9%) | 7911 -> 9146 / 14138 (56.0% -> 64.7%) | 2226 -> 2364 / 3370 |
| render | 104 | 33688 -> 37771 / 58309 (57.8% -> 64.8%) | 1453 -> 1613 / 2896 (50.2% -> 55.7%) | 313 -> 319 / 509 |
| gl | 17 | 130 -> 130 / 2677 (4.9%) | 3 -> 3 / 188 (1.6%) | 13 -> 13 / 79 |
| sound | 71 | 26 -> 26 / 37375 (0.1%) | 0 -> 0 / 3281 (0.0%) | 1 -> 1 / 783 |
| network | 75 | 0 -> 0 / 9866 (0.0%) | 0 -> 0 / 550 (0.0%) | 0 -> 0 / 518 |
| library | 44 | 798 -> 958 / 4745 (16.8% -> 20.2%) | 54 -> 84 / 440 (12.3% -> 19.1%) | 28 -> 32 / 259 |

Over the full JaCoCo XML (`report.xml`, 417 `logic` classes including every `<class>` entry):
logic instructions rose from 90617 to 100422 / 142749 (**63.5% -> 70.3%**), lines from 14568 to
16022 / 23004 (**63.3% -> 69.6%**), and branches from 7960 to 9225 / 14220 (**56.0% -> 64.9%**,
+1,265 branches).

### Targeted coverage themes (official JAR, JaCoCo 0.8.12, 22 vs 28 scripts)

Per target class family (official JAR `report.xml`, lines and branches):

| Family (classes) | Lines BEFORE | Lines AFTER | Branches BEFORE | Branches AFTER |
| --- | --- | --- | --- | --- |
| Redstone & Pistons (24) | 826/1711 (48.3%) | 1491/1711 (87.1%) | 430/1414 (30.4%) | 1000/1414 (70.7%) |
| Wolves & Taming (1) | 137/268 (51.1%) | 219/268 (81.7%) | 98/238 (41.2%) | 167/238 (70.2%) |
| Ghast, Fireballs & Nether/Slime (5) | 222/401 (55.4%) | 326/401 (81.3%) | 113/196 (57.7%) | 146/196 (74.5%) |
| Minecarts, Rails & Vehicles (8) | 588/1055 (55.7%) | 843/1055 (79.9%) | 332/857 (38.7%) | 595/857 (69.4%) |
| Mob AI & Projectiles (22) | 1401/1806 (77.6%) | 1524/1806 (84.4%) | 623/900 (69.2%) | 701/900 (77.9%) |

Key target classes (official JAR `report.xml`):

| Class | Lines BEFORE | Lines AFTER | Branches BEFORE | Branches AFTER |
| --- | --- | --- | --- | --- |
| `BlockRedstoneWire` | 93/176 (52.8%) | 175/176 (99.4%) | 45/214 (21.0%) | 166/214 (77.6%) |
| `BlockRedstoneTorch` | 66/92 (71.7%) | 92/92 (100.0%) | 27/90 (30.0%) | 78/90 (86.7%) |
| `BlockRedstoneRepeater` | 48/114 (42.1%) | 99/114 (86.8%) | 24/97 (24.7%) | 68/97 (70.1%) |
| `BlockPistonBase` | 61/213 (28.6%) | 191/213 (89.7%) | 46/207 (22.2%) | 145/207 (70.0%) |
| `BlockPistonExtension` | 6/92 (6.5%) | 60/92 (65.2%) | 0/32 (0.0%) | 23/32 (71.9%) |
| `BlockPistonMoving` | 4/69 (5.8%) | 50/69 (72.5%) | 0/38 (0.0%) | 18/38 (47.4%) |
| `TileEntityPiston` | 0/74 (0.0%) | 53/74 (71.6%) | 0/28 (0.0%) | 18/28 (64.3%) |
| `BlockButton` | 54/144 (37.5%) | 118/144 (81.9%) | 31/138 (22.5%) | 94/138 (68.1%) |
| `BlockLever` | 68/116 (58.6%) | 105/116 (90.5%) | 43/140 (30.7%) | 108/140 (77.1%) |
| `BlockTrapDoor` | 34/72 (47.2%) | 56/72 (77.8%) | 14/56 (25.0%) | 38/56 (67.9%) |
| `BlockDoor` | 65/94 (69.1%) | 79/94 (84.0%) | 47/84 (56.0%) | 60/84 (71.4%) |
| `BlockPressurePlate` | 54/74 (73.0%) | 65/74 (87.8%) | 27/44 (61.4%) | 35/44 (79.5%) |
| `BlockNote` | 24/30 (80.0%) | 30/30 (100.0%) | 9/20 (45.0%) | 16/20 (80.0%) |
| `BlockDispenser` | 99/116 (85.3%) | 108/116 (93.1%) | 42/76 (55.3%) | 44/76 (57.9%) |
| `BlockTNT` | 19/32 (59.4%) | 30/32 (93.8%) | 10/20 (50.0%) | 16/20 (80.0%) |
| `EntityTNTPrimed` | 0/47 (0.0%) | 43/47 (91.5%) | 0/8 (0.0%) | 6/8 (75.0%) |
| `EntityWolf` | 137/268 (51.1%) | 219/268 (81.7%) | 98/238 (41.2%) | 167/238 (70.2%) |
| `EntityGhast` | 70/88 (79.5%) | 85/88 (96.6%) | 39/54 (72.2%) | 47/54 (87.0%) |
| `EntityFireball` | 0/144 (0.0%) | 89/144 (61.8%) | 0/56 (0.0%) | 25/56 (44.6%) |
| `EntitySlime` | 79/83 (95.2%) | 79/83 (95.2%) | 41/48 (85.4%) | 41/48 (85.4%) |
| `EntityPigZombie` | 37/44 (84.1%) | 37/44 (84.1%) | 18/22 (81.8%) | 18/22 (81.8%) |
| `EntityMinecart` | 240/496 (48.4%) | 389/496 (78.4%) | 111/314 (35.4%) | 218/314 (69.4%) |
| `BlockRail` | 51/126 (40.5%) | 91/126 (72.2%) | 38/143 (26.6%) | 103/143 (72.0%) |
| `RailLogic` | 114/158 (72.2%) | 148/158 (93.7%) | 100/252 (39.7%) | 170/252 (67.5%) |
| `BlockDetectorRail` | 18/40 (45.0%) | 38/40 (95.0%) | 9/28 (32.1%) | 22/28 (78.6%) |
| `EntityBoat` | 122/183 (66.7%) | 128/183 (69.9%) | 68/104 (65.4%) | 74/104 (71.2%) |
| `ItemSaddle` | 3/11 (27.3%) | 9/11 (81.8%) | 0/4 (0.0%) | 2/4 (50.0%) |
| `EntityChicken` | 27/35 (77.1%) | 31/35 (88.6%) | 16/18 (88.9%) | 17/18 (94.4%) |
| `EntityCow` | 11/18 (61.1%) | 16/18 (88.9%) | 0/4 (0.0%) | 4/4 (100.0%) |
| `EntityPig` | 15/36 (41.7%) | 29/36 (80.6%) | 2/20 (10.0%) | 13/20 (65.0%) |
| `EntitySheep` | 38/57 (66.7%) | 51/57 (89.5%) | 14/26 (53.8%) | 21/26 (80.8%) |
| `EntitySpider` | 17/36 (47.2%) | 30/36 (83.3%) | 2/14 (14.3%) | 10/14 (71.4%) |
| `EntitySquid` | 65/76 (85.5%) | 72/76 (94.7%) | 20/26 (76.9%) | 22/26 (84.6%) |
| `EntityCreeper` | 38/69 (55.1%) | 49/69 (71.0%) | 20/48 (41.7%) | 26/48 (54.2%) |
| `EntitySkeleton` | 38/42 (90.5%) | 38/42 (90.5%) | 15/16 (93.8%) | 15/16 (93.8%) |
| `EntityZombie` | 16/16 (100.0%) | 16/16 (100.0%) | 8/8 (100.0%) | 8/8 (100.0%) |
| `Explosion` | 107/116 (92.2%) | 116/116 (100.0%) | 33/44 (75.0%) | 43/44 (97.7%) |
| `BlockCrops` | 17/61 (27.9%) | 52/61 (85.2%) | 6/52 (11.5%) | 38/52 (73.1%) |
| `InventoryLargeChest` | 0/19 (0.0%) | 18/19 (94.7%) | 0/10 (0.0%) | 7/10 (70.0%) |
| `EntityFish` | 106/240 (44.2%) | 145/240 (60.4%) | 38/100 (38.0%) | 60/100 (60.0%) |
| `EntityPainting` | 84/121 (69.4%) | 89/121 (73.6%) | 34/82 (41.5%) | 56/82 (68.3%) |
| `BlockFire` | 92/149 (61.7%) | 103/149 (69.1%) | 50/144 (34.7%) | 69/144 (47.9%) |

Remaining uncovered logic falls into clear structural buckets:

- **Unreachable in singleplayer / headless sessions:** `ChunkProviderSky` (unused Beta 1.7.3 sky
  dimension, 144 branches), `ChunkProviderLoadOrGenerate` (124), `TerrainTextureManager` (94),
  menu/option/stat screens (`GuiAchievements` 120, `GuiSlot` 86, `GuiSlotStats` 68, `GuiTextField`
  46, `GuiMainMenu` 34, `GameSettings` file/option setters 121, `StatFileWriter` file I/O 50), and
  the window/3D-draw halves of `Minecraft` (286) and `EntityRenderer` (179).
- **Multiplayer-only client branches inside entities:** `worldObj.multiplayerWorld` interpolation
  and packet-update methods in `EntityMinecart` (`setPositionAndRotation2`, `setVelocity`, client
  `onUpdate` branch), `EntityBoat`, `EntityCreeper` (client `onUpdate` fuse branch), `EntityWolf`
  (`handleHealthUpdate`), and `DataWatcher` packet serialization.
- **Render-only entity helpers:** `EntityMinecart.func_515_a(double, double, double, double)` (22
  branches, called only by `RenderMinecart`) and `EntityWolf.getEntityTexture`, `getShakeAngle`,
  `getShadingWhileShaking` (called only by `RenderWolf`/`ModelWolf`).
- **NBT persistence and chunk reload paths:** `writeEntityToNBT`/`readEntityFromNBT` on short-lived
  entities (`EntityMinecart`, `EntityFireball`, `EntityWolf`, `TileEntityNote`, `TileEntityPiston`,
  `ChunkLoader`) that are already exercised by the dedicated `saves` evidence domain; and rare
  multi-entity/orientation corner branches in `BlockRedstoneWire`, `BlockPistonBase`, `RailLogic`,
  `BlockFire`, `EntityFireball`, `EntityFish`, `EntityEgg`, `EntitySnowball`.

### Client feel coverage (mapped twin, JaCoCo 0.8.12)

Measured on the RetroMCP-mapped twin with JaCoCo 0.8.12 over the 18 baseline scripts (BEFORE) vs
all 22 scripts including the four `feel-*` scripts (AFTER):

| Class | Lines BEFORE | Lines AFTER | Branches BEFORE | Branches AFTER |
| --- | --- | --- | --- | --- |
| `EffectRenderer` | 52/91 (57.1%) | 85/91 (93.4%) | 29/52 (55.8%) | 46/52 (88.5%) |
| `EntityFX` | 45/62 (72.6%) | 60/62 (96.8%) | 4/4 (100.0%) | 4/4 (100.0%) |
| `EntityBubbleFX` | 25/25 (100.0%) | 25/25 (100.0%) | 4/4 (100.0%) | 4/4 (100.0%) |
| `EntityDiggingFX` | 17/32 (53.1%) | 32/32 (100.0%) | 2/2 (100.0%) | 2/2 (100.0%) |
| `EntityExplodeFX` | 23/25 (92.0%) | 25/25 (100.0%) | 4/4 (100.0%) | 4/4 (100.0%) |
| `EntityFlameFX` | 24/37 (64.9%) | 24/37 (64.9%) | 3/8 (37.5%) | 3/8 (37.5%) |
| `EntityFootStepFX` | 0/37 (0.0%) | 0/37 (0.0%) | 0/4 (0.0%) | 0/4 (0.0%) |
| `EntityHeartFX` | 0/38 (0.0%) | 35/38 (92.1%) | 0/10 (0.0%) | 7/10 (70.0%) |
| `EntityLavaFX` | 29/34 (85.3%) | 34/34 (100.0%) | 6/6 (100.0%) | 6/6 (100.0%) |
| `EntityNoteFX` | 29/41 (70.7%) | 29/41 (70.7%) | 4/10 (40.0%) | 4/10 (40.0%) |
| `EntityPickupFX` | 13/34 (38.2%) | 34/34 (100.0%) | 2/2 (100.0%) | 2/2 (100.0%) |
| `EntityPortalFX` | 29/41 (70.7%) | 41/41 (100.0%) | 2/2 (100.0%) | 2/2 (100.0%) |
| `EntityRainFX` | 33/35 (94.3%) | 35/35 (100.0%) | 12/12 (100.0%) | 12/12 (100.0%) |
| `EntityReddustFX` | 34/44 (77.3%) | 34/44 (77.3%) | 6/12 (50.0%) | 6/12 (50.0%) |
| `EntitySlimeFX` | 7/22 (31.8%) | 22/22 (100.0%) | 0/0 (-) | 0/0 (-) |
| `EntitySmokeFX` | 35/43 (81.4%) | 42/43 (97.7%) | 6/10 (60.0%) | 9/10 (90.0%) |
| `EntitySnowShovelFX` | 0/40 (0.0%) | 0/40 (0.0%) | 0/8 (0.0%) | 0/8 (0.0%) |
| `EntitySplashFX` | 8/8 (100.0%) | 8/8 (100.0%) | 5/6 (83.3%) | 5/6 (83.3%) |
| `SoundManager` | 8/119 (6.7%) | 8/119 (6.7%) | 0/74 (0.0%) | 0/74 (0.0%) |
| `EntityRenderer` | 169/647 (26.1%) | 292/647 (45.1%) | 44/276 (15.9%) | 93/276 (33.7%) |
| `GuiIngame` | 30/279 (10.8%) | 227/279 (81.4%) | 6/106 (5.7%) | 76/106 (71.7%) |
| `GuiAchievement` | 16/89 (18.0%) | 77/89 (86.5%) | 0/20 (0.0%) | 16/20 (80.0%) |
| `ItemRenderer` | 34/357 (9.5%) | 298/357 (83.5%) | 26/72 (36.1%) | 61/72 (84.7%) |
| `TextureFX` | 13/14 (92.9%) | 13/14 (92.9%) | 3/4 (75.0%) | 3/4 (75.0%) |
| `TextureWaterFX` | 43/50 (86.0%) | 43/50 (86.0%) | 20/22 (90.9%) | 20/22 (90.9%) |
| `TextureWaterFlowFX` | 44/51 (86.3%) | 44/51 (86.3%) | 20/22 (90.9%) | 20/22 (90.9%) |
| `TextureLavaFX` | 40/47 (85.1%) | 40/47 (85.1%) | 18/20 (90.0%) | 18/20 (90.0%) |
| `TextureLavaFlowFX` | 43/50 (86.0%) | 43/50 (86.0%) | 18/20 (90.0%) | 18/20 (90.0%) |
| `TextureFlamesFX` | 37/44 (84.1%) | 37/44 (84.1%) | 25/28 (89.3%) | 25/28 (89.3%) |
| `TexturePortalFX` | 48/56 (85.7%) | 48/56 (85.7%) | 17/20 (85.0%) | 17/20 (85.0%) |
| `TextureCompassFX` | 67/87 (77.0%) | 67/87 (77.0%) | 28/32 (87.5%) | 28/32 (87.5%) |
| `TextureWatchFX` | 53/61 (86.9%) | 53/61 (86.9%) | 22/24 (91.7%) | 22/24 (91.7%) |
| `EntityItem` | 67/78 (85.9%) | 67/78 (85.9%) | 21/26 (80.8%) | 21/26 (80.8%) |
| `EntityPlayerSP` | 109/139 (78.4%) | 122/139 (87.8%) | 52/94 (55.3%) | 76/94 (80.9%) |
| `RenderGlobal` | 451/954 (47.3%) | 453/954 (47.5%) | 230/441 (52.2%) | 232/441 (52.6%) |
| `World` | 1072/1371 (78.2%) | 1092/1371 (79.6%) | 667/980 (68.1%) | 688/980 (70.2%) |
| **Total (36 classes)** | **2747/5182 (53.0%)** | **3589/5182 (69.3%)** | **1306/2437 (53.6%)** | **1550/2437 (63.6%)** |

`World` ambient/weather methods (`addWeatherEffect`, `func_27163_E`, `updateWeather`,
`stopPrecipitation`, `updateBlocksAndPlayCaveSounds`, `randomDisplayUpdates`, `func_27166_f`,
`func_27162_g`, `func_27160_B`, `func_27161_C`, `canBlockBeRainedOn`):

- BEFORE: 107/136 lines (78.7%), 64/112 branches (57.1%)
- AFTER: 117/136 lines (86.0%), 76/112 branches (67.9%) (`addWeatherEffect` 0% -> 100%,
  `canBlockBeRainedOn` 25.0% -> 100.0% lines / 12.5% -> 87.5% branches)

`EntityFootStepFX` and `EntitySnowShovelFX` stay at 0% because no vanilla Beta 1.7.3 code spawns
`"footstep"` or `"snowshovel"`. `SoundManager` stays at 6.7% because headless runs never load
`paulscode.sound.SoundSystem` / OpenAL; sound event parameters and `ticksBeforeMusic` are tracked
through `ClientstepBoundaries.Sound` and `ClientstepFeel.tickMusic`.

### Connect-mode coverage

Official client JAR, JaCoCo 0.8.12 (first official run of each script; the peer's class loader is
excluded), the 35 singleplayer scripts (BEFORE) against the same 35 plus the 13 connect scripts
(AFTER), measured on this branch:

| Category | Classes | Instructions BEFORE -> AFTER | Branches BEFORE -> AFTER | Methods BEFORE -> AFTER |
| --- | --- | --- | --- | --- |
| logic | 406 | 108383 -> 110705 / 142134 (76.3% -> 77.9%) | 9690 -> 9893 / 14138 (68.5% -> 70.0%) | 2636 -> 2716 / 3370 |
| network | 75 | 140 -> 5677 / 9870 (1.4% -> 57.5%) | 15 -> 273 / 550 (2.7% -> 49.6%) | 8 -> 298 / 518 |
| render | 104 | 48924 -> 49398 / 58309 (83.9% -> 84.7%) | 2061 -> 2093 / 2896 (71.2% -> 72.3%) | 440 -> 443 / 509 |
| library | 44 | 2107 -> 2591 / 4745 (44.4% -> 54.6%) | 161 -> 209 / 440 (36.6% -> 47.5%) | 136 -> 159 / 259 |

Network classes, instructions and branches AFTER (all 0 BEFORE): `NetClientHandler` 1509/2174, 83/162;
`EntityClientPlayerMP` 396/435, 41/50; `EntityOtherPlayerMP` 320/347, 16/26; `PlayerControllerMP`
477/540, 29/44; `NetworkManager` 425/520, 23/40; `GuiChat` 151/215, 14/28; `GuiSleepMP` 96/102,
6/10; `GuiConnecting` 118/173, 2/8; `GuiDownloadTerrain` 13/68, 0/4 (its `updateScreen` never runs).
The singleplayer numbers are above the earlier table because the scripts added since (stats,
perception, `cov-*`) are included. The 35 singleplayer scripts kept their frozen hashes with the
connect-mode driver in the same run.

### Client-simulation tail coverage (official client JAR, JaCoCo 0.8.12)

Official-client JaCoCo 0.8.12 merged across the headless, connect and real-window runs
(`Minecraft` methods unioned across the headless and real-window class rewrites). The reachable
columns subtract the 403 dead branches and 144 dead methods of `b1.7.3 client` in
`census/unreachable/unreachable.tsv`. BEFORE is the 60 earlier cases (35 headless, 13
connect, 12 real-window); AFTER adds the 10 headless and 4 connect tail scripts (74 cases):

| Category | Classes | Raw Branches BEFORE -> AFTER | DeadB | Reachable Branches BEFORE -> AFTER | Reachable Methods BEFORE -> AFTER |
| --- | ---: | --- | ---: | --- | --- |
| `logic` | 414 | 10,065 -> 11,423 / 14,220 (70.8% -> 80.3%) | 327 | 10,065 -> 11,423 / 13,893 (72.4% -> 82.2%) | 2,740 -> 2,962 / 3,279 (83.6% -> 90.3%) |
| `network` | 79 | 326 -> 376 / 622 (52.4% -> 60.5%) | 10 | 326 -> 376 / 612 (53.3% -> 61.4%) | 337 -> 404 / 512 (65.8% -> 78.9%) |
| `logic+network` | 493 | 10,391 -> 11,799 / 14,842 (70.0% -> 79.5%) | 337 | 10,391 -> 11,799 / 14,505 (71.6% -> 81.3%) | 3,077 -> 3,366 / 3,791 (81.2% -> 88.8%) |
| `fx-only` | 18 | 134 -> 135 / 156 (85.9% -> 86.5%) | 0 | 134 -> 135 / 156 (85.9% -> 86.5%) | 73 -> 73 / 73 (100.0% -> 100.0%) |
| `logic+net+fx` | 511 | 10,525 -> 11,934 / 14,998 (70.2% -> 79.6%) | 337 | 10,525 -> 11,934 / 14,661 (71.8% -> 81.4%) | 3,150 -> 3,439 / 3,864 (81.5% -> 89.0%) |
| `render` | 109 | 2,140 -> 2,346 / 2,900 (73.8% -> 80.9%) | 55 | 2,140 -> 2,346 / 2,845 (75.2% -> 82.5%) | 472 -> 479 / 507 (93.1% -> 94.5%) |
| `gl` | 18 | 13 -> 13 / 194 (6.7% -> 6.7%) | 6 | 13 -> 13 / 188 (6.9% -> 6.9%) | 21 -> 21 / 77 (27.3% -> 27.3%) |
| `sound` | 73 | 46 -> 46 / 3,355 (1.4% -> 1.4%) | 0 | 46 -> 46 / 3,355 (1.4% -> 1.4%) | 17 -> 17 / 797 (2.1% -> 2.1%) |
| `library` | 47 | 68 -> 69 / 202 (33.7% -> 34.2%) | 5 | 68 -> 69 / 197 (34.5% -> 35.0%) | 113 -> 113 / 202 (55.9% -> 55.9%) |
| `ALL` | 740 | 12,658 -> 14,273 / 21,493 (58.9% -> 66.4%) | 403 | 12,658 -> 14,273 / 21,090 (60.0% -> 67.7%) | 3,700 -> 3,996 / 5,374 (68.9% -> 74.4%) |

The 60 earlier b1.7.3 cases kept their frozen SHA-256 hashes. Per-class branch gains across the
14 new scripts:
`GuiAchievements` (`0 -> 96/120`, 80.0%), `GuiSlotStats` (`0 -> 55/68`, 80.9%),
`GuiSlotStatsItem`/`GuiSlotStatsBlock` (`0 -> 29/30`, 96.7%), `SorterStatsItem` (`0 -> 15/16`,
93.8%), `GuiOptions` (`0 -> 15/16`, 93.8%), `GuiSlider` (`0 -> 12/14`, 85.7%),
`GuiTextField` (`0 -> 34/46`, 73.9%), `GuiSlot` (`26 -> 63/86`, 73.3%), `GameSettings`
(`13 -> 76/122`, 62.3%), `RailLogic` (`170 -> 238/252`, 94.4%), `BlockRail` (`103 -> 130/143`,
90.9%), `BlockSign` (`1 -> 29/32`, 90.6%), `BlockChest` (`105 -> 140/160`, 87.5%),
`BlockRedstoneWire` (`166 -> 187/214`, 87.4%), `BlockFire` (`79 -> 120/144`, 83.3%),
`TileEntityFurnace` (`62 -> 79/94`, 84.0%), `ItemMap` (`60 -> 79/94`, 84.0%), `Container`
(`81 -> 112/138`, 81.2%), `InventoryPlayer` (`105 -> 127/154`, 82.5%), `EntityPlayer`
(`211 -> 230/271`, 84.9%, including `getBedOrientationInDegrees` 7/7), `EntityMinecart`
(`247 -> 260/314`, 82.8%), `EntityRenderer` (`173 -> 221/269`, 82.2%), `NetClientHandler`
(`83 -> 116/162`, 71.6%), `RenderBlocks` (`769 -> 869/997`, 87.2%), and `RenderPlayer`
(`25 -> 58/88`, 65.9%). These are raw per-class counts.

#### Classification of the uncovered client branches

The groups below other than the ledger are estimates from per-method JaCoCo reading; each count
leaves out the branches the ledger already holds.

- **Dead bytecode (`unreachable.tsv`, 403 branches / 144 methods):** checked against all 4
  official JARs by `UnreachableLedgerCheck --strict` (`327` `logic`, `10` `network`, `55`
  `render`, `6` `gl`, `5` `library`).
- **Non-vanilla dimension and standalone applet (`244` `logic` branches):** `ChunkProviderSky`
  (`144`) and `WorldProviderSky` (`6`) are dead in the dedicated server JAR and stay live on the
  client only because `WorldClient` accepts a network dimension byte; `TerrainTextureManager`
  (`94`) is instantiated only by the standalone `IsomPreviewApplet`.
- **Render-only, OS-specific, windowing and crash handlers (`~173` `logic` + `500` `render` + `175` `gl`):**
  `Minecraft` OS and directory detection (`getOs`, `getAppDir`), fullscreen (`toggleFullscreen`),
  applet and window resize and shutdown (`startMainThread`, `resize`, `shutdownMinecraftApplet`),
  and OOM and crash recovery (`~125` missed), plus `EntityRenderer` inactive-window, GL and timing
  guards (`48` missed).
- **Needs real OpenAL (`3,309` `sound` branches):** bundled `paulscode.sound.*` and
  `com.jcraft.*` codec and mixer branches; the 12 real-window cases cover `46/3,355` (1.4%) while
  sound-event parameters and per-file decoded PCM hashes are recorded in `client-trace 4` and the
  window `ws`/`wm` lines.
- **Boot-file, Alpha migration, I/O error and server-only sync code (`~253` `logic+network`):**
  `GameSettings.loadOptions`/`parseFloat` (`43`, an existing `options.txt` at boot),
  `ChunkLoader`/`SaveConverterMcRegion`/`RegionFile`/`SaveHandler` (`78`, Alpha conversion and
  disk I/O errors), `StatFileWriter`/`StatsSyncher` (`54`, online stats sync and corrupt-file
  recovery), `Container.updateCraftingResults`/`ContainerFurnace.updateCraftingResults`/
  `ItemStack.areItemStacksEqual`/`InventoryPlayer.canInteractWith` (`34`, server-side sync),
  `WorldClient.updateWeather` (`16`, shadowed by `WorldClient.tick`), `Packet28EntityVelocity(Entity)`
  (`12`, server-only constructor), and `MapData.readFromNBT` non-128 dimensions (`16`).
- **NBT-only paths and long-horizon, UI and corner gameplay gaps (`~2,035` `logic+network`):**
  `EntityEgg`/`EntitySnowball`/`EntityFireball` NBT-only `inGround` paths (`~18`), `World`
  out-of-world, unloaded and light-queue edges (`173`), `NetClientHandler` online-auth and
  invalid-packet guards (`46`), and multi-entity, collision and UI corner branches across
  `EntityMinecart`, `EntityPlayer`, `EntityWolf`, `BlockPistonBase`, `BlockButton`,
  `BlockRedstoneWire`, `Container`, `InventoryPlayer`, and `Gui*`. Leaving out the `487`
  remaining non-gameplay `logic` branches (`ChunkProviderSky`/`WorldProviderSky`,
  `TerrainTextureManager`, `Minecraft` OS, applet and crash, and boot, migration and sync I/O),
  `logic` branch coverage is `11,423 / 13,406` (85.2%).

#### Beta 1.7.3 mod-surface recount

The census in [mod-surface-b1.7.3](../mod-surface-b1.7.3.md) was regenerated with the merged
headless, connect and real-window client report (`merged-report.xml`: 45 headless, 17 connect,
12 real-window scripts at that snapshot) as its client
JaCoCo input, the same 148-mod corpus and the same 192-scene render report:

| Stage | Covered / <!-- worldline:value modsurface.b173.local.total -->3,483<!-- /worldline:value --> | Pct | Uncovered | Uncovered by status |
| --- | ---: | ---: | ---: | --- |
| 35 headless scripts + 192 render scenes | 3,426 / 3,483 | 98.4% | 57 | 41 client, 10 render-hook, 3 server, 3 unreachable-vanilla |
| 74 client cases + 192 render scenes | **3,449 / 3,483** | **99.0%** | **34** | **21 client, 7 render-hook, 3 server, 3 unreachable-vanilla** |
| Current ledger ([mod-surface-b1.7.3](../mod-surface-b1.7.3.md)) | **<!-- worldline:value modsurface.b173.local.covered_ratio -->3,464 / 3,483<!-- /worldline:value -->** | **<!-- worldline:value modsurface.b173.local.pct -->99.5%<!-- /worldline:value -->** | **<!-- worldline:value modsurface.b173.local.uncovered -->19<!-- /worldline:value -->** | **<!-- worldline:value modsurface.b173.local.status.uncovered_client -->4<!-- /worldline:value --> client, <!-- worldline:value modsurface.b173.local.status.uncovered_render_hook -->0<!-- /worldline:value --> render-hook, <!-- worldline:value modsurface.b173.local.status.uncovered_server -->0<!-- /worldline:value --> server, <!-- worldline:value modsurface.b173.local.status.uncovered_unreachable_vanilla -->15<!-- /worldline:value --> unreachable-vanilla** |

23 surfaces moved to `covered-client` (20 `uncovered-client`, 3 `uncovered-render-hook`) and 26
moved from `covered-render` to `covered-client`, because a non-render surface the client report
executes prefers `covered-client`. The newly covered surfaces are the multiplayer callbacks
(`Minecraft#getSendQueue`, `Container#func_20112_a`, `Container#func_20113_a`,
`Container#putStackInSlot`, `Entity#setVelocity`, `EntityArrow#setVelocity`,
`InventoryBasic`, `InventoryPlayer#setCurrentItem`, `World#setChunkData`,
`ItemMap#func_28013_a`), `ItemSlab#getItemNameIS`, `TileEntityPiston#getBlockMetadata`,
`GuiMainMenu#keyTyped`, `GuiScreen#getClipboardString`, `ItemTool#isFull3D` and
`ThreadDownloadResources#run`. The 34 uncovered rows are listed in the census page.

### Client fault inputs and rare-tail coverage (official client JAR, JaCoCo 0.8.12)

Official-client JaCoCo 0.8.12 merged across all headless, connect and real-window runs
(`merged-report.xml` + `report.xml` + `window-report.xml`, unioning `Minecraft` across headless
and real-window class rewrites) against the 334 `b1.7.3 client` rows
(581 dead branches, 169 dead methods) in `census/unreachable/unreachable.tsv`.
BEFORE is the 76-case post-tail baseline (46 headless including `cov-client-tail`, 17 connect,
13 real-window including `startup-crash`); AFTER adds the 7 new fault-input and rare-tail cases
(`fault-options-texpacks`, `fault-saves-alpha`, `fault-stats`, `cov-gui-rare-tail`,
`connect/mp-fault-drops`, `connect/mp-fault-kicks`, `connect/mp-rare-tail`) for
50 headless,
20 connect and
13 real-window cases (14 window manifest entries including `window-resources`):

| Category | Classes | Instructions BEFORE -> AFTER | Raw Branches BEFORE -> AFTER | DeadB | Reachable Branches BEFORE -> AFTER | Reachable Methods BEFORE -> AFTER |
| --- | ---: | --- | --- | ---: | --- | --- |
| `logic` | 399 | 126,549 -> 127,867 / 142,664 (88.7% -> 89.6%) | 11,491 -> 11,606 / 14,220 (80.8% -> 81.6%) | 491 | 11,491 -> 11,606 / 13,729 (83.70% -> 84.54%) | 2,980 -> 3,008 / 3,255 (92.4%) |
| `network` | 79 | 7,936 -> 8,607 / 10,644 (74.6% -> 80.9%) | 385 -> 473 / 622 (61.9% -> 76.0%) | 14 | 385 -> 473 / 608 (63.32% -> 77.80%) | 406 -> 423 / 512 (82.6%) |
| `logic+network` | 478 | 134,485 -> 136,474 / 153,308 (87.7% -> 89.0%) | 11,876 -> 12,079 / 14,842 (80.0% -> 81.4%) | 505 | 11,876 -> 12,079 / 14,337 (82.83% -> 84.25%) | 3,386 -> 3,431 / 3,767 (91.1%) |
| `render` | 108 | 53,458 -> 53,773 / 58,258 (91.8% -> 92.3%) | 2,347 -> 2,374 / 2,900 (80.9% -> 81.9%) | 65 | 2,347 -> 2,374 / 2,835 (82.79% -> 83.74%) | 480 -> 490 / 506 (96.8%) |
| `gl` | 18 | 1,625 -> 1,625 / 2,841 (57.2%) | 50 -> 50 / 194 (25.8%) | 6 | 50 -> 50 / 188 (26.60%) | 51 -> 51 / 77 (66.2%) |
| `sound` | 72 | 617 -> 617 / 37,950 (1.6%) | 47 -> 47 / 3,355 (1.4%) | 0 | 47 -> 47 / 3,355 (1.40%) | 17 -> 17 / 797 (2.1%) |
| `library` | 41 | 1,916 -> 1,966 / 2,756 (69.5% -> 71.3%) | 125 -> 126 / 202 (61.9% -> 62.4%) | 5 | 125 -> 126 / 197 (63.45% -> 63.96%) | 161 -> 164 / 202 (81.2%) |
| `ALL` | 717 | 192,101 -> 194,455 / 255,113 (75.3% -> 76.2%) | 14,445 -> 14,676 / 21,493 (67.2% -> 68.3%) | 581 | 14,445 -> 14,676 / 20,912 (69.08% -> 70.18%) | 4,095 -> 4,153 / 5,349 (77.6%) |

Per-class gains across the 7 new scripts (raw branches): `NetClientHandler` (`116 -> 151/162`,
99.3% instr), `SaveConverterMcRegion` (`10 -> 29/34`, 99.8% instr), `StatFileWriter`
(`32 -> 48/51`, 99.6% instr), `GuiMultiplayer` (`5 -> 20/24`, 99.8% instr), `StatsSyncher`
(`24 -> 38/44`), `TexturePackCustom` (`0 -> 13/14`, 100% instr, 8/8 methods), `TexturePackList`
(`8 -> 20/22`), `ChunkLoader` (`29 -> 40/50`), `RegionFile` (`57 -> 66/68`), `SaveHandler`
(`10 -> 16/22`), `McRegionChunkLoader` (`5 -> 8/8`, 100% instr), `GuiConnecting` (`2 -> 7/7`),
`GuiControls` (`9 -> 10/10`, 100% instr), `GuiEditSign` (`25 -> 28/29`), `GuiSlotStats`
(`55 -> 58/68`), `NetworkManager` (`25 -> 29/34`), `Packet` (`21 -> 25/34`),
`ThreadConnectToServer` (`2 -> 4/8`), and `PlayerControllerMP` (`30 -> 32/43`). All 110 earlier
b1.7.3 and 1.2.5 client cases keep their frozen SHA-256 hashes with zero diff lines.

#### Exception handlers and catch blocks newly entered (38 catch blocks across 23 methods)

Bytecode-verified from the baseline-76 vs after-83 official JaCoCo XML diff and `javap -c`:

- **`options.txt` faults (`fault-options-texpacks`):** `GameSettings.loadOptions()` (`kv#a`: inner
  malformed-line catch `@pc454` + outer unreadable-file catch `@pc490`); `GameSettings.saveOptions()`
  (`kv#b`: unwritable-file catch `@pc481`).
- **Save, Alpha conversion, and read-only folder faults (`fault-saves-alpha`):**
  `SaveHandler.loadWorldInfo()` (`fm#c`: corrupt `level.dat` catch `@pc49` -> `level.dat_old`
  fallback + corrupt `level.dat_old` catch `@pc103`); `SaveHandler.saveWorldInfo(WorldInfo)`
  (`fm#a`: blocked `level.dat_new` catch `@pc139`); `SaveHandler.saveWorldInfoAndPlayer`
  (`fm#a`: blocked `level.dat_new` catch `@pc143`); `SaveFormatOld.func_22173_b` (`tq#b`: corrupt
  `level.dat` catch `@pc72` + corrupt `level.dat_old` catch `@pc129`);
  `SaveConverterMcRegion.func_22181_a` (`hi#a`: corrupt Alpha chunk `IOException` catch `@pc169`);
  `RegionFile.<init>` (`qj#<init>`: blocked region file `IOException` catch `@pc431`);
  `RegionFile.getChunkDataInputStream` (`qj#a`: truncated EOF sector `IOException` catch `@pc291`);
  `McRegionChunkLoader.saveChunk` (`ld#a`: blocked region save catch `@pc100`);
  `ChunkLoader.loadChunk` (`to#a`: corrupt Alpha chunk catch `@pc289`);
  `ChunkLoader.saveChunk` (`to#a`: blocked `tmp_chunk.dat` catch `@pc160`);
  `MapStorage.loadData` (`hc#a`: corrupt `map_0.dat` catch `@pc83`);
  `MapStorage.saveData` (`hc#a`: blocked `map_0.dat` catch `@pc81`);
  `MapStorage.loadIdCounts` (`hc#b`: corrupt `idcounts.dat` catch `@pc150`);
  `MapStorage.getUniqueDataId` (`hc#a`: blocked `idcounts.dat` catch `@pc194`).
- **Stats JSON and checksum faults (`fault-stats`):** `StatFileWriter.func_27177_a` (`xi#a`:
  malformed JSON `J_InvalidSyntaxException` catch `@pc288`, plus bad MD5 checksum & unknown stat ID);
  `StatsSyncher.syncStatsFileWithMap` (`cj#b`: blocked `_unsent.tmp` catch `@pc64`);
  `ThreadStatSyncherSend.run` (`vj#run`: blocked `_unsent.tmp` catch `@pc44`);
  `ThreadStatSyncherReceive.run` (`vk#run`: blocked `.tmp` catch `@pc109`).
- **Texture pack zip faults (`fault-options-texpacks`):** `TexturePackCustom.func_6485_a` (`vp#a`:
  all 7 catch blocks — missing `pack.txt` `@pc82`, missing `pack.png` `@pc110`, normal finally
  closes `@pc123`/`@pc132`, outer truncated/garbage `ZipException` `@pc137`, null-resource finally
  closes `@pc151`/`@pc160`); `TexturePackCustom.func_6482_a` (`vp#a`: selecting truncated zip catch
  `@pc18`); `TexturePackCustom.closeTexturePackFile` (`vp#b`: null `ZipFile` close catch `@pc10`);
  `TexturePackCustom.getResourceAsStream` (`vp#a`: broken pack resource catch `@pc29` -> JAR fallback).
- **Network drops, malformed wire packets, online auth, and address parsing (`mp-fault-drops`,
  `mp-fault-kicks`):** `NetworkManager.readPacket` (`pf#e`: TCP RST and malformed packet `Exception`
  catch `@pc67` -> `onNetworkError`); `Packet.readPacket` (`ki#a`: clean TCP `EOFException` catch
  `@pc125`, plus bad packet ID/direction and `readString` bounds `IOException`);
  `NetClientHandler.handleHandshake` (`nb#a`: HTTP 500 auth-server error catch `@pc196`, plus
  `"Bad login"` denial and `"OK"` auth); `ThreadConnectToServer.run` (`wz#run`: all 3 catch blocks —
  `UnknownHostException` `@pc68`, `ConnectException` `@pc135`, general `Exception` `@pc179` on port
  `-1`); `GuiMultiplayer.parseIntWithDefault` (`lq#a`: non-numeric port catch `@pc8`).

#### What stays uncovered and why

After subtracting the 581 dead branches in `unreachable.tsv`,
`2,123` `logic` branches and `135` `network` branches remain missed (`2,258` `logic+network`):

- **Non-vanilla/standalone client code (`244` `logic`):** `ChunkProviderSky` (`144`) and
  `WorldProviderSky` (`6`) are dead on the dedicated server and only live in the client JAR via
  `WorldClient`'s dimension byte; `TerrainTextureManager` (`94`) is only used by standalone
  `IsomPreviewApplet`.
- **Shadowed, unassigned, or server-only client code (`~64` `logic+network`):**
  `WorldClient.updateWeather` (`16`) is never called because `WorldClient.tick` shadows
  `World.tick`; `GuiIngame.field_933_a` is never assigned; `Container.updateCraftingResults`,
  `ContainerFurnace.updateCraftingResults`, `ItemStack.areItemStacksEqual` and
  `Packet28EntityVelocity(Entity)` (`~46`) are dedicated-server sync paths shipped in the client JAR.
- **OS/windowing/OOM and real OpenAL codecs:** `Minecraft` OS detection, fullscreen toggling,
  canvas resize and `OutOfMemoryError` recovery (`135` missed reachable branches), `EntityRenderer`
  inactive-window/GL timing guards (`47`), `gl` (`138` missed reachable), and `sound`
  (`3,308 / 3,355` bundled `paulscode`/`jorbis` codec and mixer branches).
- **Long-horizon gameplay, collision, and UI corner branches:** `World` out-of-world/unloaded/light-queue
  edges (`171`), `EntityMinecart` (`52`), `BlockPistonBase` (`41`), `EntityPlayer` (`39`),
  `EntityWolf` (`37`), `BlockButton` (`36`), `Entity` (`28`), `BlockRedstoneWire` (`27`),
  `Container`/`InventoryPlayer`/`MapData` (`26` each), `WorldClient` (`21`), `PlayerControllerMP`
  (`11`), `NetClientHandler` (`11`), and `NetworkManager` (`5`).

### Client branch tail (official client JAR, JaCoCo 0.8.12)

14 headless and 3 connect cases target single branches that the earlier cases left: rails, supports
and facings of every block, items used on every face, window clicks, menus, vehicles, mobs, portals,
weather and slow random ticks. Each froze after 4/4 matching runs, and no earlier hash changed. The
suite then had 69 headless, 23 connect and 14 real-window cases.

- Tested branches of the game code: **15,386 / 18,030**, or **89.1%** of the reachable
  ones. Before this round the same measure gave 86.2%.
- This measure joins the headless, connect and render cases, branch by branch. It leaves out the
  real-window cases, whose graphics driver build is not the frozen one on the measuring host. So it is
  a lower bound.
- Every branch that remained went into the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason:
  937 were known gaps (`rare-state`), the others needed a real window, a fault or a crafted save.

### Client rare states (official client JAR, JaCoCo 0.8.12)

20 headless and 3 connect cases bring about rare states that the earlier cases left. Each froze after
4/4 matching runs, and no earlier hash changed. The suite then had 89 headless
and 26 connect cases beside the real-window ones.

- Tested branches of the game code: `15,386` -> **15,738** of 18,030, or
  **91.1%** of the reachable ones (`89.1%` before), with the measure of the section above.
- Known gaps (`rare-state`): `937` -> **253**. The new cases close part of them. The rest
  moved to another category after their code was read again.
- Every branch that remained went into the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason.
- A script had at most 5,999 ticks then, so what needs five minutes of play stayed a known gap: a dropped
  item that vanishes of age and the periodic save of the statistics.

| Case | Ticks | Targets | Trace sha256 |
| --- | ---: | --- | --- |
| `cov-rare-blocks-tail` | 127 | Portals lit from either side, chests among every mix of walls, torches and rails that ask each other for power, items used on a taken face | `2523031c29cfe7aad8179744f163d954c7563aaabdc8b12501f7409530ea53e8` |
| `cov-rare-calm-tail` | 522 | A peaceful world: a dispenser that shoots at the player, nights slept through, a death with and without a bed to return to, an empty world name | `e9f3b8aec8a41359ff0e6c9939b3162327e4ff6d53c356287f99f1b2a9b0abc0` |
| `cov-rare-company-tail` | 1336 | A tame wolf called over hard ground, ghasts that shoot through water, nights at the top and bottom of the world | `f9107862b58eb25bf106f4498f1a6f86a744346794797d842497158ed04375f8` |
| `cov-rare-dust-tail` | 258 | Two mazes of dust on random steps with torches, repeaters and note blocks that come and go | `6d6285557ae023d5b9f437b9b59a5db200437ea943a0e9dea181bc543483bfc3` |
| `cov-rare-far-tail` | 164 | A generated world left behind chunk by chunk, saved to disk and read back with its animals, carts and lava | `f8da48cef717be938e7b043c3f53a6459cbfbf2fa922fdc48e5a1ae0b62992dc` |
| `cov-rare-grid-tail` | 1331 | Fields of blocks at the last step before a chance tick, rails that meet a slope from the side | `cac2ca116ae177d76da5187cdcffac64874bbe4da65bc7f7026ec53b0279618c` |
| `cov-rare-last-tail` | 5090 | A jukebox broken by hand, a cake eaten to its end, death in armour, sand over fire, a night of thunder | `48342f73ab806723ea5a00875117d78289dcdc2a68ac8b1fc2834390a11af083` |
| `cov-rare-mobs-tail` | 3527 | Throws that meet two animals in a line, spiders by day, big slimes split by a sword, a full spawner | `ddf1bbe3526c8a326eb2922c869b790684b06cf41f9cc3a0b0abb5360e6d26ce` |
| `cov-rare-mounts-tail` | 1669 | Boats into walls, carts that push, climb and spill, riders that die or stand in a portal | `aa6913cbb0700315acbfba39a49bd411eb7d42f7e62bab69a8f93123f8519af1` |
| `cov-rare-nature-tail` | 1193 | Slow changes at their last step: snow, saplings, reeds, fire under rain, water held back by doors and signs | `b8666ce2d08db06731b0da0be9120bb1a5d47ebe33026112656f137d87aac377` |
| `cov-rare-nether-tail` | 812 | The Nether with a map in the hand, left and entered again, and a death there | `0e72d3b929507bd72a24cbdeffb7fe8630f4cd61f28b76ea3a70d72f29978df9` |
| `cov-rare-peace-tail` | 1157 | A peaceful world: a ghast that goes at once, an arrow on its shooter, a line cast at things that go | `43ee8ef836d3f2a9f962b7ee57a5e12c804f6250d5afa7cebcb4944b06adf44e` |
| `cov-rare-pistons-tail` | 1610 | Pistons powered from every cell, moving blocks touched, blown up and looked at, cracks on a piston head | `62dddc6592a69bfea822df24e7e2a63b2d0d2550fb6ce6165ad871a40e560011` |
| `cov-rare-power-tail` | 378 | Power asked for from the side that does not give it: torches, repeaters, dispensers, detector rails, levers | `ec9d8eac76cb466c5f027f83f37bc04067c8c3f933a522f9c982f8089c2a8712` |
| `cov-rare-screens-tail` | 693 | The debug screen, both-colour glasses, the smooth camera, a full pack, lists clicked beside their lines | `a6e775ae03ef3fc9097b7fa965248e5308223480c435cef2c513995cd2bae0ee` |
| `cov-rare-sleep-tail` | 1212 | Beds with no free place beside them, monsters that find the sleeper, death with and without a bed | `f0b576cc62bdfb09466b9787041324ba6c6393a1f0b90ec86b050c4e6117e920` |
| `cov-rare-travel-tail` | 650 | Long jumps that leave areas behind with all they hold, and lightning, sand and trees at the end of the loaded area | `0c3f55d8f9fa25c7bc20a0ffa81f26fbdd3c55e6f8d3c1e47e1af32acf0f389b` |
| `cov-rare-uses-tail` | 1459 | Items used where the first test refuses them | `5f5c7e73e7ab2f1f7135ef4c6f7b76366a1714afbceaf6f4525fae9f3983c1f7` |
| `cov-rare-wolves-tail` | 1377 | Wolves tamed, fed, struck, drowned and driven, that follow, ride a cart or fight a skeleton | `0ea9cbb4678f1aa2ca51ccd84cb8ed96155b1332fea84ef370b96e8cdc0ca129` |
| `cov-rare-worlds-tail` | 687 | The list of worlds: made, renamed and removed with odd names | `ef3ff381fc958534e1b7c221e0a32c31c73b29847893f33f9a658de7bed090d3` |
| `mp-rare-again-tail` | 729 | A night beside one who stays awake, a slime that splits, items used on blocks of the server | `fa17afca2ac85a88f7f5d5d3c971f6e116a6211899664ac02a7e40292c6b953e` |
| `mp-rare-people-tail` | 1140 | Another player who turns, dies and comes back; shots, beds, a portal and a fall out of the world | `0ebdbc50dbd7441f4700bad5dc00c210e267398b5efd89b28018aca720ad1f0c` |
| `mp-rare-things-tail` | 1120 | Boats, carts, paintings, dyes and discs on a client, a creeper's explosion, far teleports | `0b80fce23960e3f7a97b5c382f14d1a3ab607547c8533551945f9e83a05d213e` |

### Client forced states

Sixteen cases run the branches that no play of the world reaches. On Java 8 each gave the same trace in two runs of
the official JAR and two of its mapped twin, and no earlier hash changed. [Forced states](../forced-states.md) says
how they work and what they do not show.

- <!-- worldline:value account.b173.client.called -->740<!-- /worldline:value --> tested branches run only when a case calls the method directly over a made-up state. They
  show what the code does there, not that a player gets there.
- No case has a known difference. `fault-parts-net` had one until the decompiler was fixed
  ([Recompile defects](../../concepts/recompile-defects.md)): it now requires the same exact thread counts from both
  twins.

| Case | Ticks | What it brings about | Trace sha256 |
| --- | ---: | --- | --- |
| `calls-made-states-tail` | 8 | Single methods called over states built by hand | `eb2079bc75a4b1c40d781b4126699d5e165bc1cdde50bccc83464b9b053da271` |
| `calls-searched-values-tail` | 8 | Single methods called with values drawn from a kept seed | `66f30ebb08dfbe64498256b6a2d4484e2edd12f7f09bdfdeb67e086882cac78a` |
| `cov-stored-blocks-tail` | 120 | Block entities loaded with values that only a changed save holds | `84070ff85fc26fde42a83a82dbfc36df946c113f8130fb1ca102e6e548294672` |
| `cov-stored-entities-tail` | 1260 | Entities loaded with values that only a changed save holds | `af9d417eaee1ab7850e38d03ba00b71bc2ec71d6ec9f3b0a0a39e6f028f35c68` |
| `cov-stored-player-tail` | 60 | A player, a map, a chunk and a level loaded with such values | `d8fb301dba4e392e930bdf8d5ddf39ee9ae3f28e5c13271f8d214bdfd1c23598` |
| `fault-parts-borders` | 12 | The outermost layers and columns of the world | `8caf3570f250ea69ee2d48f8009af186a1b8d851aa2b236f6fcc6eb1bbcf90d7` |
| `fault-parts-damaged` | 14 | A damaged save and a folder without a name | `123d59905846b2a7c6aafb043c2a31d20b6ce0c7a32b1e42faa1d6ccf1f3a703` |
| `fault-parts-data` | 14 | Values that no run makes, the vertices of the star field and the time of the last play | `622e6de6541b05f8036fd9d09ebcedea22b1065e82bad63c2f28291feddab871` |
| `fault-parts-files` | 14 | Folders and files that no run of the world leaves | `ef14af56e058ac893e0c309f61ad6db37606680dd4b5851f704aba541cbc9190` |
| `fault-parts-net` | 14 | The network threads in each order, a cancelled connection, a missing skin | `fab4103511b36b7b1a6835af21df5827b99587c653b4ea375d9a8039beffb1db` |
| `fault-parts-iso` | 10 | The map image | `053cd81de7f3747deb8ccaa0ddb689a1b7d00b43edbec8819ac26fc272cd2f49` |
| `fault-parts-loop` | 16 | The game's own loop over a stand-in for its window | `7c2e097e97fb5d2265b618c48b0fba6fcd6f52cf5776ce20068ad80cc564359d` |
| `fault-parts-odd` | 16 | Checks that the game's own callers never fail | `1749b0b1818bc65bbd83e3f3e55d944e8ea56fe9b5c70d29583ede3219c89bbd` |
| `fault-parts-sound` | 10 | Sound code over a stand-in for the sound card | `5521cbbb68dff4d4c08244a13545033cf75aa2a8a2d97b70b9003de1fe7ecf5e` |
| `fault-parts-start` | 16 | The game's own start | `a27bb72d842d464cdf0c44430cf71ea0a7673288bac05cca72201435ffd87844` |
| `fault-parts-web` | 10 | Web code over stand-ins for the servers | `de658d3657b9208bf410a9721a43e21b26190aa359d859490f1862a9a8ce696f` |

### Client known gaps closed (official client JAR, JaCoCo 0.8.12)

17 headless and 8 connect cases aim at the 51 known gaps that the section below left, and two of them at planted
defects that no case detected ([Sensitivity sweep](../sensitivity-sweep.md)). The suite now has <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->136<!-- /worldline:value --> headless
and <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->36<!-- /worldline:value --> connect cases beside the real-window ones.

- Tested branches of the game code: `15,873` -> **<!-- worldline:value account.b173.client.tested -->17,240<!-- /worldline:value -->** of <!-- worldline:value account.b173.client.total -->18,030<!-- /worldline:value -->, or
  **<!-- worldline:value account.b173.client.tested_pct -->100.0%<!-- /worldline:value -->** of the reachable ones (`91.9%` before).
- Known gaps (`rare-state`): `51` -> **<!-- worldline:value account.b173.client.rare_state -->0<!-- /worldline:value -->**. Seven branches could not be closed: no code of the
  game can bring them about, so they are in the account as `guard`, each with its reason.
- Every branch that remains is in the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason.

| Case | Ticks | Targets | Trace sha256 |
| --- | ---: | --- | --- |
| `cov-last-carts-against-the-curve-tail` | 268 | Rings of rail with several carts, so that some enter a curve against its turn | `5e3c30b9aa47c585b3f479190384630c2180ac0c422178ce934ec01f4d29cddd` |
| `cov-last-cold-empty-columns-tail` | 221 | Rain and snow over columns with no ground in the coldest land, and a far ghast | `a4199ccbe9dd789b010b688b0d0442d09cb9eaea93b3dba685d67918844694c5` |
| `cov-last-crack-portal-boat-tail` | 238 | A cracked piston head, a cart boarded inside a portal, boats seen from right below, a player who dies in a cart that is gone in the same tick | `cf06534f35cbb7826bb0af28650c8fac1f4464ec3ffc4b579892307fb2cdadd4` |
| `cov-last-eggs-in-a-glass-room-tail` | 94 | A hundred eggs in a glass room, until four chickens come out of one | `076594e02665afde1b7e54c061f2e46f9942d55cbabac2b87e1301638a8add06` |
| `cov-last-fireball-off-the-map-tail` | 34 | A fireball that 360 TNT throw so far in one tick that it stops over land that is not loaded | `67a0124e106b2b8f9a2989be028f54ca74cc635546567a70fb451f53be730b12` |
| `cov-last-fireball-sent-back-tail` | 124 | A fireball hit back at its ghast before it is 25 ticks old | `5b2f0324ab7ac6206e7090c56c5f37c9710b2f7831c28ecf5381018ba7e8331a` |
| `cov-last-fireball-two-bodies-tail` | 858 | Fireballs that meet two carts in one tick, the later one in the list nearer | `e0c48077281ce718538c5576970542c9a469f50d9535ccd614edfdb6369f7480` |
| `cov-last-full-world-list-tail` | 84 | A list of worlds long enough to drag, saves without a name, statistics that the service sent earlier, a second start over the same saves | `dccd466df58011a7aaf1afde72e23c55b219276fb768bcbbfb502d06d93d9586` |
| `cov-last-hidden-columns-tail` | 94 | Textures loaded twice as the 3D glasses ask, and the test of what other parts hide, seen from exactly x = 0 | `755da69c5b4d132c5020eb3375d583f3e22e6a4118ba471660fce310b21de2d4` |
| `cov-last-look-around-tail` | 300 | A small room at the bottom of the world: a new look every tick, then TNT that throws animals around | `5b2f12a4844ce8a41c90c6f169468132b9e3c360406fa86f9c84a301b4425e74` |
| `cov-last-night-at-4096-tail` | 400 | Night at x = 4096, where the size of a table decides the order in which the spawner visits chunks | `90c6251c90dff07b8132b0bd0b0b509044e6bb30d82e6018ef1e1d959cd92838` |
| `cov-last-rare-ground-tail` | 45 | A snowy hill at the height where snow gives way, dead bushes with no sand under them, trees that find no room | `d07a3593b549b8e5c47eb3b7f7b4b20c11aeb6e0820184bcffa52ea0df3ddf4a` |
| `cov-last-record-title-tail` | 362 | The title of a record between two ticks, a death on a mount that is gone, a cart in a portal | `c8ababe3289a9c98ed6f1860f4d2950bca03d0007ca566a5408363f89e260a09` |
| `cov-last-region-cache-full-tail` | 162 | A paused game that writes at the corners of 66 region files, so the cache is emptied while it is full | `81576202e623a19f372bd3a16fa48369a877bae522421f498b357567f775463c` |
| `cov-last-sleep-on-a-ledge-tail` | 350 | Nights slept where a monster finds a place to stand beside the bed, and one with no way to it | `64a9b73ae236c583f2cb78ceee054213d31d30d38e19fd0ca93000aec031db9f` |
| `cov-last-steep-wet-land-tail` | 56 | Land that is wet, warm and as steep as the generator allows | `7c7809a05f10a423dacc5c4e081dee1660d494e783c9db83640aa73263533e51` |
| `cov-last-ten-minutes-tail` | 12934 | More than ten minutes of play: an item that grows old, an oven that runs dry under a full plate, the check for a paid account at tick 6000 | `eeadae314104c9b2cb06e43e7ec70c1e223b8796c37eb291b118eba5c16aadeb` |
| `mp-last-bucket-and-cake-tail` | 152 | Water poured where the same water stands, and the last slice eaten while the cake is dug | `f8ac48222cd49d1c410e98dade8185f01be07f23270bbe938813a5ed3db55cd8` |
| `mp-last-carts-both-ways-tail` | 488 | Carts that run round a ring in both directions, and a hook that is blown aside | `ab928cd3e1d2fae1857214b1d225239bcb160b5382ff4269a7855e765c2ffe08` |
| `mp-last-hook-turned-round-tail` | 298 | A hook blown across due north while the line is slow | `42b7a0531bf5b6ba08e7b52038c3cbde2c1dd6ee155b17104b52d3788f426bce` |
| `mp-last-moving-stone-tail` | 206 | Clicks on stones that a piston moves | `98224f2a0b04438e921c3a0e6d00cfcd8230eed6c9a5e78efff002ff7640cd3b` |
| `mp-last-pistons-on-things-tail` | 174 | A piston without its head goes back, one presses a boat to the floor, one pushes a painting | `15a32f2818afc78b4c38c32163e3e7b198695fa851e8fc07c35942d8b109d2d7` |
| `mp-last-same-tick-flights-tail` | 198 | Arrows whose speed is told twice in one tick, and a wolf that belongs to somebody else | `d7cef4f64121eeb516a6500c0e2c898c8e15e0b9776201f204d6a647aefe1add` |
| `mp-last-sand-on-a-slow-line-tail` | 238 | Sand that lands on a slab and sand that hangs in webs while the server is not heard | `8c2f92fd0632a24e166860541924adcbc4490b75cb49d91e6ca4a8b8cfe0a509` |
| `mp-last-slow-login-tail` | 144 | A slow line at the login, and snowballs and eggs whose speed is told twice in one tick | `b318df38e01c49a76a62b39f553f67323517618c9f1d9ad561a07994005a5aa4` |

### Client last gaps (official client JAR, JaCoCo 0.8.12)

14 headless and 2 connect cases aim at the 253 known gaps that the earlier cases left. Each froze after
4/4 matching runs, and no earlier hash changed. The suite now has 103 headless
and 28 connect cases beside the real-window ones.

- Tested branches of the game code: `15,738` -> **15,873** of 18,030, or
  **91.9%** of the reachable ones (`91.1%` before), with the measure of the section above.
- Known gaps (`rare-state`): `253` -> **51**. The new cases close part of them. The rest
  moved to another category after their code was read again.
- Every branch that remains is in the
  [branch account](../unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason.
- A script had at most 5,999 ticks then, so what needs five minutes of play stayed a known gap. So did
  what needs more than 256 region files, or packets of the server in an order that a run seldom gives.

| Case | Ticks | Targets | Trace sha256 |
| --- | ---: | --- | --- |
| `cov-rest-bed-under-the-sky-tail` | 934 | Nights in a bed near the greatest height, in solid rock up to the last layer: animals that find no place to start, and some that start where they cannot walk | `6a2c575243dc805fbd62b8d789e1225c7e54f02af12ffd36fae7418c83636969` |
| `cov-rest-carts-on-slopes-tail` | 520 | A cart taken from the pig that rides it, carts that run back and forth in valleys, powered slopes, a furnace cart sent back while it rolls | `0ce297e0ad53f06c8cd6265866d220a196a1a2c4b0fa721d1ed4495b95e501a7` |
| `cov-rest-door-on-crossed-ledges-tail` | 280 | A portal from the Nether that finds only ledges one block wide, crossed so that both directions fit | `9d9f468a6adde2c22fda8e187b76a1d9f6c0f3179db73c1ceb2fd84be1f8b214` |
| `cov-rest-edges-of-the-world-tail` | 466 | Fire in the rain, rain over an empty column, water and light at the lowest layer, an arrow that comes down in a peaceful world | `a631a5d42eb4de7d81b5d46cec5165b8dc4104c1129d50220e0ea4f58190ea66` |
| `cov-rest-glasses-and-lists-tail` | 490 | Red and blue glasses and occlusion queries turned on in the options, wires in every shape, lists clicked beside their rows, coloured text | `b5b81bd4d6240dcff5e96d2e082d4a3a77731180d8b5090f4667235887bb8dc2` |
| `cov-rest-long-wait-in-the-dark-tail` | 1510 | A room without light: a line in a small pool, sounds from the caves, slimes in the deep | `8750d3ba17fe0522f20fd76e8c39cac2cc2e2f67941344eb2e3a2840a60d320b` |
| `cov-rest-loose-ends-tail` | 423 | Rails pushed along by pistons, a blast beside a moving stone, a pig that dies on the hook, tall grass that burns in the rain, a catch in the rain | `15c935e0c130737a342292b0fa2d7786a170859c95c5a770a668cbcd2b218667` |
| `cov-rest-lost-sight-tail` | 690 | A ghast that loses its prey, a fall of half a kilometre, a player replaced while the hook is out, a bolt beside land that is not loaded | `eaa4a8e10791a4bd4855c92932504cbbb92c5dd67d847f7bd5e60e5df284e76c` |
| `cov-rest-mixed-company-again-tail` | 1249 | The crowd of the next case with other random draws: a fireball that starts beside its target, a spider that jumps back in daylight | `c73b516e84557271042c2cd35858d02b0b21bc5646de05229102dc24f3ce4206` |
| `cov-rest-mixed-company-tail` | 1249 | Skeletons and spiders in a pit with a player, a creeper shot by skeletons, a ghast struck by hand | `53444d7c82cd371155a74c2e29fb1cfda02d7976aed62916cc0af266e889d9b9` |
| `cov-rest-nights-in-a-glass-cell-tail` | 3814 | Nights in a bed that stands in rock near the top of the world, then in one that hangs in a glass cell in a dark hall | `a4b64d3cf4cb07efca6c242d70d8b68a62f46183942c8ef6c2d77547e4ff674f` |
| `cov-rest-pet-and-great-tree-tail` | 412 | A pet called through a wall to a place with few free cells, a great tree under a glass roof | `cd11675c5acde84e33db80961f539a2f76ea2c3ddb7ae0df46fb5c1fabade965` |
| `cov-rest-roads-through-the-nether-tail` | 1432 | Five portals between the worlds: beside an old one, without room, above the roof line, with room for one direction only, beside a shaft with no floor | `dd88d04e5dd3f718d631d20f3aa7c0f64ba5f177e73c02fe130792a8e0a4462c` |
| `cov-rest-small-things-tail` | 1553 | Arrows, eggs and hooks into a crowd, boats and carts pulled in by a rod, slabs climbed while sneaking, a cart boarded inside a portal | `c0acfc61fe3684c151deca6eb78d66e36ebdfef9b0f7447a663e0d6f0d121742` |
| `mp-rest-side-by-side-again-tail` | 1792 | The scenes of the next case with other random draws: the owner of a hook leaves while the hook is still out | `14fee76fd2736566fa08792c78ce0a6581b990c91d5689233f8863ca215a802b` |
| `mp-rest-side-by-side-tail` | 1792 | Bread that heals, blows, digging, sand that finds no place, a flood of explosions, pistons, wolves, boats and carts, a neighbour that dies, a journey that waits | `92237aeac7d33b7368083c72aa310c93e32b7441a408b1b321ef776c51eda098` |

### Client tail round 3 (official client JAR, JaCoCo 0.8.12)

Official-client JaCoCo 0.8.12 merged across the headless, connect and real-window runs as above.
BEFORE is the 83 cases of the fault-tail round against the ledger of that time (491 dead `logic`
and 14 dead `network` branches). AFTER adds five headless cases (`cov-tail-probes`,
`cov-world-edges`, `cov-place-faces`, `cov-projectile-tail`, `cov-block-neighbours`) for 55 headless, 20 connect and
13 real-window cases, and subtracts the ledger with two new rules (`local-const-only` and the
shadowed caller, [unreachable code](../unreachable-code.md) rules 18 and 19): 449 `b1.7.3 client` rows,
755 dead branches. The real-window execution data is that of the fault-tail round; the window
cases were verified 4/4 again with the driver of this round and their traces did not change.

| Category | Raw branches AFTER | DeadB BEFORE -> AFTER | Reachable branches BEFORE -> AFTER | Reachable methods AFTER |
| --- | --- | ---: | --- | --- |
| `logic` | 11,810 / 14,220 | 491 -> 607 | 11,606 / 13,729 (84.54%) -> 11,810 / 13,613 (86.76%) | 3,016 / 3,250 (92.8%) |
| `network` | 473 / 622 | 14 -> 31 | 473 / 608 (77.80%) -> 473 / 591 (80.03%) | 423 / 510 (82.9%) |
| `logic+network` | 12,264 / 14,842 | 505 -> 638 | 12,079 / 14,337 (84.25%) -> 12,283 / 14,204 (86.48%) | |
| `render` | 2,375 / 2,900 | 65 -> 106 | 2,374 / 2,835 (83.74%) -> 2,375 / 2,794 (85.00%) | 490 / 506 (96.8%) |

Per-class branch gains (raw): `TerrainTextureManager` (`0 -> 79/94`), `World` (`805 -> 840/984`),
`Minecraft` (`367 -> 379/516`, `getOs` and `getAppDir`), `BlockTorch` (`72 -> 83/88`),
`BlockLever` (`115 -> 121/140`), `EntityArrow` (`54 -> 59/74`), `EntitySnowball` (`36 -> 41/66`),
`BlockButton` (`102 -> 106/138`), `ChunkCache` (`51 -> 55/66`), `BlockLadder` (`51 -> 54/66`),
`Chunk` (`190 -> 193/212`), `EntityRenderer` (`222 -> 225/276`), `BlockDoor`, `BlockDispenser`
and `BlockPistonBase` (5 each). The 83 earlier cases kept
their frozen SHA-256 hashes (4/4 at this round's driver).

#### What stays uncovered in round 3

`logic` keeps 1,914 reachable branches unhit and `network` 119. An instruction-level reading of
the same execution data (each unhit branch with its method and source condition) gives these
groups; the counts are of that reading, which differs from JaCoCo's report by its filters:

- **Gameplay corners (`~1,080` `logic`, `~52` `network`):** one outcome of a condition the frozen
  cases evaluate but never decide the other way, for example a door half or a portal frame block
  removed in one order only, rail and minecart junctions, wolf and player AI, container clicks
  and GUI hit tests; each needs its own scripted situation.
- **Null, type and side guards (`~320` `logic`, `~16` `network`):** a `null` or non-`null`
  value, an `instanceof` outcome or the other side of `multiplayerWorld` at a call the cases
  never produce (for example `GuiIngame.field_933_a`, never assigned, or a singleplayer path
  inside a connect run).
- **Blocks never entered (`~160` `logic`, `~21` `network`):** conditions nested under a branch
  the cases never take (the first of the group decides the rest).
- **Window, launcher and shutdown code (`~24` `logic`):** `Minecraft.toggleFullscreen`, `resize`,
  `startMainThread`, `main`, the crash, close-request and out-of-memory paths of `run`, and the
  applet shutdown; the real-window driver keeps one 854 x 480 canvas and ends without a shutdown.
- **Server-side window sync (`15` `logic`):** `Container.updateCraftingResults`,
  `ContainerFurnace.updateCraftingResults`, `ItemStack.areItemStacksEqual` and
  `isItemStackEqual` run only from `Container.onCraftMatrixChanged`, which both
  `InventoryCrafting` hosts (`ContainerPlayer`, `ContainerWorkbench`) override.
- **Interval-dead (`15` `logic`):** `TerrainTextureManager.func_799_a` tests a column offset in
  `0..30` and a row in `2..159` against bounds outside those ranges.
- **Angle wraps, NaN guards, long horizons and save flags (`~51` `logic`):** interpolated
  rotations never step by 180 degrees, `World.func_28105_a` NaN vectors, objects resting 1,200
  ticks, and the `inGround` flag of a saved projectile, which only crafted NBT sets.
- **World border (`8` `logic`):** `setBlock` and `setBlockMetadata` past `±32,000,000` and above
  y 127, which no vanilla caller reaches with such coordinates in the scripted situations.
