---
title: Client simulation evidence
description: Tick-by-tick traces of the official Beta 1.7.3 client's singleplayer simulation, driven by scripted input, run headless and checked against a mapped twin.
status: active
since: 2.0
---

# Client simulation evidence

Evidence domain `client-simulation`, variant `vanilla`. The oracle runs the official Beta 1.7.3
client's singleplayer simulation tick by tick with no window, no wall clock and no audio, drives
it with scripted keyboard and mouse input, and writes the client's observable state after every
tick. A reimplementation replays the same script and diffs its own state against the trace; the
first divergent tick and field are found directly.

```text
java tools/harness/clientstep/ClientLockstep.java verify                # frozen evidence, 4 processes each
java tools/harness/clientstep/ClientLockstep.java freeze                # rewrite the frozen evidence
java tools/harness/clientstep/ClientLockstep.java verify:basics         # one evidence script
java tools/harness/clientstep/ClientLockstep.java freeze:basics         # refreeze one script
java tools/harness/clientstep/ClientLockstep.java basics                # one evidence script, unchecked
java tools/harness/clientstep/ClientLockstep.java generate-SEED[-TICKS] # seeded mixed inputs (1500 ticks)
CLIENTSTEP_SCRIPT=path java tools/harness/clientstep/ClientLockstep.java run
CLIENTSTEP_COVERAGE=1 java tools/harness/clientstep/ClientLockstep.java verify   # plus JaCoCo
```

JDK 21 is required (the runner refuses another feature release because `HashMap` iteration
order is part of the observed behaviour). The pinned inputs are those of the
`controlled-client-tick` smoke: the official client JAR
(`af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c`), the RetroMCP
`conf/mappings.tiny` (`c170d1fde77fccc36649fb2e09066e04670c835e00c0b46fcf6312c9560453a5`) and
the RetroMCP-recompiled client in `local/workspaces/b1.7.3/minecraft/bin` (run that smoke once
to create it). Hashes are checked on every run. Outputs go to `.worldline/clientstep/`; the
agreed trace of each evidence script is left at `.worldline/clientstep/<name>.trace`.

Resources: every JVM the runner starts has `-Xmx1g`. At most two game processes run at once: the
two mapped runs together, then the two official runs. With coverage on, only the first official
run carries the JaCoCo agent. Per-process traces, logs and run directories (world saves) are
deleted as soon as the four traces have been compared.

## Twins

Every run executes the script in two mapped processes and two official processes; all four
traces must be byte-identical.

- **Mapped twin**: the driver (`tools/harness/clientstep/driver`, package `net.minecraft.src`)
  compiled against the RetroMCP-recompiled client, with the official JAR's resources extracted
  beside it.
- **Official twin**: the same driver bytecode translated to official names by
  `ClientstepRemap` from `conf/mappings.tiny` (namespace `named` to `client`), running against
  the untouched official JAR. Members are resolved through the mapped class hierarchy; driver
  classes move to the default package beside the obfuscated classes; reflection targets are
  written as `@f:OWNER:FIELD` / `@m:OWNER:NAME:DESC` / `@c:CLASS` string constants and
  translated with them. A game member without an official name stops the build.

Two runs per twin prove run-to-run determinism; mapped against official proves the driver does
not depend on decompiler artifacts and that every name it touches maps to the same vanilla
member. Each process also reports where `net/minecraft/client/Minecraft.class` came from; the
runner requires `minecraft/bin` for mapped processes and `jars/minecraft.jar!` for official ones.

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/clientstep/ClientLockstep.java` | Single-file entry point: compiles `runner/` and starts `ClientstepRunner` |
| `runner/ClientstepRunner.java` | Selectors, input pins, evidence verify and freeze |
| `runner/ClientstepBuild.java` | Compiles the stand-ins, launcher and driver; remaps; extracts JAR resources |
| `runner/ClientstepTwins.java` | Runs 4 processes and compares their traces |
| `runner/ClientstepCoverage.java`, `ClientstepCategory.java` | JaCoCo report and class categories |
| `runner/ClientstepWorkspace.java` | Shared paths and process helpers |
| `launcher/ClientstepLauncher.java` | Class loader whose parent is the platform loader; rewrites game classes |
| `launcher/ClientstepRewriter.java` | Seeds every `new Random()`, replaces `System.currentTimeMillis()`/`nanoTime()` |
| `launcher/ClientstepRemap.java` | Builds the official twin from the mapped driver bytecode |
| `launcher/ClientstepScripts.java` | Seeded script generator (themes below) |
| `launcher/ClientstepTimeline.java` | The generator's tick cursor and input primitives |
| `launcher/ClientstepBlockEpisodes.java`, `ClientstepPlayerEpisodes.java` | World and player episodes |
| `launcher/ClientstepScriptCatalog.java` | Blocks, items, tools, mobs and weapons the episodes use |
| `driver/ClientstepMain.java` | Tick loop |
| `driver/ClientstepBoot.java` | Headless boot and world load |
| `driver/ClientstepInputs.java` | Input and setup op application |
| `driver/ClientstepFrame.java` | The chunk-relevant part of a rendered frame |
| `driver/ClientstepBoundaries.java` | The only substituted vanilla objects (render/audio/file boundaries) |
| `driver/ClientstepObserver.java` | The `client-trace 1` writer |
| `driver/ClientstepChunks.java` | Chunk, block and digest lines of the trace |
| `driver/ClientstepRandom.java`, `ClientstepClock.java` | Seeded generators and the virtual clock |
| `headless/org/lwjgl/**` | Worldline's LWJGL stand-ins (no natives, no window) |
| `evidence/` | Frozen scripts, SHA-256 files and the published `basics.trace` |

## Headless

No Minecraft window can appear, by construction, at four levels:

1. The process class path holds no LWJGL, JInput or audio JAR at all: only the driver, the
   Worldline stand-ins in `headless/` (`Display`, `GL11`, `Keyboard`, `Mouse`, `Cursor`,
   `LWJGLException`, all pure Java) and the client classes. `Display.isCreated()` is constantly
   false; every GL call reached is a no-op; any other LWJGL call fails with `NoClassDefFoundError`
   or `NoSuchMethodError` instead of reaching a native.
2. `-Djava.awt.headless=true`; the driver refuses to start unless
   `GraphicsEnvironment.isHeadless()`.
3. The runner removes `DISPLAY`, `WAYLAND_DISPLAY` and `XAUTHORITY` from each twin's
   environment, so even a native toolkit would have no display to connect to.
4. After boot and after every tick the driver requires `Display.isCreated() == false`; at exit
   each process prints `CLIENTSTEP_HEADLESS=awt:true,display:false,lwjgl-natives:false`
   (`org.lwjgl.Sys` is not loadable) and the runner rejects a run without that line.

`Minecraft.startGame` is never called. The driver performs its non-window steps in the same
order: `GameSettings(mc, runDir)`, `TexturePackList`, the `RenderEngine`, `FontRenderer`,
`EntityRenderer`, the stat writer, the inventory achievement formatter, `MouseHelper`, the nine
texture animations `registerTextureFX` registers, `RenderGlobal`, `EffectRenderer`, `GuiIngame`.
It skips the display, GL state, `Keyboard/Mouse/Controllers.create`, `loadSoundSettings`,
`ThreadDownloadResources` (network) and the main menu. `user.home` is the run directory, so
`Minecraft.getMinecraftDir()` never touches the real `~/.minecraft`.

## Boundaries

`ClientstepBoundaries` is the complete list of substitutions:

| Vanilla object | Substitute | Why it is safe |
| --- | --- | --- |
| `Minecraft` | subclass without an applet; a crash report fails the run | `displayUnexpectedThrowable` is abstract |
| `RenderEngine` | texture ids are 0, uploads and skin downloads are no-ops | `updateDynamicTextures` and every `TextureFX.onTick` still run (they draw `Math.random()`) |
| `RenderGlobal` | `render frames`: the vanilla object from its own constructor, GL calls go to the stand-in. `render none`: allocated without its constructor, re-render marks are no-ops | `playSound`, `spawnParticle`, `func_28136_a` (aux events), `playRecord`, `obtainEntitySkin`, `updateClouds` are vanilla in both modes; `render none` keeps `Block.leaves.setGraphicsLevel(fancyGraphics)` from `loadRenderers` |
| `LoadingScreenRenderer` | draws nothing | only draws |
| `SoundManager` | records the names it is asked to play | vanilla never loads the sound system here, so its play methods return before touching state |
| `StatFileWriter` | vanilla counters and achievements, no files or syncher thread | `readStat`/`hasAchievementUnlocked` are vanilla |
| `ISaveHandler` (`world flat` only) | vanilla `SaveHandler`, except that missing surface chunks are built flat | dimension -1 is generated normally |

The world is a real singleplayer world in `RUN_DIR/saves/world` (`SaveConverterMcRegion`,
McRegion files, `level.dat`, autosaves). `world generated` goes through `Minecraft.startWorld`;
`world flat` builds the `World` with the flat save handler and calls `changeWorld2` like
`startWorld` does. Then `displayGuiScreen(null)` takes in-game focus exactly as `GuiSelectWorld`
does after loading.

## Tick

For every tick the driver:

1. advances the virtual clock by 50 ms and recycles the `AxisAlignedBB` and `Vec3D` pools
   (`clearBoundingBoxPool`, `Vec3D.initialize`), as `Minecraft.run` does at the start of every
   frame; pooled objects are reused, so the reset point is observable;
2. applies the inputs for that tick: keyboard and mouse events are queued in the LWJGL
   stand-ins (where the real LWJGL would buffer them between frames), setup ops change state
   directly;
3. sets `Minecraft.isGamePaused` to `!isMultiplayerWorld() && currentScreen != null &&
   currentScreen.doesGuiPauseGame()`, as `Minecraft.run` does once per frame;
4. increments `Minecraft.ticksRan` and calls `Minecraft.runTick()` (the vanilla tick root: stat
   tick, `GuiIngame.updateTick`, `EntityRenderer.getMouseOver`, `PlayerControllerSP`, texture
   animation, screen input, in-game mouse and keyboard events, `clickMouse`, block digging,
   `updateRenderer` (rain particles, item swing), `World.updateEntities`, `World.tick`,
   `randomDisplayUpdates`, `EffectRenderer.updateEffects`);
5. with `render frames`, runs the chunk part of one rendered frame (below);
6. writes the observation.

### Render modes

The real client loads and populates chunks from two places: game logic, and the renderer.
`WorldRenderer.updateRenderer` builds a `ChunkCache` over its 18 x 18 x 18 block area, and
`ChunkCache` calls `World.getChunkFromChunkCoords`, which loads or generates the chunk. Which
renderers are rebuilt in a frame depends on the camera, so the script header chooses:

- `render frames`: after each tick the driver runs, in `EntityRenderer.renderWorld` order,
  `getMouseOver`, `setupCameraTransform`, `ClippingHelperImpl.getInstance`, a `Frustrum` at the
  camera, `RenderGlobal.clipRenderersByFrustrum`, the `updateRenderers` loop against the frame
  deadline, and `sortAndRender` for both passes (renderer repositioning when the camera moved,
  the distance sort, display lists). `RenderGlobal` is built by its own constructor and
  `changeWorld` runs `loadRenderers` at the default render distance (far: 26 x 8 x 26 = 5408 renderers over 400 blocks).
  The LWJGL stand-in keeps real single-precision modelview and projection stacks, and
  `GLU.gluPerspective` builds the reference GLU matrix, because the frustum test reads them
  through `glGetFloat`. Entity, particle, sky, cloud, weather and GUI drawing are not run; none
  of them loads chunks. The summary line carries `renders=<WorldRenderer.chunksUpdated>`.
- `render none`: no frame; chunks load only through game logic. This was the only mode before
  `render` existed and stays available for comparisons and faster runs.

Frame timing under the virtual clock: `updateCameraAndRender` passes the deadline
`previous frame end + 1/120 s` (default framerate limit) and `renderWorld` keeps calling
`updateRenderers` until it returns true or the deadline has passed. One frame per 50 ms tick means
the deadline is always past, so each frame makes exactly one `updateRenderers` call: two renderers
beyond 16 blocks (nearest in-frustum first) plus every dirty renderer within 16 blocks. Partial
ticks are 0, the vanilla `Timer` remainder when frames are exactly 50 ms apart.

On a 1500-tick walk across a generated world the renderer rebuilt 1514 renderers, and the two
modes loaded 455 and 445 chunks.

## Script format (`client-script 1`)

The first line is `client-script 1`. Header lines are `key value`; `#` starts a comment. Required
keys: `seed` (world seed), `world` (`flat` or `generated`), `render` (`frames` or `none`, see
render modes), `rand-seed`, `dist-seed`,
`math-seed`, `entity-seed`, `container-seed`, `display-seed`, `difficulty` (0..3),
`ticks` (1..5999), `digest-every`, `entity-radius` (blocks around the player whose entities are
traced). Inputs are `@ TICK OP ARGS...`; tick 0 inputs are applied after the world has loaded and
before tick 1. Block coordinates `x y z` are integers relative to the world spawn point
(`World.getSpawnPoint()`, printed as `origin`).

| Op | Effect |
| --- | --- |
| `key NAME down\|up` | keyboard event; NAME is `forward back left right jump sneak inventory drop escape`, `h1`..`h9` (hotbar keys) or an LWJGL key code |
| `mouse B down\|up` | mouse button event (0 attack/dig, 1 use/place/eat/ride/sleep, 2 pick) |
| `wheel N` | mouse wheel event |
| `turn DX DY` | `Entity.func_346_d(DX, DY)`, the mouse-look path (yaw += DX * 0.15, pitch -= DY * 0.15 clamped) |
| `look YAW PITCH` | sets rotation and previous rotation directly |
| `slot I B` | moves the pointer to the centre of container slot I of the open `GuiContainer` and queues press and release of button B (shift-click = `key sneak down` on an earlier tick) |
| `outside B` | press and release at GUI (0, 0), outside every window: drops the held stack |
| `button ID` | press and release on the open screen's `GuiButton` ID |
| `respawn` | the death screen's Respawn button, or Escape when another screen is open |
| `set x y z ID META` | `setBlockAndMetadataWithNotify` |
| `fill x1 y1 z1 x2 y2 z2 ID META` | `set` over the box, top layer first |
| `give SLOT ID COUNT DAMAGE` | inventory slot (0..35 main, 36..39 armour); ID 0 empties it |
| `clear` | empties main, armour and the cursor stack |
| `tp x y z` | feet position (doubles, relative), motion and fall distance zeroed |
| `time T` | `World.setWorldTime` |
| `health N` | player health |
| `spawn NAME x y z` | `EntityList.createEntityInWorld` at the cell centre, `entityJoinedWorld` |
| `item x y z ID COUNT DAMAGE` | `EntityItem` at the cell centre, pickup delay 10 |
| `kill R` | `setEntityDead` on every other entity within R blocks of the player |

Attack and use target whatever `EntityRenderer.getMouseOver` finds along the player's look, so
aiming is done with `look`/`turn` and the trace records the ray result. Riding a minecart or
boat, sleeping in a bed and entering a portal are all ordinary use clicks and movement.

## Trace format (`client-trace 1`)

Doubles and floats are raw IEEE-754 bits in lowercase hex; Random states are the 48-bit seed of a
`java.util.Random` in hex.

```text
client-trace 1
script <sha256 of the script bytes>
seeds world=.. rand=.. dist=.. math=.. entity=.. container=.. display=..
config world=.. render=.. difficulty=.. ticks=.. digest-every=.. entity-radius=..
origin <spawn x> <y> <z> player=<entity id>
i ...                                  (tick-0 setup inputs with results)
setup <summary>                        (state before tick 1, then its observation lines)
t <tick> <summary>
...observation lines...
i <op> <args...> [result]              (inputs applied before this tick's runTick)
threads <names>
end <line count>
```

`<summary>` is `time=<world time> rng=<World.rand> math=<Math.random() generator>
display=<randomDisplayUpdates calls> next-id=<Entity.nextEntityID> entities=<loadedEntityList size>
screen=<open screen or -> focus=<inGameHasFocus> dim=<player dimension>`, plus
`renders=<WorldRenderer.chunksUpdated>` with `render frames`.

Observation lines, in order:

- `p posX posY posZ motionX motionY motionZ yaw pitch g=<onGround> fall=<fallDistance> hp=<health>
  air=<air> fire=<fire> hurt=<hurtTime> sneak=<isSneaking> ride=<vehicle id or -> sleep=<sleeping>:<sleepTimer>
  portal=<timeInPortal> dead=<isDead>` (posY is the eye position, as `Entity.posY` is for the player);
- `inv slot=<currentItem> hash=<first 16 hex of SHA-256 of the I text>`, and `I <text>` whenever it
  changes: 36 main stacks, `|`, 4 armour stacks, `| cursor <stack>`, `| window <id>` and every slot of
  the open container (`id:count:damage` or `-`);
- `r -` / `r b x y z side hitX hitY hitZ` / `r e id hitX hitY hitZ`: `Minecraft.objectMouseOver`
  as `runTick` left it (the frame recomputes it afterwards; the next `runTick` recomputes it again
  before any click);
- `m x y z damage=<curBlockDamage> step=<dig sound counter> wait=<blockHitWait>` from
  `PlayerControllerSP`, when it changes;
- `e id name posX posY posZ motionX motionY motionZ [hp=..|item=.. age=..] [rider=id]` for every
  other entity within `entity-radius`, in `loadedEntityList` order (`name` is the `EntityList` id,
  or `PlayerSP`, `LightningBolt`, `FishHook`);
- `w <dimension>` when the world object changes (portal travel); the chunk view restarts;
- `c+ cx cz <hash>` / `c- cx cz`: chunks loaded or unloaded since the previous observation
  (`hash` is the first 16 hex of SHA-256 of the block then metadata arrays);
- `b x y z id meta`: every changed cell of a chunk that stayed loaded, sorted by x, z, y;
- `s NAME COUNT`: sounds the client asked `SoundManager` to play this tick (`fx:` for
  `playSoundFX`, `stream:` for records), in first-request order;
- `f NAME COUNT`: particles requested through `IWorldAccess.spawnParticle`;
- `x ID COUNT`: aux world events (`func_28136_a`: 1000-1005 sounds, 2000 smoke, 2001 block break);
- `fx a b c d`: live particles in the four `EffectRenderer` layers;
- `d <tick> blocks=.. meta=.. light=..` every `digest-every` ticks and at the last tick: SHA-256
  over all loaded chunks in (cx, cz) order, each an 8-byte big-endian `cx, cz` header and the raw
  array (light = sky-light then block-light nibbles).

The trace hash is the SHA-256 of the whole file.

## Determinism hazards

Each item was found in the decompiled client and is enforced or recorded by the driver. A
reimplementation must reproduce the same draws to match the trace.

| Hazard | Treatment |
| --- | --- |
| `World.rand`, the `distHashCounter` generator (`new Random()` in each `World` constructor) | rand-seed + n and dist-seed + n, n = worlds built before (the Nether world built on portal travel is n = 1) |
| `World.randomDisplayUpdates` builds a fresh `new Random()` on every call and passes it to every `Block.randomDisplayTick` (torch smoke, fire and lava sounds, portal particles) | display-seed + call index (one call per tick); it also draws 6000 values from `World.rand` per tick |
| `Entity.rand` | entity-seed + entityId. Particles are entities: every `EntityFX` takes an entity id and a seeded generator, so particles shift the ids of all later entities |
| `Math.random()` (one JVM-wide generator) | seeded with math-seed before boot and traced. Drawn every tick by the water, lava and fire texture animations (`TextureWaterFX` etc. via `updateDynamicTextures`), and by `EntityFX` constructors, `EntityItem`/`EntityLiving` constructors, the door aux sound and buckets |
| Other generators: chests, furnaces, dispensers (container-seed + blockID), `Item.itemRand` (-1), `TileEntityDispenser` (-2), `Explosion` (-3), `EffectRenderer` (-4, block hit and break particles), `EntityRenderer` (-5, rain particles and sounds), `GuiIngame` (-6), `Teleporter` (-7) | seeded by role; audio, menu and render-only generators get 0; an unknown site stops the run |
| `Minecraft.runTick` ignores mouse events when `currentTimeMillis() - systemTime > 200` (`systemTime` is set at the end of each tick and to 0 by `changeWorld`, so mouse events of the first tick after a world load are dropped) | virtual clock, 50 ms per tick; every clock call in every game class reads it |
| `runTick` starts `ThreadCheckHasPaid` (network) at `ticksRan == 6000` | scripts are limited to 5999 ticks; the driver fails if any thread other than the vanilla timer-hack sleeper runs |
| Frames versus ticks: the real loop runs 0..10 ticks per frame, recomputes `isGamePaused` per frame and applies mouse look in `updateCameraAndRender` between ticks | exactly one tick per frame; pause state recomputed before every tick; look is the `turn` op |
| Rendering loads chunks: `WorldRenderer` builds `ChunkCache`s and so loads and populates chunks around the camera, in frustum and distance order | `render frames` runs the vanilla renderer update path once per tick; `render none` leaves only logic loading |
| How many renderers a frame rebuilds depends on wall time (`renderWorld` loops until the frame deadline) | virtual clock: exactly one `updateRenderers` call per frame |
| The frustum depends on GL matrix arithmetic | single-precision matrix stacks in the stand-in, following the OpenGL 1.1 definitions; a driver that rounds differently could flip a renderer on a frustum edge |
| Spawned particles are filtered by distance to `renderViewEntity` (16 blocks) | vanilla `RenderGlobal.spawnParticle` runs |
| `fancyGraphics` changes `BlockLeaves` opacity through `RenderGlobal.loadRenderers` | applied in `changeWorld` (default options: fancy) |
| `GameSettings` reads `options.txt` from the data directory | a fresh run directory per process; difficulty comes from the script |
| Skin and cloak downloads (`ThreadDownloadImage`) | `obtainImageData` returns null; no thread |
| Session name | fixed `Worldline` |
| `AxisAlignedBB` and `Vec3D` come from pools that `Minecraft.run` resets at the start of every frame, not in `runTick`; without the reset the pools grow without bound, and a held pooled object is overwritten when the pool wraps | reset before every tick, as at frame start |
| `HashMap`/`HashSet` iteration | JDK pinned to 21 |
| World save timestamps (`level.dat` LastPlayed, `session.lock`, region timestamps) | virtual clock; files never feed back into state within a run |

## Generated scripts

`ClientstepScripts SEED TICKS OUT THEME [RENDER]` writes a script of episodes (`render frames`
unless RENDER is `none`). Each episode releases held
keys, presses Respawn or Escape, clears the arena 24 blocks above the spawn point (so terrain and
natural mobs do not interfere), kills nearby entities, builds a floor and a fixture, resets
health, inventory and position, and then plays seeded or systematic input:

| Theme | Content |
| --- | --- |
| `walking-surfaces` | walking, jumping, sneaking and turning on 45 floors: every common full block, slabs, stairs, snow layer, ice, soul sand, farmland, glass, leaves, cactus, fences, trapdoor, cobweb, beds, plates |
| `fluids` | still, flowing and deep water, still and flowing lava, a waterfall |
| `mining-hand`, `mining-wood-tools`, `mining-stone-tools`, `mining-iron-tools`, `mining-gold-tools`, `mining-diamond-tools` | 70 block types, each mined with the matching tool of that tier (shears for leaves, wool and webs), held for a seeded duration, then the drop is walked over |
| `placing` | 93 placeable blocks and items used on the floor, a wall, rails, water, farmland, sand, a sapling or a jukebox as each needs (signs, doors, beds, buckets, minecarts, boats, paintings, seeds, sugar cane, bone meal, records, bows, eggs, snowballs, fishing rod, cake, repeaters) |
| `combat` | 13 mob types with swords, axe, bow, shears, bone, bucket and dye, attack and use clicks while turning |
| `gui` | player inventory with 2x2 crafting, workbench crafting a wooden pickaxe, chest, furnace smelting iron with coal, dispenser fired by a redstone torch; random and shift clicks, drops outside |
| `vehicles` | minecart placed on rails and powered rails, boat placed on water; mount, drive, turn, dismount |
| `beds` | bed placement and sleeping at night (time skip, wake-up) and in daytime (refused) |
| `portal` | obsidian frame lit with flint and steel, the player walks in and is taken to the Nether |
| `exploring` | `world generated`: a long walk with jumps and turns across terrain (worldgen, caves, trees, lakes, chunk population) |
| `mixed` | seeded random mix of all of the above plus eating and hotbar, wheel and drop keys |

## Frozen evidence

| Script | World, render, ticks | Content | Trace SHA-256 |
| --- | --- | --- | --- |
| `basics` | flat, frames, 220 ticks | hand-written: every input kind once; trace published (`basics.trace`) | `8a9cc4b81655de45a4f455f0e938089003873ec74e2f55889436b5f999dd5ba0` |
| `basics-logic-only` | flat, none, 220 ticks | `basics` with `render none` | `fc6baa227f96e299548923d20415b74d6c985803018713d2d63a340746bbbd0c` |
| `walking-surfaces` | flat, frames, 3048 ticks | 45 floors | `789b2bdad10611769167f3e01550517134fdca9b8e238c4e83d6ca4af56ee01e` |
| `fluids` | flat, frames, 5906 ticks | water, lava, flowing, deep, waterfall | `1219be5249d848069cee573437647587cce2f36ed2542c806c501db0c319137a` |
| `mining-hand` | flat, frames, 5192 ticks | 70 blocks, empty hand | `db43b6ceeaf82b59d1371393a8d3801cc16a9d5ca95396a7b07e9877f7165c10` |
| `mining-wood-tools` | flat, frames, 5048 ticks | 70 blocks, wooden tools | `6ad77673299d52e26a374bbebb9ce4213c8af9de83a90c5d9ae0831dff13c95a` |
| `mining-stone-tools` | flat, frames, 4897 ticks | 70 blocks, stone tools | `2922a4b9bbb9ad37357d70c84dbabc12fe7771408ac5acaca2ece1da85eb8909` |
| `mining-iron-tools` | flat, frames, 5331 ticks | 70 blocks, iron tools | `8fd400b668cb0bb447dbbc332bc5829b98842328b2a40035a075b348798c093b` |
| `mining-gold-tools` | flat, frames, 5270 ticks | 70 blocks, gold tools | `94b433c5469e4001cf216f77a9dbd084fc80b52927ec60651390dd93c607b008` |
| `mining-diamond-tools` | flat, frames, 4958 ticks | 70 blocks, diamond tools | `317f12c1834cfef2036150b239661c327045d8fe609cd21ab76a093a5f06eb35` |
| `placing` | flat, frames, 4087 ticks | 93 placeable items | `d06e8f604964fa2147bd6e19e118fcc77de75fdab500f4869728f6a8559ecb2f` |
| `combat` | flat, frames, 5800 ticks | 13 mob types, 12 held items | `23b614e9b6b0ac2b4d30151b356e35b968784fc59d3ed1548e26da8ad1b33c27` |
| `gui` | flat, frames, 5675 ticks | inventory, workbench, chest, furnace, dispenser | `6af686bd1a5c5b3bc487956eda7a41f0b1b68e89ecca7f230dcfcb64e0680833` |
| `vehicles` | flat, frames, 5713 ticks | minecarts and boats | `e81c8b6b95a8ef1f8d0e2b1815d0e6f920cdb49176b24ccced57e17fa42d4c19` |
| `beds` | flat, frames, 5765 ticks | sleeping at night and by day | `a1844e512c68c962c38a7867ac8ff27a00bf51e04279facf93023e7be975ae9b` |
| `portal` | flat, frames, 5998 ticks | Nether portal built, lit and travelled | `648d0946b35cf9b7fe298eabd41e2202e61aff125a5406c69951f8ad97ecc2fa` |
| `exploring` | generated, frames, 3980 ticks | generated world, walking across terrain | `4342926a0357364eb3d747d9afb29abf060ce6140546b270c64661bf9f9e2145` |
| `generated-1732011015` | flat, frames, 5633 ticks | seeded mixed episodes | `5c1f7b35402294f5dbb5addffe9acad47ba0a20d2bfaf41ce707642a1959cc0c` |

`basics.trace` is published next to its script; the others are frozen by hash, and `verify`
leaves each agreed trace at `.worldline/clientstep/<name>.trace`. A full `verify` takes about 20
minutes with two game processes at a time.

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

Merged over all 18 evidence scripts (`CLIENTSTEP_COVERAGE=1 ... verify`):

| Category | Classes | Instructions | Branches | Methods |
| --- | --- | --- | --- | --- |
| logic | 406 | 86036 / 142131 (60.5%) | 7626 / 14138 (53.9%) | 2173 / 3370 |
| render | 104 | 28023 / 58309 (48.1%) | 1280 / 2896 (44.2%) | 257 / 509 |
| gl | 17 | 130 / 2677 | 3 / 188 | 13 / 79 |
| sound | 71 | 26 / 37375 | 0 / 3281 | 1 / 783 |
| network | 75 | 0 / 9866 | 0 / 550 | 0 / 518 |
| library | 44 | 677 / 4745 | 40 / 440 | 26 / 259 |

The largest uncovered logic remains in code a singleplayer overworld and Nether session does not
reach (`ChunkProviderSky`, `ChunkProviderLoadOrGenerate`, menu and statistics screens, the
drawing half of `EntityRenderer` and `GuiIngame`) and in mechanics no theme drives yet: redstone
circuits and pistons (`BlockRedstoneWire` 38%, `BlockPistonBase` 31%), wolves (29%), ghast
fireballs, and minecart rail logic (`EntityMinecart` 50%, `RailLogic` 54%).

## Limits

- One frame per tick at partial tick 0; a real client renders a variable number of frames per tick
  at varying partial ticks, and so rebuilds renderers at a rate that depends on its speed.
- Mouse look happens between ticks through `turn`.
- No multiplayer: `WorldClient`, packets and `PlayerControllerMP` are never constructed.
- Audio is observed as names only; the sound system is never loaded.
- Block changes are per-tick differences; a cell changed and restored inside one tick is not
  shown.
- `world flat` replaces only the surface generator; the Nether is generated by vanilla code.
