---
title: Client simulation
description: Tick-by-tick traces of the official Beta 1.7.3 client's singleplayer simulation, driven by scripted input, run headless and checked against a mapped twin.
status: stable
since: 2.0
---

# Client simulation

This page was `docs/CLIENT_LOCKSTEP.md`; PIN comments still cite that path.

Evidence domain `client-simulation`, variant `vanilla`. The oracle runs the official Beta 1.7.3
client's singleplayer simulation tick by tick with no window, no wall clock and no audio, drives
it with scripted keyboard and mouse input, and writes the client's observable state after every
tick. A reimplementation replays the same script and diffs its own state against the trace; the
first divergent tick and field are found directly.

```text
java oracles/client-simulation/ClientLockstep.java verify                # frozen evidence, 4 processes each
java oracles/client-simulation/ClientLockstep.java freeze                # rewrite the frozen evidence
java oracles/client-simulation/ClientLockstep.java verify:basics         # one evidence script
java oracles/client-simulation/ClientLockstep.java freeze:basics         # refreeze one script
java oracles/client-simulation/ClientLockstep.java basics                # one evidence script, unchecked
java oracles/client-simulation/ClientLockstep.java generate-SEED[-TICKS] # seeded mixed inputs (1500 ticks)
CLIENTSTEP_SCRIPT=path java oracles/client-simulation/ClientLockstep.java run
CLIENTSTEP_COVERAGE=1 java oracles/client-simulation/ClientLockstep.java verify   # plus JaCoCo
java oracles/client-simulation/ClientLockstep.java verify-VARIANT               # pinned loader/mod variant
java oracles/client-simulation/ClientLockstep.java freeze-VARIANT               # freeze a variant
CLIENTSTEP_CASE=basics java oracles/client-simulation/ClientLockstep.java verify-VARIANT
java oracles/client-simulation/ClientLockstep.java coverage-official[:NAME]       # official-only JaCoCo
java oracles/client-simulation/ClientLockstep.java connect-coverage-official[:NAME]
java oracles/client-simulation/ClientLockstep.java window-coverage-official[:NAME]
java oracles/client-simulation/ClientLockstep.java coverage-report               # merge XML/TSV reports
```

When a crowded host denies a game process a thread (`unable to create new native thread`), the headless
and connect runs play that case again from the start, twice at most. The receipt's `result` names each such
case and how often it restarted. Every other failure, and any difference between runs, fails at once.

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

- **Mapped twin**: the driver (`oracles/client-simulation/driver`, package `net.minecraft.src`)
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
| `oracles/client-simulation/ClientLockstep.java` | Single-file entry point: compiles `runner/` and starts `ClientstepRunner` |
| `runner/ClientstepRunner.java` | Selectors, input pins, evidence verify and freeze |
| `runner/ClientstepBuild.java` | Compiles the stand-ins, launcher and driver; remaps; extracts JAR resources |
| `runner/ClientstepTwins.java` | Runs 4 processes (or 2 variant processes) and compares their traces |
| `runner/ClientstepVariant.java`, `ClientstepVariants.java`, `ClientstepKnot.java` | Schema-3 client variant PINs, Knot launch and `verify-VARIANT` / `freeze-VARIANT` |
| `runner/ClientstepCoverage.java`, `ClientstepCategory.java` | JaCoCo report and class categories |
| `runner/ClientstepWorkspace.java` | Shared paths and process helpers |
| `agent/ClientstepAgent.java`, `ClientstepAgentRewriter.java`, `ClientstepHazards.java`, `ClientstepPolicy.java` | Instrumentation agent for loader variants: clock/Date/Random rewrites and hazard enforcement |
| `launcher/ClientstepLauncher.java` | Class loader whose parent is the platform loader; rewrites game classes (`@agent` mode skips rewrites for instrumented runs) |
| `launcher/ClientstepRewriter.java` | Seeds every `new Random()`, replaces `System.currentTimeMillis()`/`nanoTime()` and `new Date()` |
| `launcher/ClientstepRemap.java` | Builds the official twin from the mapped driver bytecode |
| `launcher/ClientstepIntermediaryRemap.java` | Translates the official driver bytecode to Babric intermediary (`net/minecraft/Clientstep*`) |
| `launcher/ClientstepScripts.java` | Seeded script generator (themes below) |
| `launcher/ClientstepTimeline.java` | The generator's tick cursor and input primitives |
| `launcher/ClientstepBlockEpisodes.java`, `ClientstepPlayerEpisodes.java` | World and player episodes |
| `launcher/ClientstepScriptCatalog.java` | Blocks, items, tools, mobs and weapons the episodes use |
| `driver/ClientstepMain.java` | Tick loop |
| `driver/ClientstepBoot.java` | Headless boot and world load |
| `driver/ClientstepInputs.java`, `ClientstepKeys.java`, `ClientstepGuiOps.java` | Input, key names, GUI pointer, typing and setup op application |
| `driver/ClientstepFaults.java`, `ClientstepFaultTexpack.java`, `ClientstepFaultSaves.java`, `ClientstepFaultNbt.java`, `ClientstepFaultStats.java` | Harness-boundary client fault ops (`options.txt`, saves/Alpha/read-only dirs, stats JSON/MD5, texture pack zips, auth proxy, connect error probes) |
| `driver/ClientstepPaidCheck.java`, `ClientstepTailAgain.java` | The check for a paid account at tick 6000; the `tail` ops for state that an earlier step left behind |
| `driver/ClientstepRejoin.java` | The `rejoin` op: quit and reload through the menus, one click per tick |
| `driver/ClientstepFrame.java` | The frame: `setPartialTime` and the vanilla `EntityRenderer.updateCameraAndRender` |
| `driver/ClientstepBoundaries.java` | The only substituted vanilla objects (render/audio/file boundaries) |
| `driver/ClientstepFlatWorld.java` | Flat-surface `ISaveHandler`/`IChunkLoader` boundary for `world flat` |
| `driver/ClientstepLoaderHooks.java`, `ClientstepModTrace.java`, `ClientstepJava8Reflect.java` | Loader lifecycle hooks, `FlattenedChunk` readers and `client-script 2` mod surface trace writer |
| `driver/ClientstepFeel.java` | `client-trace 2` feel observations and `EffectRenderer` spy |
| `driver/ClientstepAnim.java` | `client-trace 3` per-entity animation state writer |
| `driver/ClientstepPerception.java` | `client-trace 4` sound, particle and note-block events with their sources |
| `driver/ClientstepStats.java` | `client-trace 5` stat counter changes, achievement unlocks and refused triggers |
| `driver/ClientstepStatsFile.java` | `client-trace 5` stats files: the vanilla `StatsSyncher`, written and recorded |
| `driver/ClientstepObserver.java` | The `client-trace 1` to `client-trace 5` writer |
| `driver/ClientstepChunks.java` | Chunk, block and digest lines of the trace |
| `driver/ClientstepRandom.java`, `ClientstepClock.java` | Seeded generators and the virtual clock |
| `headless/org/lwjgl/**` | Worldline's LWJGL stand-ins (no natives, no window) |
| `driver/ClientstepWindowMain.java`, `ClientstepWindowHooks.java` | Real-window driver: the canvas window and the frame hooks (Real window) |
| `driver/ClientstepWindowInput.java`, `ClientstepWindowAudio.java`, `ClientstepWindowScene.java` | XTest input, sound variant and music observation, the title-screen capture |
| `runner/ClientstepWindowRunner.java`, `ClientstepWindowTwins.java` | Window selectors and the four window processes |
| `runner/ClientstepWindowDisplay.java`, `ClientstepWindowResources.java` | The private X display; natives, sound files and the OpenAL configuration |
| `runner/ClientstepWindowAudit.java`, `ClientstepWindowPixels.java`, `ClientstepWindowWav.java` | Headless against window comparison, framebuffer statistics, mixed audio summary |
| `evidence/window/` | Frozen real-window hashes and the sound manifest |
| `driver/ClientstepConnect.java`, `ClientstepNet.java` | Connect mode: the connection, the barrier and the `ei`/`mp`/`net` lines (Connect mode) |
| `driver/ClientstepPeer.java`, `ClientstepWire.java` | Connect mode: the second client, the calls into the wire oracle's barrier classes |
| `runner/ClientstepConnectRun.java`, `server/ClientstepServer.java`, `server/ClientstepServerFaults.java` | Connect mode: the official server process of each run, its main (`level.dat`, server ops) and fault/edge-packet ops (`drop`, `kick-login`, `access`, `s2c-edge`) |
| `evidence/connect/` | Frozen connect-mode scripts and hashes, the published `mp-wire-login.net` |
| `evidence/` | Frozen scripts, SHA-256 files and the published `basics.trace` |
| `census/run-loop/run-loop-census.tsv`, `census/run-loop/run-loop-census-1.2.5.tsv`, `gate/RunLoopCensusCheck.java` | Run-loop censuses (b1.7.3, 1.2.5) and their gate check (Run loop) |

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
| `Minecraft` | subclass without an applet, built with the vanilla default window of 854 x 480 (`Minecraft.startMainThread`); a crash report fails the run | `displayUnexpectedThrowable` is abstract; the window size sets the projection aspect, the frustum and the automatic GUI scale (2, a 427 x 240 GUI) as for a default client |
| `RenderEngine` | texture ids are 0, uploads and skin downloads are no-ops | `updateDynamicTextures` and every `TextureFX.onTick` still run (they draw `Math.random()`) |
| `RenderGlobal` | `render frames`: the vanilla object from its own constructor, GL calls go to the stand-in. `render none`: allocated without its constructor, re-render marks are no-ops | `playSound`, `spawnParticle`, `func_28136_a` (aux events), `playRecord`, `obtainEntitySkin`, `updateClouds` are vanilla in both modes; `render none` keeps `Block.leaves.setGraphicsLevel(fancyGraphics)` from `loadRenderers` |
| `LoadingScreenRenderer` | draws nothing | only draws |
| `SoundManager` | records the names it is asked to play (with `trace 4`, every call and its source) | vanilla never loads the sound system here, so its play methods return before touching state |
| `StatFileWriter` | vanilla counters and achievements, no files or syncher thread; with `trace 5` the vanilla `StatsSyncher` writes the stats files, and its two threads run on the main thread | `readStat`/`hasAchievementUnlocked` are vanilla |
| `ISaveHandler`, `SaveConverterMcRegion.getSaveLoader` (`world flat` only) | vanilla `SaveHandler`, except that missing surface chunks are built flat | dimension -1 is generated normally |

The world is a real singleplayer world in `RUN_DIR/saves/world` (`SaveConverterMcRegion`,
McRegion files, `level.dat`, autosaves). Both world kinds load through `Minecraft.startWorld`;
for `world flat` the save format (`ClientstepFlatWorld.Saves`) hands out the flat save handler. Then `displayGuiScreen(null)` takes in-game focus exactly as `GuiSelectWorld`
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
5. finishes the `Minecraft.run` iteration in vanilla order: `RenderBlocks.fancyGrass =
   fancyGraphics`; `SoundManager.func_338_a` (the listener; the boundary ignores it); one drain
   of the light queue with `World.updatingLighting()` (up to 500 queued block-light and
   sky-light updates); `Display.update()`, the stand-in's input poll, which hands the mouse
   motion queued since the last poll to `Mouse.getDX`/`getDY`; third person off while the
   player is inside an opaque block; the frame (below; with `render none` the same
   `updateCameraAndRender` call with `skipRenderWorld` set, so only its mouse look runs);
   `GuiAchievement.updateAchievementWindow()`; `Minecraft.screenshotListener()` (F2);
6. writes the observation.

Input timing follows LWJGL: key and button events, the key and button state `isKeyDown` and
`isButtonDown` read and the pointer position are those of the poll, so they are set when the
inputs are applied and stay so whatever the game consumes (a key pressed and released in one
tick reads as up); mouse motion waits for the poll in step 5 and is applied by that frame's
mouse look. A key event carries the character the key types on a US layout (Shift for capitals
and symbols; 0 for releases and keys that type nothing). The virtual clock also stands behind
`new Date()` in game classes, and the zone is UTC, so a screenshot gets a fixed name.

### Render modes

The real client loads and populates chunks from two places: game logic, and the renderer.
`WorldRenderer.updateRenderer` builds a `ChunkCache` over its 18 x 18 x 18 block area, and
`ChunkCache` calls `World.getChunkFromChunkCoords`, which loads or generates the chunk. Which
renderers are rebuilt in a frame depends on the camera, so the script header chooses:

- `render frames`: after each tick the driver runs the frame half of `Minecraft.run`:
  `PlayerController.setPartialTime` and the vanilla `EntityRenderer.updateCameraAndRender`. That
  is the mouse look, then `renderWorld` (`getMouseOver`, `setCurrentChunkOver` at the camera,
  `setupCameraTransform`, a `Frustrum` at the camera, `RenderGlobal.clipRenderersByFrustrum`, the
  `updateRenderers` loop against the frame deadline, `sortAndRender` for both passes (renderer
  repositioning when the camera moved, the distance sort, display lists), sky, `renderEntities`
  with every entity and tile-entity renderer, particles, block breaking and selection, weather,
  clouds and the hand), then `GuiIngame.renderGameOverlay` and the open screen's `drawScreen`.
  `RenderGlobal` is built by its own constructor and `changeWorld` runs `loadRenderers` at the
  default render distance (far: 26 x 8 x 26 = 5408 renderers over 400 blocks). Every GL call goes
  to the stand-in, which keeps real single-precision modelview and projection stacks; its
  `GLU.gluPerspective` builds the reference GLU matrix, because the frustum test reads them
  through `glGetFloat`. Drawing changes simulation state in a few places, and they are why the
  whole frame runs: the first render of a mob spawner creates its display Pig
  (`TileEntityMobSpawnerRenderer`, one entity id, the Pig's Random and its `Math.random` draws);
  the pause menu's `drawScreen` saves the level and two chunks per frame
  (`World.func_650_a`); `GuiSlot.drawScreen` handles list clicks from the polled mouse. The
  summary line carries `renders=<WorldRenderer.chunksUpdated>`.
- `render none`: no rendered frame (only the mouse look of `updateCameraAndRender` runs); chunks
  load only through game logic. This was the only mode before
  `render` existed and stays available for comparisons and faster runs.

Frame timing under the virtual clock: `updateCameraAndRender` passes the deadline
`previous frame end + 1/120 s` (default framerate limit) and `renderWorld` keeps calling
`updateRenderers` until it returns true or the deadline has passed. One frame per 50 ms tick means
the deadline is always past, so each frame makes exactly one `updateRenderers` call: two renderers
beyond 16 blocks (nearest in-frustum first) plus every dirty renderer within 16 blocks. Partial
ticks are 0, the vanilla `Timer` remainder when frames are exactly 50 ms apart.

On a 1500-tick walk across a generated world the renderer rebuilt 1514 renderers, and the two
modes loaded 455 and 445 chunks.

## Run loop

One driver iteration is one `Minecraft.run` frame with exactly one tick (steps 1 to 6 of Tick).
`census/run-loop/run-loop-census.tsv` is the census of that loop: every call and field write of
`Minecraft.run`, `Minecraft.runTick`, `EntityRenderer.updateCameraAndRender` and
`EntityRenderer.renderWorld`, read from the official JAR in RetroMCP names with its number of call
sites, and every vanilla method a client lockstep boundary overrides. Each row says, for the
client lockstep and for the render oracle twin, whether the call is `replayed` (called from the
driver or twin sources), `replayed(via CALL)` (reached inside another replayed call),
`skipped(reason)` or `reimplemented(PATH: proof)`. The render twin's frame and tick are described
in [the render oracle](rendering.md#run-loop).

`gate/RunLoopCensusCheck.java` runs in the default gate (step `run-loop-census`), over this
census and the 1.2.5 one (section Minecraft 1.2.5). With
the official JAR and the RetroMCP mappings present it fails when a vanilla call site is missing
from the census, when a site count changed, or when a row names a call the JAR does not make.
It always fails when a boundary override is not listed, when a `replayed` call is never made in
the driver or twin sources (a `replayed` boundary row must call the vanilla body through
`super`), when a `replayed(via ...)` row hangs off a call that is not replayed, or when a proof
file or heading is missing. Alone, after a gate run:
`java -cp .worldline/gate/classes RunLoopCensusCheck --strict`.

What the client lockstep skips, by census row:

- the crash and shutdown handlers (a failure ends the run) and the applet check;
- the window paths: close request, inactive window (`Display.isActive` is always true),
  fullscreen, canvas resize; the F7 key, which only moves `Display.update` within the frame;
- the once-a-second F3 text (`Minecraft.debug`) and its reset of `WorldRenderer.chunksUpdated`:
  `renders=` is the counter without that reset, an observation only;
- the F3 frame-time chart (`displayDebugInfo`, `prevFrameTime`), drawing only;
- `checkGLError`, `Thread.yield` and the `GL_TEXTURE_2D` enable before the frame.

Reimplemented: `startGame` (`ClientstepBoot`, see Headless), `Timer.updateTimer` (one tick per
frame at partial tick 0, the `Timer` result for 50 ms frames), the clock calls (the virtual clock)
and, among the boundary overrides, the music countdown (Music countdown, below) and the stats
syncher (`ClientstepStatsFile`).

The census's `window` column is the real-window driver (Real window): it runs the vanilla
`Minecraft.run` itself, so nearly every row is `replayed(via Minecraft.run()V)`, including
`startGame`, `Timer.updateTimer`, `Display.update`, the canvas size check and the F3 text; the
clock calls stay `reimplemented` (the virtual clock), the crash paths and the close request of a
window without a canvas stay `skipped`, and a boundary row is `-` where the window driver keeps
the vanilla object.

## Script format (`client-script 1`)

The first line is `client-script 1`. Header lines are `key value`; `#` starts a comment. Required
keys: `seed` (world seed), `world` (`flat` or `generated`), `render` (`frames` or `none`, see
render modes), `rand-seed`, `dist-seed`,
`math-seed`, `entity-seed`, `container-seed`, `display-seed`, `difficulty` (0..3),
`ticks` (1..20000), `digest-every`, `entity-radius` (blocks around the player whose entities are
traced). Optional key `occlusion on` makes the GL stand-in offer occlusion queries: nothing is drawn, so
every query is ready at once and says that the part can be seen. Optional key: `trace` (`1` to `5`, default `1`; `trace 2` opts into `client-trace 2`
feel observations, `trace 3` adds per-entity animation state, `trace 4` adds perception events,
`trace 5` adds statistics, achievements and the stats files). Inputs are `@ TICK OP ARGS...`; tick 0 inputs are applied after the world has
loaded and before tick 1. Block coordinates `x y z` are integers relative to the world spawn point
(`World.getSpawnPoint()`, printed as `origin`).

| Op | Effect |
| --- | --- |
| `key NAME down\|up` | keyboard event (with its US-layout character); NAME is `forward back left right jump sneak inventory drop escape`, `h1`..`h9` (hotbar keys) or an LWJGL key code |
| `mouse B down\|up` | mouse button event (0 attack/dig, 1 use/place/eat/ride/sleep, 2 pick) |
| `wheel N` | mouse wheel event |
| `turn DX DY` | mouse motion of DX, DY window pixels (LWJGL axes, DY up), integers; the next `Display.update` poll hands it to the mouse look of `updateCameraAndRender` (sensitivity, invert, F8 smoothing, in-game focus), so the camera turns in this tick's frame, after its `runTick`; at the default sensitivity the factor is exactly 1: yaw += DX * 0.15, pitch -= DY * 0.15 clamped |
| `look YAW PITCH` | sets rotation and previous rotation directly |
| `slot I B` | moves the pointer to the centre of container slot I of the open `GuiContainer` and queues press and release of button B (shift-click = `key sneak down` on an earlier tick); GUI coordinates become window pixels by inverting `GuiScreen.handleMouseInput` (the smallest pixel that maps back) |
| `outside B` | press and release at GUI (0, 0), outside every window: drops the held stack |
| `button ID` | press and release on the open screen's `GuiButton` ID |
| `respawn` | the death screen's Respawn button, or Escape when another screen is open |
| `set x y z ID META` | `setBlockAndMetadataWithNotify` |
| `fill x1 y1 z1 x2 y2 z2 ID META` | `set` over the box, top layer first; corners in either order |
| `give SLOT ID COUNT DAMAGE` | inventory slot (0..35 main, 36..39 armour); ID 0 empties it |
| `clear` | empties main, armour and the cursor stack |
| `tp x y z` | feet position (doubles, relative), motion and fall distance zeroed |
| `time T` | `World.setWorldTime` |
| `health N` | player health |
| `spawn NAME x y z [COUNT]` | `EntityList.createEntityInWorld` at the cell centre, `entityJoinedWorld`; `COUNT` puts more of them at the same point, and `Fireball`, which `EntityList` has no name for, is made directly |
| `frame PARTIAL` | `render frames` only: one more frame at this partial tick (0 to below 1) before the next tick, as a faster display draws it |
| `item x y z ID COUNT DAMAGE` | `EntityItem` at the cell centre, pickup delay 10 |
| `kill R` | `setEntityDead` on every other entity within R blocks of the player |
| `chat TEXT...` | `GuiIngame.addChatMessage` with the joined text |
| `weather clear\|rain\|thunder [TICKS]` | sets `WorldInfo` rain/thunder flags and durations (default 12000 ticks) |
| `lightning x y z` | spawns `EntityLightningBolt` via `World.addWeatherEffect` |
| `ambient N` | sets `World.soundCounter` (cave ambient countdown) directly |
| `music N` | sets `SoundManager.ticksBeforeMusic` directly |
| `egg N` | sets `EntityChicken.timeUntilNextEgg` on loaded chickens directly (the first egg takes 6000..11999 ticks) |
| `particle NAME x y z dx dy dz` | `World.spawnParticle` at doubles relative to the spawn point (for `footstep` and `snowshovel`, which no vanilla code spawns) |
| `rejoin` | with the pause menu open and `render frames`: the clicks a player makes, one screen per tick, all through the mouse event queue: this tick the pause menu's "Save and quit to title" (click sound, `leaveGameStat`, `changeWorld1(null)`, `GuiMainMenu`); the next tick the title screen's Singleplayer; the next a held press on the first world of `GuiSelectWorld`'s list, which that tick's frame selects (`GuiSlot.drawScreen` reads the polled button); the next the release and "Play Selected World", whose `selectWorld` loads the world inside `runTick` (`Minecraft.startWorld`). Each later click is written as an `i rejoin title\|select\|play X,Y` line; the world must be loaded on the fifth tick. Ticks without a world write `t` with `-` for the world fields and only the `s`, `f`, `x`, `fx`, perception and statistics lines |
| `statfile` | `trace 5` only: the canonical text of every stats file after this tick |
| `settings` | writes, in its `i` line, the `GameSettings` values `runTick` keys change: `hideGUI` (F1), `showDebugInfo` (F3), `thirdPersonView` (F5), `smoothCamera` (F8), `renderDistance` and the chat and fog key codes |
| `gui move\|down\|up\|click X Y [B]` | moves or clicks the pointer at GUI coordinates `(X, Y)` on the open `GuiScreen` (button `B`, default `0`), used for sliders, scrollbars, hover tooltips and list rows |
| `type TEXT...` | queues US-layout key press/release events (with Shift for capitals/symbols) for the joined text into the active text field or sign editor |
| `fault options missing\|malformed\|readonly\|unreadable\|restore\|reload\|save` | harness-boundary `options.txt` fault injection and `GameSettings.loadOptions`/`saveOptions` probes |
| `fault save ...` | harness-boundary save-directory faults: `corrupt-leveldat`, `corrupt-both`, `missing-leveldat`, `empty-name`, `alpha-world`, `corrupt-region`, `lock-tamper`, `lock-block`, `levelnew-block`, `map-corrupt`, `map-block`, `readonly-dir`, `restore`, `probe-errors`, `probe-alpha-loader`, `delete-world`, `clear-worlds` (permissions are always restored before run-directory cleanup) |
| `fault stats ...` | harness-boundary `stats/` faults (`bad-checksum`, `unknown-stat`, `malformed-json`, `fallback-old`, `fallback-tmp`, `bad-number`, `unreadable-dir`, `legacy-relocate`, `block-unsent`, `block-sent`, `restore`, `probe`) exercising `StatFileWriter` and `StatsSyncher` recovery |
| `fault texpack ...` | harness-boundary `texturepacks/` faults (`truncated`, `garbage`, `no-meta`, `bad-png`, `valid`, `remove`, `clear`, `refresh`, `probe`) exercising `TexturePackCustom` and `TexturePackList` |
| `fault screen-info` | logs the canonical open screen tag and `GuiConnectFailed` message/detail with local ports and server hashes normalized |
| `fault auth-proxy ok\|deny\|error\|off` | loopback HTTP `checkserver` responder for online-mode `NetClientHandler.handleHandshake` |
| `fault connect cancel\|refused\|unknown-host\|bad-port\|timeout\|overflow` | client-side connect/disconnect probes (`GuiConnecting` Cancel, `ThreadConnectToServer` catches, `NetworkManager` read timeout and send-queue overflow) |
| `tail stats-json\|paid-check\|isom-loadscreen\|os-dirs` / `tail isom-run SEED SIZE` | tail probes of vanilla code no input reaches in a headless run: the stats JSON codec and syncher, the offline paid check, the isometric preview canvas and `loadScreen`, `Minecraft.getAppDir` under each operating-system name `getOs` tells apart (`os.name` restored afterwards), and the preview's own render worker (`CanvasIsomPreview.run`, `TerrainTextureManager`) over a fresh save with that seed on a SIZE x SIZE canvas; the worker runs on the main thread and a watcher thread ends it when the canvas queue is empty |
| `tail stats-received` / `tail second-start` / `tail textures-again NAME...` | state that an earlier step left behind: a stats folder that holds only what the service last sent, a save loader built over a saves folder that is there already, and a texture engine that loads the named textures and then loads them all once more, as the 3D-glasses switch asks |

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

### Feel observations (`client-trace 2`)

Scripts with `trace 2` in their header emit `client-trace 2` (and append `trace=2` to `config`).
Existing `client-trace 1` scripts and their frozen hashes are unchanged.

With `render frames` the HUD, overlay, particle, weather and hand calls run in every frame at
every trace level, inside the vanilla `updateCameraAndRender`; in `trace 2` mode
`render none` still ticks `updateAchievementWindow` so toasts expire after 3000 virtual ms.
`SoundManager.playRandomMusicIfReady` runs its deterministic `ticksBeforeMusic` countdown and
reset without opening OpenAL.

Each tick (and `setup`) adds six client-feel observation groups after `fx`:

- **Particles:**
  - `pf NAME posX posY posZ motionX motionY motionZ` (IEEE-754 double hex bits) for every
    `EntityFX` added to `EffectRenderer` that tick (preserving `RenderGlobal.spawnParticle` names
    such as `bubble`, `splash`, `portal`, `largesmoke`, `snowballpoof`, `heart` and canonical
    `EntityFX` names `rain`, `digging`, `pickup`, `smoke` for direct `addEffect` calls);
  - `fxt TYPE=COUNT ...` (or `fxt -`): live particle counts across `EffectRenderer.fxLayers[0..3]`
    keyed by canonical `EntityFX` type in sorted order.
- **Sounds, music and cave ambient:**
  - `se NAME x y z volume pitch` (IEEE-754 float hex bits) for every sound call that tick in
    call order (`fx:` for `playSoundFX`, `stream:` for records, `music:random` when
    `ticksBeforeMusic` reaches 0);
  - `snd music=<ticksBeforeMusic> cave=<World.soundCounter> rain=<rainingStrength>
    thunder=<thunderingStrength> flash=<field_27172_i> bolts=<weatherEffects size>`.
- **Camera and overlays:**
  - `cam dist=<distanceWalkedModified> pdist=<prevDistanceWalkedModified> pcyaw=<field_775_e>
    cyaw=<field_774_f> pcpitch=<cameraPitch> cpitch=<field_9328_R>
    hurt=<hurtTime>/<maxHurtTime>@<attackedAtYaw>`;
  - `ovl water=<0|1> fire=<0|1> pumpkin=<0|1> portal=<0|1>:<prevTimeInPortal>:<timeInPortal>
    wall=<0|1> sleep=<sleeping>:<sleepTimer>`.
- **HUD state:**
  - `hud shake=<health<=4> anim=<slot0..8 animationsToGo> chat=<chatMessageList size>`;
  - `chat INDEX age=<ChatLine.updateCounter> <message>` for each entry in `GuiIngame.chatMessageList`;
  - `ach active=<0|1> info=<0|1> id=<statId or -> timer=<elapsed ms> | <title> | <text>` from
    `GuiAchievement`.
- **Held and dropped items:**
  - `hand equip=<equippedProgress> pequip=<prevEquippedProgress> swing=<swingProgress>
    pswing=<prevSwingProgress> swinging=<isSwinging>:<swingProgressInt>`;
  - dropped `EntityItem` lines (`e ...`) append `hover=<field_804_d>` (float bits) beside `age=`.
- **TextureFX state hashes:**
  - `tfx NAME <sha256>` (64-hex SHA-256 of `TextureFX.imageData`) for each registered `TextureFX`
    instance (`lava`, `water`, `portal`, `compass`, `clock`, `water-flow`, `lava-flow`, `fire-0`,
    `fire-1`; `other-<iconIndex>` for a `TextureFX` class outside that list).

### Entity animation state (`client-trace 3`)

Scripts with `trace 3` in their header emit `client-trace 3` (and append `trace=3` to `config`).
`client-trace 3` keeps all `client-trace 2` feel observations and adds one `a` line per
`EntityLiving` within `entity-radius` (including the player), in `World.loadedEntityList` order,
after `tfx`. Existing `client-trace 1` and `client-trace 2` scripts and frozen hashes are unchanged.

All floating-point fields are raw IEEE-754 float bits in lowercase hex; integer and boolean fields
are decimal ints and `0`/`1`:

- **Base `EntityLiving` fields:**
  - `a ID NAME swing=<field_703_S> limb=<field_704_R> plimb=<field_705_Q> body=<renderYawOffset>
    yaw=<rotationYaw> pitch=<rotationPitch> hurt=<hurtTime> death=<deathTime>`
  - (`field_703_S` = limb swing phase, `field_704_R` = limb swing speed/yaw, `field_705_Q` =
    previous limb yaw, verified in `EntityLiving` and `RenderLiving` bytecode).
- **Species-specific suffixes:**
  - **`EntityChicken`:** `wing=<field_752_b> pwing=<field_756_e> dest=<destPos>
    pdest=<field_757_d> wspd=<field_755_h> egg=<timeUntilNextEgg>`.
  - **`EntityWolf`:** `tail=<setTailRotation()> whp=<dataWatcher[18]> sit=<isWolfSitting()>
    tame=<isWolfTamed()> angry=<isWolfAngry()> tilt=<field_25048_b>:<field_25054_c>
    shake=<getWolfShaking()>:<field_25052_g>:<timeWolfIsShaking>:<prevTimeWolfIsShaking>`.
  - **`EntityCreeper`:** `fuse=<timeSinceIgnited>:<lastActiveTime> state=<dataWatcher[16]>
    power=<getPowered()> flash=<setCreeperFlashTime(0F)>`.
  - **`EntitySheep`:** `sheared=<getSheared()> color=<getFleeceColor()>`. Verified against Beta
    1.7.3 bytecode (`EntitySheep`, `ModelSheep1`, `ModelSheep2`): Beta 1.7.3 has **no** sheep
    grass-eating timer or grazing animation (added in Release 1.1); sheep only track sheared bit
    and fleece colour in `DataWatcher` byte 16.
  - **`EntityGhast`:** `atk=<attackCounter>:<prevAttackCounter> face=<dataWatcher[16]>`.
  - **`EntitySpider`:** `climb=<isOnLadder()>:<isCollidedHorizontally>`.
  - **`EntitySlime`:** `size=<getSlimeSize()> squish=<field_768_a>:<field_767_b>`.
  - **`EntitySquid`:** `spitch=<field_21089_a>:<field_21088_b> syaw=<field_21087_c>
    tent=<field_21083_i>:<field_21082_j>`.
  - **`EntityPig`:** `saddle=<getSaddled()>`.

### Perception events (`client-trace 4`)

Scripts with `trace 4` in their header emit `client-trace 4` (and append `trace=4` to `config`).
`client-trace 4` keeps every `client-trace 3` line except two and adds perception events. Existing
`client-trace 1`, `2` and `3` scripts and their frozen hashes are unchanged.

- The per-tick counts that `client-trace 1` writes as `s NAME COUNT` and `x ID COUNT` are written
  as `sc NAME COUNT` (sound requests) and `ax ID COUNT` (aux world events), so `s` and `x` have one
  meaning per file. `f NAME COUNT` stays.
- The `client-trace 2` `se` and `pf` lines are not written; `s` and `x` carry the same fields plus
  the tick and the source or type.

Perception lines come after the `a` lines, in the order the client made the calls. Floats and
doubles are raw IEEE-754 bits in lowercase hex; `TICK` is `0` for setup.

- **Sounds:** `s TICK SOURCE NAME x y z volume pitch` for every call that reaches `SoundManager`
  (float bits; `-` for x y z of listener-relative sounds). Sources:
  - `entity`: `World.playSoundAtEntity` is on the call stack (mob voices, steps, arrows, fuse);
  - `world`: any other positional call (`World.playSoundEffect`, aux events, the dig and break
    sounds `PlayerControllerSP` and `RenderGlobal` send directly, records);
  - `ui`: `SoundManager.playSoundFX` (GUI button clicks, the portal trigger and travel sounds);
  - `music`: a music selection by `playRandomMusicIfReady` (below).
  Records are `stream:NAME` (`stream:13`, `stream:cat`) and a stopped stream is `stream:-`.
  `RenderGlobal.playSound` drops sounds farther than 16 blocks (times the volume when the volume
  is above 1) before they reach `SoundManager`; those calls are not written.
- **Particles:** `x TICK NAME TYPE posX posY posZ motionX motionY motionZ`, one line per
  `EntityFX` added to `EffectRenderer`, with the position and motion the constructor left (double
  bits). `NAME` is the `RenderGlobal.spawnParticle` name, or `-` for a direct `addEffect` (rain,
  digging, pickup). `TYPE` is the `EntityFX` class (`bubble`, `digging`, `explode`, `flame`,
  `footstep`, `heart`, `lava`, `note`, `pickup`, `portal`, `rain`, `reddust`, `slime`, `smoke`,
  `snowshovel`, `splash`). A `spawnParticle` request that created nothing (more than 16 blocks from
  the camera, or an unknown name) is written with `TYPE` `-` and the requested position and motion.
- **Note blocks:** `n TICK x y z INSTRUMENT PITCH` for every `BlockNote.playBlock` (absolute block
  coordinates; `INSTRUMENT` is `harp`, `bd`, `snare`, `hat` or `bassattack`, or `?` when the last
  world sound before the particle was not a `note.` sound; `PITCH` is 0..24).
  Both values come from the two calls vanilla makes there: the `note.INSTRUMENT` sound and the
  `note` particle whose motionX is `PITCH / 24`.

The source and the note-block test read the call stack through `StackWalker`. The markers they
compare are `@m:` constants, so the official twin compares obfuscated names and descriptors and
both twins write the same line. Nothing in this path changes game state or draws a random number.

Music: as in `client-trace 2`, the driver runs the countdown of `ticksBeforeMusic` with the
vanilla `SoundManager.rand` (seeded 0 by the rewriter); when it reaches 0 the driver writes
`s TICK music music:random - - - <musicVolume> 1.0` and the `snd music=` field shows the new delay
(`12000 + rand.nextInt(12000)`). Which track would play is not observed. Why this restatement is
the vanilla countdown is in the next section.

#### Music countdown (CANONICAL)

The music countdown is the one piece of vanilla logic the driver restates instead of running,
because its real path cannot run headless: `SoundManager.playRandomMusicIfReady` returns at once
unless the static `SoundManager.loaded` is set, and setting it means
`SoundManager.tryToSetLibraryAndCodecs`, which builds a paulscode `SoundSystem`. Its constructor
starts the `CommandThread` and sleeps 200 ms of wall time (`snooze(200)`), and every play command
goes through that thread. The driver allows no thread beyond the vanilla timer-hack sleeper and
no wall clock, and the music pool would need the downloaded sound resources, which are not part
of `minecraft.jar`.

What the driver reproduces is the vanilla client on a machine where OpenAL cannot open a device,
with its resources installed. Read from the official JAR:

- `LibraryLWJGLOpenAL.init` turns the `LWJGLException` of `AL.create` into a
  `SoundSystemException`;
- `SoundSystem()` tries each library `SoundSystemConfig` lists (`LibraryLWJGLOpenAL`, added by
  `tryToSetLibraryAndCodecs`), and when `init` throws `SoundSystemException` it falls back to
  `init(paulscode.sound.Library)`, the silent library titled "No Sound";
- `SoundSystem.playing(name)` is false without a library or a source of that name, and otherwise
  returns `Source.playing()`, which is false while the source has no channel;
- the silent library never gives a source a channel: `Library.createChannel` returns null (and
  the base `Channel.playing()` is the constant false).

So `playing("BgMusic")` and `playing("streaming")` are always false and neither music nor a record
ever holds the countdown. `playRandomMusicIfReady` then reduces to: return unless
`musicVolume != 0`; if `ticksBeforeMusic > 0`, decrement it and return; otherwise draw a track
from the music pool (`SoundPool.rand`, a generator of its own) and, when the pool is not empty,
set `ticksBeforeMusic = rand.nextInt(12000) + 12000` from `SoundManager.rand`.
`ClientstepFeel.tickMusic` makes the same checks in the same order, reads and writes the vanilla
field, and draws from the vanilla `SoundManager.rand` (seeded by the rewriter like every other
`new Random()`, so the initial `rand.nextInt(12000)` of the field initializer is the vanilla
draw). The track draw is not made: `SoundPool.rand` feeds nothing else and no file is played.
Timing is the vanilla call site's: the override replaces only the method body, and
`PlayerControllerSP.updateController` calls it from `runTick` while the game is not paused,
exactly once per tick.

Below `client-trace 2` the countdown is not run. `SoundManager.rand` and `ticksBeforeMusic` feed
nothing but the music countdown and the `snd music=` field, which those traces do not write.

A client whose OpenAL works holds the countdown while a track or a record plays; that client is
not what this trace records. The intervention audit's CL-03 describes that client.

The `particle NAME x y z dx dy dz` input op calls `World.spawnParticle` with coordinates relative
to the spawn point. It exists for `footstep` and `snowshovel`, which `RenderGlobal.spawnParticle`
dispatches but no Beta 1.7.3 code spawns.

#### Perception scripts

| Script | What it plays |
| --- | --- |
| `perc-music-items` | note blocks on stone, sand, glass, planks and dirt plus a held-use harp sweep over all 25 pitches, pistons and sticky pistons, jukebox records 13 and cat with ejects, TNT lit by redstone (fuse, explosion), the pause-menu button click, the music timer, bow and arrow (shot, hit, pickup), snowball and egg throws, item pickup, eating, `footstep` and `snowshovel` through the `particle` op |
| `perc-mobs` | pig, cow, chicken, sheep, zombie, skeleton, creeper, PigZombie, spider, wolves and a ghast idle in closed cells and then suffocate (idle, hurt, death, explode particles); chicken egg, wet wolf shake, wolf taming hearts, a tamed wolf below half health, a provoked PigZombie, an angry wolf, a ghast attack, slimes attacking the player |
| `perc-world` | steps on ten floor materials, breaking ten materials with the right tools, a door, lever, button, pressure plate and chest, fire on netherrack, torches, redstone, a lava pool, flowing water, water meeting lava, an item in lava, a splash into deep water, rain, thunder and lightning, a Nether portal lit and travelled |

Beta 1.7.3 plays no sound for opening or closing a chest and none for eating; both are in the
scripts and their trace shows no `s` line for them.

### Statistics and achievements (`client-trace 5`)

Scripts with `trace 5` in their header emit `client-trace 5` (and append `trace=5` to `config`).
`client-trace 5` keeps every `client-trace 4` line and adds statistics lines after the perception
lines. Existing `client-trace 1` to `4` scripts and their frozen hashes are unchanged.

- **Counters:** `st TICK ID OLD NEW NAME` for every `StatFileWriter.readStat`, in call order: the
  stat id, the total before and after, and the translated stat name (which may contain spaces).
  Every scalar `StatList` counter, the four item families (`stat.mineBlock`, `stat.craftItem`,
  `stat.useItem`, `stat.breakItem`) and achievements go through it. `stat.playOneMinute` moves
  every unpaused tick.
- **Unlocks:** `au TICK ID NAME` after the `st` line of an achievement whose total was 0.
- **Refused triggers:** `ar TICK ID PARENT SITE`. `EntityPlayerSP.addStat` ignores an achievement
  whose parent is locked; nothing changes, so the line is read from the calls vanilla makes: a
  locked answer from `hasAchievementUnlocked` inside `addStat` that is not followed by `readStat`
  of the same achievement is the parent check. `PARENT` is the achievement asked about. `SITE` is
  the vanilla method that triggered it, from the call stack: `pickup`
  (`EntityItem.onCollideWithPlayer`), `craft` (`SlotCrafting.onPickupFromSlot`), `smelt`
  (`SlotFurnace.onPickupFromSlot`), `kill` (`EntityPlayer.onKillEntity`), `pig` (`EntityPig.fall`)
  or `rail` (`EntityPlayer.addMountedMovementStat`), and `?` for a caller outside that list. `ID`
  is the child of `PARENT` triggered from
  that site; for `craft` and `smelt` the one whose item has the `stat.craftItem` stat of the
  crafted item `ItemStack.onCrafting` has just counted; `?` if no single child fits. A trigger
  that keeps firing (`onARail` on every tick of a ride past 1000 blocks) writes a line each time.
- **Stats files:** `sf TICK PATH SIZE SHA256` whenever a file in `RUN_DIR/stats/` changed (`-`
  once it is gone), and `sfl PATH LINE` lines with its text after a `statfile` op and at
  shutdown. After the last tick the driver calls `func_27175_b` and `syncStats`, as
  `Minecraft.shutdownMinecraftApplet` does, and writes `shutdown` before those lines.

The stats file. `StatFileWriter` keeps the stats in `DATA_DIR/stats/` (`Minecraft.getMinecraftDir()`,
`~/.minecraft` for a real client, the run directory here). `StatsSyncher` names its files after
the lowercased session name: `stats_<name>_unsent.dat` (this client's counts), `.dat` (the copy a
stats server would send back, never written in singleplayer) and `.old` and `.tmp` for each.
`syncStats` writes the whole in-memory map to `_unsent.tmp`, deletes `_unsent.old`, renames
`_unsent.dat` to `_unsent.old` and `_unsent.tmp` to `_unsent.dat`. It is called from
`displayGuiScreen` (every screen that opens or closes), `changeWorld` and shutdown. Besides,
`func_27178_d` (every `runTick`) writes the same file whenever a stat has changed since boot and
100 ticks have passed since its own last write, or since the syncher was built. The format is
CRLF-separated text:

```text
{
  "user":{
    "name":"Worldline",
    "sessionid":"local"
  },
  "stats-change":[
    {"1000":1},
    {"5242880":1}
  ],
  "checksum":"<MD5 hex>"
}
```

The checksum is `BigInteger(1, MD5("local" + guid,value,guid,value,...)).toString(16)` (no leading
zeros) over the entries in file order, where `guid` is the `AchievementMap` GUID of the stat id.
Vanilla lists the entries in `HashMap` order of `StatBase` identity hashes. No two JVMs agree on
that order, and the two twins do not either, so the trace never holds the raw bytes: each file is
read back with the vanilla reader `StatFileWriter.func_27177_a` (which fails the run on a checksum
mismatch) and written again with the vanilla writer `func_27185_a` with the entries in stat id
order. `SIZE`, `SHA256` and the `sfl` text are of that canonical file. A reimplementation that
sorts its entries by stat id must produce those bytes exactly.

The two `StatsSyncher` threads never start: the receive thread the constructor starts (which
finds no server copy) and the send thread of `func_27178_d` run on the main thread at the point
vanilla starts them, so the periodic write lands on the tick vanilla schedules it.

#### Statistics scripts

| Script | What it plays |
| --- | --- |
| `stat-achievements` | the 15 achievements other than `onARail` in prerequisite order; first refused triggers for `mineWood`, `killCow`, `buildWorkBench`, `buildBetterPickaxe`, `makeBread`, `buildFurnace`, `killEnemy`, `flyPig`, `acquireIron` and `cookFish`; `openInventory` counted twice; crafting in the 2x2 and 3x3 grids, smelting, zombie kills, a pig fall; a `statfile` checkpoint |
| `stat-rail` | the prerequisites of `onARail`, then a 1010-block minecart ride: refused on every tick past 1000 blocks, then, still seated at the far end, iron is smelted (`acquireIron`) and the cart relaunched (`onARail`) |
| `stat-counters` | jumps, drops, a placed block, dirt dug by hand, stone dug with a pickaxe that breaks, ladder climbing, a fall, diving, swimming, a boat, a pig killed with a sword, a fish caught, `rejoin` (`leaveGame`, `loadWorld`, `startGame`), a `statfile` checkpoint, death by the player's own arrow (`playerKills`, `deaths`), respawn |

`onARail` needs its own script: `EntityPlayer.addMountedMovementStat` compares the straight-line
distance from where the ride started (`ChunkCoordinates.getSqDistanceTo` returns the square root)
with 1000, so the ride is 1000 blocks long.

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
| `runTick` starts `ThreadCheckHasPaid` (network) at `ticksRan == 6000` | in that tick the request goes to the loopback stub of `fault auth-proxy error` and the driver waits for the thread (`ClientstepPaidCheck`), so nothing leaves the machine; the driver fails if any other thread than the vanilla timer-hack sleeper runs |
| Frames versus ticks: the real loop runs 0..10 ticks per frame, recomputes `isGamePaused` per frame and applies mouse look in `updateCameraAndRender` between ticks | exactly one tick per frame; pause state recomputed before every tick; `turn` is mouse motion for the frame after the tick |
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
| `basics` | flat, frames, 220 ticks | hand-written: every input kind once; trace published (`basics.trace`) | `5e276fa36d5862dcfd94f83759af6cd2a82516b73ef64b2987dfca81a95b31fc` |
| `basics-logic-only` | flat, none, 220 ticks | `basics` with `render none` | `fdc872f7c2e9c164522bff2d2fccb64ae0c19810647ebf3aa8daf880b2e0ad8b` |
| `walking-surfaces` | flat, frames, 3048 ticks | 45 floors | `89c9d6ab87acab1e7f843f99201779ccfe6c24fad9e4d959b1708cf0319734a0` |
| `fluids` | flat, frames, 5906 ticks | water, lava, flowing, deep, waterfall | `14b3d31a63cfab92a8584ffb6b9bd21ca20be65fa83d24692a272bd054646c5b` |
| `mining-hand` | flat, frames, 5192 ticks | 70 blocks, empty hand | `470839b145e25d9c729911339f26bb057c47f879f3c0413e3ef68a154d7bad7a` |
| `mining-wood-tools` | flat, frames, 5048 ticks | 70 blocks, wooden tools | `5f5680b1dc7b51c985657ebe2a3973236ca6226212cdc0be55f71c386f96e9e7` |
| `mining-stone-tools` | flat, frames, 4897 ticks | 70 blocks, stone tools | `988ece6508bcb6f09d2e1d1de1ba748fdf27ddd0304c4d983fa917fd23fb9eab` |
| `mining-iron-tools` | flat, frames, 5331 ticks | 70 blocks, iron tools | `8fcccbf108b0462da5fae964ee413219a8d6b6d5a73dd51317b12a22cb5c0c0b` |
| `mining-gold-tools` | flat, frames, 5270 ticks | 70 blocks, gold tools | `f412ee6db49c9f4142b77cbcfcfc3e12430ec86bf367df1673416b047144cf80` |
| `mining-diamond-tools` | flat, frames, 4958 ticks | 70 blocks, diamond tools | `723fd30c8a6b6d89c52348f42f3749ac1f0e78428e47c40ff2489fe80eea5b64` |
| `placing` | flat, frames, 4087 ticks | 93 placeable items | `e1d421e5cb76139089b1fe8a27dcbba6c113c3d5629e3bc49babc05cfe7df545` |
| `combat` | flat, frames, 5800 ticks | 13 mob types, 12 held items | `8799ebf0430a7717dd901a21769f31e977ea1eee7481d5fbc5c36736efdb027d` |
| `gui` | flat, frames, 5675 ticks | inventory, workbench, chest, furnace, dispenser | `0236a9952a1a427bd0f7a423819831b3093d1d74b8de49d544581bd33df7d244` |
| `vehicles` | flat, frames, 5713 ticks | minecarts and boats | `0c8355a308fe66d010d9b344bf6696dab7085413dfb8254270c857bcd4e0d3d7` |
| `beds` | flat, frames, 5765 ticks | sleeping at night and by day | `aefca6e460b6cc77322f0252e9246a29bcce17fee8eb2e589fdcb5adde307e0c` |
| `portal` | flat, frames, 5998 ticks | Nether portal built, lit and travelled | `cb38fde8eca1a4aa7e12f68db282c2f6ea93fc9d7521b08ffa756309be2c2609` |
| `exploring` | generated, frames, 3980 ticks | generated world, walking across terrain | `37b14df6d5d5cf59ff9df1c80738a7e9b31fcd04fc32eacbdf6b9dd81a930d77` |
| `generated-1732011015` | flat, frames, 5633 ticks | seeded mixed episodes | `53914c8ea92b788ea1748740b67b50a50f71b6725de28c2944e08d9cb2620182` |
| `feel-steps` | flat, frames, trace 2, 280 ticks | all 9 step-sound materials, glass/sand break, view bobbing, music timer, equip/swing | `efb503e37776096a5c1f5374fc5c74ef8c7043563280f62ef78736c21414e847` |
| `feel-hazards` | flat, frames, trace 2, 340 ticks | swimming, pumpkin, in-wall, fire/lava, zombie hurt camera, heart shake at `<= 4` HP | `319b7af32fa5be3ee7f3a87e163c741a4b0fe5ba3cc51e71580e2bd753ab8cc5` |
| `feel-hud-bed` | flat, frames, trace 2, 380 ticks | achievements + 3000 ms expiry, dropped item hover/pickup animations, chat ages, bed sleep | `ccbbda83b76eb063d7b8884629b345c56212022d6f3a8351e4de5862a65f9765` |
| `feel-weather-portal` | flat, frames, trace 2, 360 ticks | cave ambient, rain/thunder/lightning, snowball/heart particles, Nether portal + TextureFX | `212d0e8478220fdd7bea3e86d64d13aac2aa8ed57dbaceecd6fe3c0287c91798` |
| `cov-redstone-pistons` | flat, frames, trace 3, 780 ticks | redstone wire/torches/burnout, 4-delay repeaters, 4-wall buttons/levers/trapdoors, plates, doors, 5-instrument note blocks, dispenser, regular/sticky pistons, TNT chains | `b30043db50847b4a9b9c72f9204adc999ecea85fb562b7cd5062e58e744a5aa1` |
| `cov-wolves` | flat, frames, trace 3, 680 ticks | wolf begging head-tilt, bone taming, sit/stand, raw/cooked pork healing & tail angle, wet shaking, follow/teleport, owner defense, angry pack, hunting sheep | `e96f37802e9d241cd2ca2ad2cf80357de237dd6709ca9169948c3afbf9057d06` |
| `cov-nether-combat` | flat, frames, trace 3, 640 ticks | Ghast targeting/attackCounter/face/fireball deflection & explosion, PigZombie pack provocation, Slime squish & splitting, lightning-charged Creeper & Pig conversion | `0e80d4eb350b420870294fee8ebc0722ec048d70a4c0760c8d3fb68d2aeef112` |
| `cov-vehicles-rails` | flat, frames, trace 3, 680 ticks | straight/curved/sloped/powered/detector rails, RailLogic T-junction, rideable/chest/furnace minecarts, cart collisions, saddled pig + fall, boat break & wall crash | `a56b8a752015601df3dda6c194682ae4e68152d3b1d538782eaced237358c433` |
| `cov-mobs-anim` | flat, frames, trace 3, 680 ticks | Chicken gliding/wings/egg, Cow milking, Sheep dye/shear, Squid swim/suffocate, Spider wall climb/pounce, Creeper fuse/block-cancel/explode, Skeleton/Zombie shade & sunburn | `e2cf3a65437459259a9f0d2bdf477ab86637ffe62f1c12a96066ffac31972007` |
| `cov-world-interactions` | flat, frames, trace 3, 640 ticks | double chest (`InventoryLargeChest`), 4-wall ladders, fishing rod water & mob hook, eggs/snowballs, fire spread & rain extinguish, wheat growth/bonemeal/trample, 4-wall paintings | `ca902adffb18ab8cedf8a8cf0ec2851316434119e0957efc3b65ddc0351430b0` |
| `perc-music-items` | flat, frames, trace 4, 580 ticks | note blocks (5 instruments, 25 pitches), pistons, jukebox records, TNT, menu click, music timer, bow, snowball, egg, pickup, eating, `footstep`/`snowshovel` op | `2442bcb5ff61bdee564d14a046e64951a3495e85d782deda1dfb57a2c37d85a0` |
| `perc-mobs` | flat, frames, trace 4, 1000 ticks | every mob's idle, hurt and death voice, egg, wolf shake/whine/growl/hearts, provoked PigZombie, ghast attack, slime attack | `45485ba48b3011f3bebbffcb32f1edd5504dc1dcb0dfcb624fc3c87f0177634d` |
| `perc-world` | flat, frames, trace 4, 1480 ticks | ten step materials, ten broken materials, door, lever, button, plate, chest, fire, torches, redstone, lava, water, splash, rain, thunder, Nether portal | `3257b440a0c401288ff61ad57192519573c565c90f71669aadc5e6b698381fe1` |
| `settings-keys` | flat, none, 60 ticks | F1, F3, F5 and F8 toggles, the fog key (+1, Shift -1), the chat key (no screen in singleplayer), the same keys ignored with the inventory open, each read back by the `settings` op | `7ab8f885994f23d601d245e1305fbd887b41cfaacc2e3b8ce3ff7096a32631ad` |
| `stat-achievements` | flat, frames, trace 5, 1357 ticks | 15 achievements in prerequisite order, 10 refused triggers, crafting, smelting, kills, a pig fall, stats file checkpoint | `26192e573b8a0d608efbf813d6e7e64b645f2eef68ae3b626a7ef4ac2576f222` |
| `stat-counters` | flat, frames, trace 5, 1953 ticks | every singleplayer scalar counter, mined/used/broken item families, fishing, rejoin, death by own arrow, stats file checkpoint | `c34df28db379eb8f835bb18f7005384b991d6ff38433b641ba10ddb254adaca5` |
| `stat-rail` | flat, frames, trace 5, 3081 ticks | `onARail` refused past 1000 blocks, then unlocked after smelting iron seated at the far end | `50f5e3cd889b09ce0bb904a8298eb2301c291a68dd8668290b66fe55cc679011` |
| `cov-gui-menus` | flat, frames, trace 5, 440 ticks | `GuiAchievements`, `GuiStats`/`SorterStats*`, `GuiOptions`/`GuiSlider`, `GuiVideoSettings`, `GuiControls`, `GameSettings`, `GuiMainMenu`, `GuiTexturePacks`, `GuiMultiplayer` (Ctrl+V clipboard), `GuiSelectWorld`/`GuiCreateWorld`/`GuiRenameWorld`/`GuiYesNo`, `EntityRenderer` anaglyph/bobbing | `70d977d2a1ab7d344876d8c6fb4ee81ae713c26617ac305c6bdfa2215b660fa8` |
| `cov-inventory-maps` | generated, frames, trace 5, 520 ticks | desert `WorldGenDeadBush` (`643624197790184391`), `ItemMap`/`MapData`/`MapStorage`, `ItemSlab` tooltip hover, `BlockChest`/`BlockLockedChest`, `TileEntityFurnace`, full `InventoryPlayer`/`SlotArmor`, `rejoin` NBT reload | `6dde0e96804f94852086c7e909c8c4b13ed6ddfc8745f9abef0767ad3cce28bc` |
| `cov-blocks-redstone-tail` | flat, frames, trace 4, 660 ticks | `BlockSign` (standing + 4-wall + pop-off), `BlockFire` (6 faces + rain + punch), buttons/levers/torches/ladders/trapdoors/doors, redstone step-up, moving piston + TNT explosion (`TileEntityPiston.getBlockMetadata`), `BlockDispenser`, `BlockBed` + Nether bed/water | `21d1f1ffa16438cc2b00a799873bfeee6f40596d1d11ba5b04e3fdd31996d06c` |
| `cov-rails-minecarts-tail` | flat, frames, trace 5, 520 ticks | `RailLogic` 4 T-junctions (powered & unpowered), 4-way cross, 4 curves, 4 ascending slopes, 10-block powered-rail chains (`BlockRail`), all 3 `EntityMinecart` types (ride, fuel, chest, destroy, `rejoin` NBT reload) | `cd0dfa9238f7e6639074bf2e1a2f6ab12d7e0dacc2d499154bd8a549dfefe6c5` |
| `cov-blocks-placement-tail` | flat, frames, trace 5, 620 ticks | hand-placed/broken directional blocks on all 4-6 faces (`BlockButton`, `BlockLever`, `BlockTorch`, `BlockLadder`, `BlockTrapDoor`, `BlockDoor`, `BlockStairs`, `BlockPumpkin`), 4-dir beds/dispensers/furnaces, 6-dir pistons, 4-delay repeaters, full furnace smelt/burnout | `15de981ff8820f9300d7ebfd2665c429338bf2ce0f35dec92febcf4b307a4a84` |
| `cov-entities-world-tail` | generated, frames, trace 5, 640 ticks | wolf pack/tame/heal/alert, charged creeper, slime split, ghast fireball, fishing rod water/mob/snap/slot-switch, boat crash, 4-wall paintings, arrow/egg/rejoin, hazards, Overworld<->Nether roundtrip with X & Z portals | `16d4dc7bcb941b5f5d6fc3bb0308a2c3d431f342e203ab9defd9f8e578180ec0` |
| `cov-container-chest-furnace` | flat, frames, trace 5, 580 ticks | `BlockChest` 4 single/double orientations, all 5 blocked & `canPlaceBlockAt` rejections, 6 furnaces covering all fuel types/burnout/2-ingot smelt/output conflict, `Container.slotClick` subtype/maxStack=16/`SlotCrafting`/`SlotArmor`, `ItemBucket` milk & 6 faces, indirect redstone | `9ecda5f3f69e94af4dfb216bf8e6d8d281f843ea86bd160ff71575662619f014` |
| `cov-entities-world-tail2` | generated, frames, trace 5, 580 ticks | snowy Taiga (`2468596843302926430`, chunk `(4,8)`) snow rendering (`EntityRenderer.renderRainSnow`), F8/F5/water-fog/lava-fog, all 4 difficulties (Peaceful/Easy/Normal/Hard), standing wolf/skeleton/teleport, Nether Map & water/lava buckets | `08d3053ac3af172e8998edc576c5a73ca9bcee97191aaee01bfc9532673c2746` |
| `cov-tail-sweep` | flat, frames, trace 5, 620 ticks | normal & charged creeper explosions, lava ignition, mob spawner, falling sand onto torch/floor/void, bonemeal/dye, double doors, snow-layer reed/redstone, `GuiEditSign` keys/clamp, arrow wall-break & skeleton arrow, boat shatter, occupied minecart, rain+Nether (`WorldChunkManagerHell`) | `1b7a317c95993d70f5fdb7f7e0e967bd2acd0bf19105417353dc7c45f4e3264a` |
| `cov-tail-precision` | flat, frames, trace 5, 620 ticks | standing wolf teleport & water shake, 15 mined block types overflowing `GuiStats` & 5 worlds overflowing `GuiSelectWorld` (`GuiSlot` wheel & scrollbar drag), `GuiAchievements` combat unlocks, invalid glass/ceiling clicks, 6-dir `BlockPistonMoving` entity push, F1/F3 | `e87a49b0de199806482dfebfa67f1a93839bb698056fb4975bbaebfe6ee498a8` |
| `cov-client-tail` | flat, frames, trace 2, 4 ticks | `StatsSyncher`/`StatFileWriter`/`J_SajParser`/`J_CompactJsonFormatter`, offline `ThreadCheckHasPaid`, `CanvasIsomPreview` headless render, `Minecraft` tail helpers, `UnexpectedThrowable` | `36525d9c66e82fa42139ce976b25d8ccf1337c36ae6bfcab2839501e3d9dab73` |
| `fault-options-texpacks` | flat, frames, trace 2, 110 ticks | missing/malformed/read-only/unreadable `options.txt` (`GameSettings.loadOptions`/`saveOptions` catches), truncated/garbage/no-meta/bad-png/valid/removed texture pack zips (`TexturePackCustom`/`TexturePackList` catches, `GuiTexturePacks` recovery) | `7f86419031e5ff428496de6958aaae395b42d0d43491efa356f5827559751ebc` |
| `fault-saves-alpha` | generated, frames, trace 2, 85 ticks | missing/corrupt `level.dat`/`level.dat_old` fallback, empty `LevelName`, Alpha save conversion (`SaveConverterMcRegion`), corrupt `r.2.0.mcr`, blocked/tampered `session.lock`, blocked `level.dat_new`, corrupt/blocked `MapStorage`, `ChunkLoader` catches, read-only world directory | `9ad3f5d84fd379347c22b6c5d5b6787767675be739ad463bfeca2a5c3d6d4e2e` |
| `fault-stats` | flat, none, trace 5, 10 ticks | `StatFileWriter`/`StatsSyncher` bad MD5 checksum, unknown stat ID, malformed JSON, `.dat`/`.old`/`.tmp` fallback chain, `NumberFormatException`, unreadable dir, legacy relocation, mixed-case rename, blocked `.tmp` send/receive catch handlers | `c33eac5807b3e2c8ee600fdb617cc1dedb89d153215770f47740600e8a917bc7` |
| `cov-gui-rare-tail` | flat, frames, trace 5, 180 ticks | `PlayerControllerSP` instant-break & target-switch, `GuiEditSign` 4 wall orientations & arrow/backspace/15-char clamp, `GuiSlotStats` hover tooltips, `GuiControls` Escape, long wrapped `GuiIngame` chat, `GuiGameOver` Title Menu, `GuiCreateWorld` duplicate-folder suffix & seed 0, `GuiRenameWorld`/`GuiSelectWorld` Cancel | `def102391517784755a89e1ec3654eb65cfc37c9faf6a5b4bd9b2a95d8045ea4` |
| `cov-tail-probes` | flat, none, 3 ticks | `tail isom-run`: the isometric preview's render worker (`CanvasIsomPreview.run`, `TerrainTextureManager`) over a fresh save, without a world and with a dragged view; `tail os-dirs`: `Minecraft.getAppDir` under seven operating-system names and a blocked folder | `11438f436281ba4eb08567720469cd31fe6503a4e8197059ed3b08f440152164` |
| `cov-world-edges` | flat, frames, 520 ticks | the four 32,000,000 borders (blocks, torches, flowing water and lava, fire, walking past and falling), fire at y 127 under the build height, flowing water over a hole through the bedrock into the void | `0589f6d7487486e5dfd8dfea92eb9481cd6045c8eb514569f6a37b3117f7a447` |
| `cov-place-faces` | flat, none, 408 ticks | lever, button, torch, redstone torch, ladder, trapdoor, sign, repeater and rail used on each face of a stone and a glass target standing on the ground, then the target removed (generated) | `41d15591c3436ad604e4f1c26c5d1cf835d7eb3fe09225d8c6684e63762bbd16` |
| `cov-projectile-tail` | flat, frames, 1720 ticks | arrows into water and into a pig in its hurt cooldown, arrows whose wall block is broken, an arrow and a hook in the ground past 1200 ticks, a hook pulled 40 blocks away, a snowball and an arrow saved in flight by a rejoin, a full inventory refusing an arrow, sand falling into the void | `31c82a5417f5692e905405056fc8383d0c59b4dde648091f3bd04b2f24a226c1` |
| `cov-block-neighbours` | flat, none, 290 ticks | dispensers taking their default direction from one opaque neighbour and firing each way, doors losing a half or their floor and powered at the upper half, portals in both orientations losing a frame block, pistons facing each way powered from each other side and pushing to y 0 and y 127, against 13 blocks, bedrock and a furnace, a sticky piston pulling a torch, redstone wire stepping up and down (generated) | `eb2dd886d14930a126b551798ddaa234d35927ff2c4b9eed202ce067acbc66c2` |
| `cov-golden-junctions-tail` | flat, frames, 70 ticks | rail junctions with golden rails: every set of neighbours round a golden centre rail at three heights; then the centres gain power | `2fd6ac7db097c68472998787729febe57a0c8549838ae266f39e2c6f414c7862` |
| `cov-block-open-sides-tail` | flat, frames, 62 ticks | every attached block walled in, one side opened or lit at a time | `d22a6d1e22f73e0764bfeb688cebdf50d9112fa82175839d1e0a224ec03a792a` |
| `cov-inventory-clicks-tail` | flat, frames, 840 ticks | inventory clicks in every window: refused and partial moves, subtypes, results the cursor cannot take, armor slots, full destinations, windows left by distance or by the block; pickups into nearly full stacks, armor that breaks, picking blocks, death with armor; maps at their edges | `66f916e6b9d46dc0bea6d4ff92ea28f842d73516256f9bf0dba5a53f00956c0f` |
| `cov-vehicles-mobs-tail` | flat, frames, 2579 ticks | carts of the three kinds on slopes, corners and golden rails, pushed, loaded, broken and emptied; boats in water, on land, against walls and hit; wolves tamed, fed, seated, hurt and left behind; arrows, snowballs, eggs and hooks into mobs, walls, water and the player's own feet; beds refused; mobs in cactus, lava, void and walls; paintings of each size and their support | `6d82f2762a94729ff97f557448ff09b6720a72e85c989c00cab112f2309f8fcb` |
| `cov-menus-worlds-tail` | flat, frames, 825 ticks | menus by mouse and keyboard: options and their sliders dragged, other buttons and stray clicks, the achievements page dragged past its edges, statistics lists scrolled and sorted, chat edited, worlds created with names and seeds of every form, renamed, selected twice, deleted, refused; text fields clicked, filled and cut; peaceful difficulty; keys held while a screen opens | `cea91dfc8e2b250a33b24848c1f9d8190ac3026b026038401d18034896b177dd` |
| `cov-portals-weather-tail` | flat, frames, 1096 ticks | portals: frames of both axes lit, incomplete, crossed and broken one block at a time; journeys whose far side has a frame, a full space, a single row of ground or nothing but water, at low and high heights; a cart, an open window and a death on the way; storms, snow and rain over water, slabs, fences and glass, and lightning onto each | `3972b5c481a6802376b0df66f29b52de5ded5d08d53b80a32d62f942fc6aa8c6` |
| `cov-moved-supports-tail` | flat, frames, 135 ticks | blocks placed by hand whose support a piston moves away in the same instant, so the block falls back to its next side; the other placements, breaks and touches of that server case, by a player's hand | `485309fe2f1ce6702fa6d82ad287e1dfe30624c3368f13771df1979c23ac03f1` |
| `cov-item-faces-tail` | flat, frames, 586 ticks | items used by hand on every face, on snow, and where the block is refused: blocks, reeds, redstone, signs, beds, doors with door and wall neighbours, seeds, hoes, bone meal, records, paintings, tools and buckets | `a69a7550df208474f78bb368c51b96ba5a52b192b5d8a596abc6cc8e749a1f18` |
| `cov-placed-facings-tail` | flat, frames, 746 ticks | blocks placed by hand facing the four ways, dispensers fired each way, places that refuse a block, ladders, sand and buttons without support, chests that cannot open or join, full containers broken, pressed plates that power, stairs under things, steps on steps | `ec6154bfb43996fc4aeb85b464b079ce0fe424944fa018ab1530cd73fd878ec7` |
| `cov-tools-pistons-tail` | flat, frames, 525 ticks | tools on blocks they do not harvest, ice over nothing, moving blocks that lost their piston, pistons that meet pistons and blocks they cannot push, the sides a pressed button or lever powers | `18b62f589db31f3cd67878226ae42dfe21092d0d21703cc580ee768353eb66d2` |
| `cov-plants-beds-doors-tail` | flat, frames, 443 ticks | saplings that do not fit, beds and doors in odd places and by halves, hoes, flint, paintings and dye on every face, cakes eaten at each health, animals that refuse a gift | `13b86fc3864c9f77ad35b6c5413dbdf504324698c2bbc92ce36e64ecbbf95229` |
| `cov-slow-ticks-tail` | flat, frames, 3106 ticks | what grows, spreads and melts by random ticks: crops in every row pattern, farmland beside water or bare, fire with and without rain, still lava under wood, ice and snow by light, leaves, saplings, portals; blocks hidden from the rain; storms that start and stop by themselves; a rain forest and its trees | `7ee42a347332f25775e1467648d25b3b86c028c4652c6a9558d630d8c3392603` |
| `cov-throws-carts-tail` | flat, frames, 3905 ticks | things thrown past explosions that turn them, carts and boats kicked faster than they may go, boosters that start from rest beside a wall, a furnace cart fed, a ridden cart taken over, boats that break on a wall, slimes split, animals drowned, paintings pushed, tools that break on a hit, cooked food that does not stack, wolves fed to the last bone, digging under water, nights at every height | `83bbfd2e34d0851387d4893236715cdeb1416d31cb084ba8b3be8576678268c1` |
| `cov-nether-hands-tail` | flat, frames, 1195 ticks | things done by hand in the Nether: water and lava poured, a bed used, a map, a compass and a clock held, ice broken, a chest and a furnace used, a ghast shot, a journey with a rider and a window open, a death there and the way back; then the same map in the overworld over water, sand and void | `6a37d68ea58499ca5bacdfa4043846d7fc985dca2bd40cacdbf6a803490a09b3` |

`basics.trace` is published next to its script, because the script carries the comment line
`# clientstep: publish-trace` (a directive the runner reads; as a comment it changes no script
bytes); the others are frozen by hash, and `verify`
left each agreed trace at `.worldline/clientstep/<name>.trace`. A full `verify` over all <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->103<!-- /worldline:value -->
headless scripts runs 4 processes per case (2 mapped, 2 official).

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

## Real window

The real-window driver runs the same `client-script 1` through the vanilla `Minecraft.run` loop
with the real LWJGL 2.9.4 `Display`, `Keyboard` and `Mouse`, the real paulscode `SoundSystem` on
OpenAL Soft, and the user's sound files, inside a private X display that the runner starts and
stops. It writes the same `client-trace` lines as the headless driver plus window lines (below),
so its trace both records what only a real window shows and audits the headless driver against
the real loop.

```text
java oracles/client-simulation/ClientLockstep.java window:NAME              # evidence/window/NAME or evidence/NAME
CLIENTSTEP_SCRIPT=path java oracles/client-simulation/ClientLockstep.java window-run
java oracles/client-simulation/ClientLockstep.java window-verify[:NAME]     # frozen real-window evidence
java oracles/client-simulation/ClientLockstep.java window-freeze[:NAME]
java oracles/client-simulation/ClientLockstep.java window-audit:A,B         # both modes, then the audit report
java oracles/client-simulation/ClientLockstep.java window-compare:A,B       # the report again from both traces
java oracles/client-simulation/ClientLockstep.java window-scene:gui-main-menu
```

Outputs go to `.worldline/clientstep/window/`: `NAME.trace` (the agreed trace), `NAME.audio` (the
mixed-audio summary of each run), `NAME.audit`, `logs/` (display server logs).
`CLIENTSTEP_WINDOW_PACE=0` turns off wall-clock pacing; `CLIENTSTEP_WINDOW_KEEP=1` keeps the run
directories.

### Private display

Each game process gets its own display, so two games never share a pointer or a keyboard focus.
`ClientstepWindowDisplay`:

- takes the first number from `:90` to `:99` that has neither a socket in `/tmp/.X11-unix` nor a
  lock file, and refuses `:0`, `:1` and every display whose socket existed when the runner
  started;
- starts `Xvfb :N -screen 0 854x480x24 -nolisten tcp -noreset -r` when an `Xvfb` binary exists
  (on `PATH` or in `local/toolchains/xvfb/usr/bin`). Otherwise it starts a private
  `kwin_wayland --virtual --no-lockscreen --no-global-shortcuts --no-kactivities` (no outputs,
  no D-Bus, no lock screen) on a Wayland socket in a fresh 0700 runtime directory under `/tmp`,
  and a rootful `Xwayland :N -geometry 854x480 -shm -noreset -nolisten tcp -r` as its only client;
  nothing reaches a real output in either case;
- checks the screen with `xdpyinfo` (854 x 480, depth 24, XTEST);
- builds each game process's environment from nothing: `DISPLAY` is the private display (and
  `WORLDLINE_PRIVATE_DISPLAY` repeats it), `WAYLAND_DISPLAY` is absent, `HOME` is the run
  directory, `LIBGL_ALWAYS_SOFTWARE=1`, `GALLIUM_DRIVER=llvmpipe`, `LP_NUM_THREADS=1`,
  `ALSOFT_CONF` names the run's OpenAL configuration. The runner and the driver both refuse to
  start the game otherwise;
- stops only what it started: each display process and its descendants, by PID, also from a
  shutdown hook, and deletes the runtime directory.

The machine this was built on has no `Xvfb` (`xorg-server-xvfb`) and no `xdotool`; it has
`Xwayland` 24.1.15, `kwin_wayland`, Mesa 26.3.1 (llvmpipe, LLVM 23.1.5) and `xdpyinfo`, so runs
use the kwin and Xwayland pair. Input goes through XTest from `java.awt.Robot` inside the game
JVM, on the private display.

### Launch

The class path is the driver twin (mapped or official, as headless), the RetroMCP workspace's
`lwjgl-2.9.4-nightly-20150209`, `lwjgl_util`, `jinput-2.0.5`, `jutils-1.0.0` and the paulscode
`soundsystem`, `librarylwjglopenal`, `codecjorbis` and `codecwav` JARs, and the client classes; no
stand-in. The launcher runs with `-Dclientstep.window=1`, and `ClientstepRewriter` then also sends
two call sites of `Minecraft.run` to `ClientstepWindowHooks`: the first `Display.update()` and the
`Thread.yield()`. Natives come from the workspace, with two local changes in
`.worldline/clientstep/window/natives` (never committed):

- `liblwjgl64.so` needs version `SUNWprivate_1.1` of `libjawt.so`, which JDK 9 and later no longer
  define; the copy marks that one version need weak (ELF `VER_FLG_WEAK`), and `JAWT_GetAWT` binds
  as before;
- JInput's native is left out and `jinput.useDefaultPlugin=false` is set: its Linux plugin opens
  the host's `/dev/input` devices. `Controllers.create` finds no controller, as on a machine
  without one.

`ClientstepWindowMain` builds the window as `Minecraft.startMainThread` does (a `Frame` holding an
854 x 480 `Canvas`, the game on "Minecraft main thread" at priority 10, session `Worldline`) and
the vanilla `startGame` runs: `Display.setParent`, the real GL context, `Keyboard`/`Mouse`
creation, the `SoundSystem` with `LibraryLWJGLOpenAL`, and the `ThreadDownloadResources`. Its
S3 index request goes to a refused local proxy (`http.proxyHost=127.0.0.1:9`), so it installs the
local files at once, as offline; the vanilla skin and cloak download threads
(`ThreadDownloadImage`) fail the same way and draw the default skin. After `startGame` the driver waits for that thread, then replaces
the objects it records from with the headless boundaries' vanilla subclasses: `RenderGlobal`
(`ClientstepBoundaries.View`, frames mode), `EffectRenderer`, the in-memory `StatFileWriter`, and
for `world flat` the save format. `RenderEngine`, `LoadingScreenRenderer`, `MouseHelper` and the
`SoundManager` stay vanilla; the `SoundManager` is the recording `ClientstepBoundaries.Sound`,
which in window mode runs every vanilla body after recording.

Sound files come from `WORLDLINE_SOUND_RESOURCES` (default `local/resources`, here a link to the
user's Beta 1.7.3 resources folder), are copied into each run's `.minecraft/resources` in sorted
path order (so the resource thread lists them alike in every run), and are pinned by a manifest
hash (SHA-256 of the sorted `path<TAB>sha256` lines) in `evidence/window/resources.sha256`.
`window-verify` refuses another set. OpenAL Soft (the workspace's 1.15.1) writes the mix through
its `wave` backend at 44.1 kHz, stereo, 16-bit to the run's `mixed.wav`.

### Frame and time

Frame F runs the vanilla `Timer`, `runTick` for tick F and the vanilla frame. The hooks:

1. poll(F), at the first `Display.update`: F = 0 is the title screen's frame (the vanilla `Timer`
   gives it 0 ticks): the driver loads the world through `ClientstepBoot.load` (as headless),
   applies the tick 0 ops, writes the setup observation, and sets `skipRenderWorld` for the rest
   of frame 0, because the headless driver draws no frame before tick 1. F >= 1 captures the ray
   of tick F. Then the `turn` ops of tick F and the key, button and GUI ops of tick F + 1 go out
   through XTest, and the real `Display.update` polls them: `runTick` F + 1 reads the key and
   button events and frame F's mouse look applies the motion, the headless order.
2. yield(F), at `Thread.yield`: the observation of tick F and its `i` lines in script order, the
   setup ops of tick F + 1, the sound-thread drain (below), wall-clock pacing to 50 ms per frame,
   and a 50 ms step of the virtual clock.

The virtual clock is the headless one (`ClientstepClock`, 2011-01-01T00:00:00Z) except that
`nanoTime` counts from the clock start, as a JVM's arbitrary-origin `nanoTime` does. With the
epoch-sized headless origin the vanilla `Timer`'s `nanoTime() / 1000000 / 1000.0` seconds lose the
50 ms step to double rounding and frames get 0, 1 or 2 ticks at partial ticks near 1; from a zero
origin every frame after the first gets exactly one tick at partial tick 0.0. That is the result
the headless driver reimplements: the real `Timer.updateTimer` gives it. The script's `i` lines,
tick numbers and observations therefore match the headless trace one for one.

Input: each key, button and wheel event is one XTest event (`java.awt.Robot`, which synchronises
with the server). Pointer moves for GUI clicks are absolute, at the window pixel the headless
driver computes. Grabbed mouse motion goes out in steps that stay inside the window, each followed
by `Display.processMessages()`, because LWJGL warps the pointer back to the centre once it nears
an edge; that call only moves pending X events into LWJGL's buffers, which the game reads at the
poll. After the frame's `Display.update` the driver fails the run unless every key and button
state and the grabbed motion of that poll arrived. The X server's key auto-repeat is off.

What stays real-time, and why no trace line depends on it:

- the `SoundSystem` command thread, OpenAL Soft's mixer and the music stream thread run on wall
  time. At every frame boundary the driver waits until the command queue is empty
  (`SoundSystem.commandQueue` under `SoundSystemConfig.THREAD_SYNC`), so the
  `SoundSystem.playing` answer that holds the music countdown is the same at the same tick in every
  run. A track or record that ends by itself would end at a wall-clock moment: no frozen script
  lets one end (`calm1.ogg` lasts 260 s);
- the mixed PCM, so it is summarised, not frozen (below);
- the frame pace: frames wait for 50 ms of wall time each, which only lines the mixed audio up
  with game time. Unpaced runs (`CLIENTSTEP_WINDOW_PACE=0`) give the same trace hash;
- startup (`Display.create`, `SoundSystem` initialisation and its 200 ms sleep, the resource
  thread), before the first frame;
- the `Thread.sleep(10)` of an inactive window, which never happens: the driver waits for the
  window's keyboard focus before the world loads.

### Window lines

Window lines start with a two-letter tag beginning with `w`; the headless `w <dimension>` line keeps
its one-letter tag.

- `wh gl=<GL_RENDERER> display=<width>x<height> al=<sound system loaded> sounds=<n> streaming=<n>
  music=<n> pools=<hash>`: the pools in the order the resource thread installed them;
- `wb math=<state>`: the `Math.random` state after the vanilla `startGame` and the title frame; it
  is the state the headless boot leaves (the nine texture animations' first `onTick`);
- `ws TICK KIND NAME FILE of=<variants> play=<0|1> pcm=<sha16>:<bytes>` for every vanilla
  `playSound` (`sound`), `playSoundFX` (`fx`) and `playStreaming` (`stream`) that reaches the pool:
  the file the pool's generator picks (read from a copy of `SoundPool.rand` before the vanilla
  call), the number of variants, whether vanilla then plays it (volume above 0), and the first 16
  hex of the SHA-256 of its PCM as the vanilla `CodecJOrbis` decodes it, then `:` and the PCM byte
  count. `pcm=-` when the file is not an `.ogg` (no PCM is decoded), and `pcm=unreadable` when
  `CodecJOrbis.initialize` refuses it. `none` when the pool has no file of that name;
- `wm TICK FILE of=<tracks> next=<ticksBeforeMusic> pcm=..`: the track `playRandomMusicIfReady`
  chose and the new countdown;
- `wp TICK music=<0|1> stream=<0|1>`: `SoundSystem.playing("BgMusic")` and `("streaming")` when
  they change, read after the drain;
- `wd TICK TEXT`: `Minecraft.debug`, the F3 text, when it changes (spaces as `_`): frames per
  virtual second, which is 20, and `WorldRenderer.chunksUpdated` before the vanilla reset.

The mixed audio summary in `NAME.audio` gives, per run, the PCM hash, length, peak, RMS and first
audible sample. It is not bit-stable: the mixer runs on wall time. On `feel-steps` the four runs
gave four PCM hashes, lengths of 15.26 to 15.37 s, peaks 18668 to 18880 and RMS 366.4 to 368.1.
The tolerance is: the `ws`/`wm` event list and the per-file PCM hashes in the trace are exact; the
mix is not compared.

The sound set used here has no `newsound/note/`, `newsound/ambient/weather/`, `newsound/mob/ghast/`
and `newsound/mob/slime*` files, no `streaming/` records and no `newmusic/` tracks (the music pool
is `calm1` to `calm3`), so those sounds are `none`: they are missing locally, not in the game.

### Private-window click timing

`java -Xmx1g oracles/client-simulation/ClientLockstep.java window-click-latency` measures the
Options button on the official Beta title screen. Four fresh processes use separate private
displays. The two click runs press with XTest. Both controls position the pointer at the same
button and leave it there. The run writes `click-latency.json`, traces and mixed WAV files
under `.worldline/clientstep/window/click-latency-*/`. Supply the usual real-window sound resources.

Frame numbers count actual `Display.update` swaps. The probe reads the complete RGBA back buffer
before the swap and timestamps its return. It checks both arms' frame sequences reproduce and
that their pre-click frames match. Audio timing brackets the first audible PCM frame visible in
the OpenAL Soft wave file using the same monotonic clock. The threshold is an absolute value
above 64 on either 16-bit channel. The controls must remain silent and each click must request
`random.click` once. The signed swap-to-audio interval preserves the observed event order.
Milliseconds include instrumentation and host scheduling. Physical display and speaker latency
would require external sensors.

### Audit

`window-audit` runs a headless evidence script in both modes and compares the traces block by
block (window lines and the `end` count left out). Results on 10 scripts, all four real-window
processes matching each time:

| Script | Window trace SHA-256 | Differences, by census row |
| --- | --- | --- |
| `basics` | `aa4704c5b89c069dee6807c1bc8f9a885fb7258a5a3fb1aaa5162db42a7a7871` | `renders=`, `threads` |
| `feel-steps` | `887dc6efdd9b8db288d264255929b8c293caf9dbf29d8681def8ec1a223817c4` | `renders=`, `snd music=`, `ach`, `threads` |
| `perc-music-items` | `e103b106c00983e3d5650cabf239b5e3642b0c22093d6b05b7b254b4e672e096` | `renders=`, `snd music=`, `ach`, `threads` |
| `perc-mobs` | `655a0bc39b84bf90d91f623221b09120c2def39224b48304e781ac61177f4266` | `renders=`, `ach`, `threads` |
| `perc-world` | `8c6b36a0219d4961303ed53b2ccee731f5577f0f188d16fcd4d74d5aa60b6460` | `renders=`, `ach`, `threads` |
| `feel-hud-bed` | `9d5378508660bb6cde497652320d6b1f96ce928f76502ad44206c7f4bd8835df` | `renders=`, `ach`, `threads` |
| `feel-weather-portal` | `cfe635d8448b069c3eb17378c9a4ddcd508d1b35a8d7d3248c8775cb574f2aba` | `renders=`, `ach`, `threads` |
| `feel-hazards` | `c8c474f663a81e2d3bb7640a7f117ac5b35cbc1e851a024562b77dcc38eadf4b` | `renders=`, `ach`, `threads` |
| `cov-mobs-anim` | `b5c5464b9294113a95fa0f4cc6ae16642602abd99438c63d1a8fb3d35c5f87d7` | `renders=`, `ach`, `threads` |
| `gui` | `0b4eba85ea03b853fbb1ba726156799d01eba92e9d64ff6dfa7c84ba70c17a73` | `renders=`, `threads` |

Every difference is one of these:

- **Real-window fact, `renders=`** (rows `put WorldRenderer.chunksUpdated`, `put Minecraft.debug`
  and the `StringBuilder` rows of `Minecraft.run`): the real loop resets
  `WorldRenderer.chunksUpdated` once per virtual second when it builds the F3 text; the headless
  driver skips that and writes the running count. From tick 20 on the counts differ.
- **Real-window fact, `snd music=`** (row `boundary SoundManager.playRandomMusicIfReady/0`): with a
  working sound system a playing track holds `ticksBeforeMusic`; headless the countdown runs on
  (the client of Music countdown, CL-03). `feel-steps` and `perc-music-items` start a track.
- **Real-window fact, `threads`**: the real client has its AWT, sound, stream and timer threads.
- **Headless divergence, `ach`** (row `Minecraft.startGame`, the headless boot), now fixed: the
  stand-in `Keyboard.getKeyName` returned the key number, so the inventory hint the achievement
  toast shows read `Press '18' to open your inventory.` where the real LWJGL names the key:
  `Press 'E' ...`. The stand-in now holds the LWJGL 2.9.4 name table (every `KEY_` constant
  without its prefix, the `*WIN` aliases left out, `null` for a code without a constant), and the
  16 headless scripts whose `ach` lines show the hint were refrozen; only those lines changed. The
  audit rows above were measured before the fix.

Nothing else differs: positions, motion, inventory, entities, blocks, chunk loads, random states,
sound and particle requests and their sources are the same, so the stand-in input queue, the
one-tick-per-frame `Timer` and the boundary order agree with the real loop on these scripts.

The title screen (`window-scene:gui-main-menu`) is compared with the render oracle's
`gui-main-menu` evidence: the non-black pixel count is equal (402832), the channel means
differ by at most 0.31, and 21 of the 576 luminance cells differ (by up to 52), all on the
diagonal band of the yellow splash text: the window draws the splash its `GuiMainMenu` generator
(seeded 0 by role) picks, the render oracle the one its own seed picks. Everything else on the
title screen (background, logo, buttons, text) has the same cell luminance in the real GLX
window as in the render oracle's surfaceless EGL pbuffer, both on llvmpipe; the raw hashes
differ because of the splash.

### Frozen real-window evidence

`evidence/window/` holds `resources.sha256` (the sound manifest) and one `NAME.sha256` per case;
`NAME.script` is there for the two window scripts and otherwise the headless evidence script.

| Case | Content | Trace SHA-256 |
| --- | --- | --- |
| `sound-variants` | window script, trace 4, 640 ticks: step variants, digging, door, menu click, fall, mob voices | `b03debde33866fe04f1326b820395b742c9635049127aee8fbf5bdd2e0260cf2` |
| `music-f3` | window script, trace 2, 400 ticks: music choice, playing stream, F3 text, turns | `6c3d7cad5790df17851c88f6bdd4ebd4b8ebb61633e542f9475cff65ada657b0` |
| `basics` | headless `basics` script | `aa4704c5b89c069dee6807c1bc8f9a885fb7258a5a3fb1aaa5162db42a7a7871` |
| `feel-steps` | headless `feel-steps` (music starts on tick 4) | `887dc6efdd9b8db288d264255929b8c293caf9dbf29d8681def8ec1a223817c4` |
| `perc-music-items` | headless `perc-music-items` (music on tick 31, records `none`) | `e103b106c00983e3d5650cabf239b5e3642b0c22093d6b05b7b254b4e672e096` |
| `perc-mobs` | headless `perc-mobs` | `655a0bc39b84bf90d91f623221b09120c2def39224b48304e781ac61177f4266` |
| `perc-world` | headless `perc-world` | `8c6b36a0219d4961303ed53b2ccee731f5577f0f188d16fcd4d74d5aa60b6460` |
| `feel-hud-bed` | headless `feel-hud-bed` | `9d5378508660bb6cde497652320d6b1f96ce928f76502ad44206c7f4bd8835df` |
| `feel-weather-portal` | headless `feel-weather-portal` | `cfe635d8448b069c3eb17378c9a4ddcd508d1b35a8d7d3248c8775cb574f2aba` |
| `feel-hazards` | headless `feel-hazards` | `c8c474f663a81e2d3bb7640a7f117ac5b35cbc1e851a024562b77dcc38eadf4b` |
| `cov-mobs-anim` | headless `cov-mobs-anim` | `b5c5464b9294113a95fa0f4cc6ae16642602abd99438c63d1a8fb3d35c5f87d7` |
| `gui` | headless `gui` (XTest slot clicks, 5675 ticks) | `0b4eba85ea03b853fbb1ba726156799d01eba92e9d64ff6dfa7c84ba70c17a73` |
| `startup-crash` | window script, trace 2, 3 ticks: `PanelCrashReport`, `CanvasMojangLogo`, `MinecraftImpl`/`MinecraftAppletImpl` crash & applet lifecycle | `20d33d12a523d4c2c470f84debeaf9f6abef61605ae1d719fef34365ce95a860` |
| `resources` | sound manifest of the local resource set | `b298cf25da0aba6f69ccd4ff3fbb8eb47c2cec1b2fa6db6d2d2a33a74300726e` |

`sound-variants` covers the step variants of nine materials walked twice, digging and breaking
stone, glass and sand, a door, the pause-menu click, fall damage and five mob voices.
`music-f3` covers the music choice (`calm1.ogg` of 3, `next=13948`), the stream holding the
countdown, and the F3 text through two F3 toggles and mouse turns of up to 900 pixels.

Limits of the mode: `render none`, `trace 5` and `rejoin` scripts are refused (the real loop always
draws; the stats files and the menu clicks of `rejoin` stay headless). The pool generators are
seeded by role as headless (`SoundPool` and `SoundManager` get 0), so the first music choice is
always the same track; a player's client seeds them from the time. One track per run is chosen,
since a playing track holds the countdown for minutes.

## Connect mode

A script with `world connect` joins the official Beta 1.7.3 dedicated server instead of loading a
save. Everything a client does only while connected runs: `GuiConnecting` with its
`ThreadConnectToServer`, `NetClientHandler` and every S2C handler the server's packets reach,
`WorldClient` and its entity interpolation, `EntityClientPlayerMP` movement packets,
`PlayerControllerMP` with its block-break and place prediction, `GuiDownloadTerrain`, `GuiChat` and
the chat key, `GuiEditSign`'s `Packet130`, `GuiSleepMP` and Leave Bed, the multiplayer branch of
`GuiIngameMenu`, and `stat.joinMultiplayer`.

```text
java oracles/client-simulation/ClientLockstep.java connect-verify            # evidence/connect, 4 pairs each
java oracles/client-simulation/ClientLockstep.java connect-freeze[:NAME]
java oracles/client-simulation/ClientLockstep.java connect-verify:NAME
java oracles/client-simulation/ClientLockstep.java connect:NAME              # one script, unchecked
CLIENTSTEP_KEEP=1 ...                                                       # keep the run directories (server.log)
WORLDLINE_CONNECT_CANDIDATE=/path/to/server java oracles/client-simulation/ClientLockstep.java connect-candidate:NAME
```

`connect-candidate:NAME` runs the official client once against the executable named by
`WORLDLINE_CONNECT_CANDIDATE`, started with `--step-port PORT --connect-script FILE` in the run's
server directory, and compares the trace with the frozen hash. `WORLDLINE_CANDIDATE_STARTUP_SECONDS`
(180 to 3600, default 180) bounds the candidate's startup.

### Connection

Each run is one server process and one client process on loopback, so a pair is two game
processes, and the four runs of a script go one pair at a time.

- **Server** (`server/ClientstepServer.java`): the untouched official server JAR inside the wire
  oracle's `WireLauncher`, whose rewriter seeds every game `new Random()` by role through the wire
  server's `WireRandom`; `-Dwire.seeds` passes the script's `seed`, `rand-seed`, `dist-seed`,
  `math-seed` (also `Math.random()`), `entity-seed` and `container-seed`. The runner writes
  `server.properties` (`online-mode=false`, `view-distance=3`, `allow-nether=false`, no monsters,
  animals on, `pvp=true`) and an empty `ops.txt`: the recorded player is not an op, so the spawn
  protection (16 blocks around the world spawn) applies to it. As in the server lockstep's
  version-2 setup, `spawn X,Y,Z` (and `time T`) is a `level.dat` written through the save handler
  before `startServer` builds the worlds. `WireTickServer` then runs `startServer` (the real
  `NetworkListenThread` and accept thread) and ticks the server only on the client's `STEP`.
- **Client**: the headless boot, then `displayGuiScreen(new GuiConnecting(mc, "127.0.0.1", port))`,
  as `Minecraft.startGame` does when it is started with a server address. In connect mode the
  rewriter makes three more changes, all at call sites: the `Thread.start()` of
  `GuiConnecting.<init>` becomes `run()`, so `ThreadConnectToServer` opens the socket and queues
  `Packet2Handshake` on the main thread before tick 1 (a loopback connect finishes before the next
  frame); every return of `NetworkManager.<init>` first calls `ClientstepConnect.created`, which
  attaches the wire oracle's `WireNetCounter` (and with it `WireWriterModel`) before anything is
  queued, and asks the server to attach its own (`ACCEPT`); and the two timer threads
  `NetworkManager` starts later are not started. `ThreadCloseConnection` (the quit) becomes a
  40-tick countdown after which `WireNetCounter.closeTimer` does what its `run()` does (wake the
  writer, `networkShutdown`), as the wire oracle's quit does; `NetworkMasterThread` (5 s after a
  shutdown it stops the reader and writer threads if they are still alive) is dropped, because both
  have ended by then. The reader and writer threads are the only extra threads; the trace's
  `threads` line lists them while the connection is open.

`WireNetNames` gives the barrier the member names of each `NetworkManager`: the official ones, and
the RetroMCP names the mapped twin's client uses.

### Timing

Every tick ends at the wire oracle's barrier: after tick N's observation the client's writer
reports how many packets reached the socket, the peer client (below) ticks, the server runs tick N
once it has read them (`STEP`), and the client waits until its reader thread has read every packet
the server's writer delivered. Tick N + 1's `processReadPackets` (in `WorldClient.tick`, or
`GuiConnecting.updateScreen` before the login) handles them. Both writers follow
`WireWriterModel`, the schedule of the game's `NetworkWriterThread`: a packet the client queues
before a wake is taken at that wake and reaches the socket at the next one, and the server's
replies reach the socket at the end of the tick after the one that handled the request. Input is
the same LWJGL event queue as in singleplayer, read by `runTick` where the real client reads it,
so a click's packet is queued before the tick's wake.

### Twins

The mapped twin and the official twin both play against the official server JAR. The subject is
the client: with the server fixed, the four traces can only differ through the client, and the
mapped twin proves the driver's names map to the same official members. The mapped server is the
server lockstep's twin.

### Peer

`peer connect NAME` adds a second client: the wire oracle's 2-client peer
(`OfficialClientMultiSession`, the official JAR with the wire headless boundaries) in its own
`WireLauncher` class loader inside the twin's JVM, on slot 1 of the same barrier. It is the same
official client in both twins; opening it reseeds `Math.random()` with the wire client's seed, as
the wire oracle does. It plays to the end of the script (its own quit would start a real 2 s timer
thread).

### Script

Connect scripts use the `client-script 1` header with `world connect` and these keys:
`spawn X,Y,Z` and `time T` (the server's level.dat), `player NAME` (the session name, default
`Worldline`), optional `nether true|false` (`allow-nether`, default `false`), optional
`monsters true|false` (`spawn-monsters`, default `false`) and `fixture wire` (the wire oracle's
fixture world with the wire's `server.properties` and op instead of a new world). Coordinates are
absolute (`origin 0 0 0`). Additional ops:

| Op | Effect |
| --- | --- |
| `server set x y z ID META` / `server fill x1 y1 z1 x2 y2 z2 ID META` | `setBlockAndMetadataWithNotify` in the server's overworld |
| `server give NAME SLOT ID COUNT DAMAGE` | the player's main inventory slot; the container sync sends the SetSlot |
| `server armor NAME SLOT ID COUNT DAMAGE` | the player's armor slot (`0..3`); the server broadcasts `Packet5PlayerInventory` |
| `server spawn NAME x y z` | `EntityList.createEntityInWorld` at the cell centre |
| `server item x y z ID COUNT DAMAGE` | spawns an `EntityItem` drop (`Packet21PickupSpawn`) |
| `server tp NAME x y z` | `NetServerHandler.teleportTo` (a Packet13 the client echoes) |
| `server time T` | `World.setWorldTime` |
| `server weather clear\|rain\|thunder [TICKS]` | sets `WorldInfo` weather flags on the server (`Packet70Bed` rain events) |
| `server lightning x y z` | adds a server `EntityLightningBolt` (`Packet71Weather`) |
| `server fling NAME x y z mx my mz` | an entity that starts in flight with this motion (`Egg` and `FallingSand` are made directly) |
| `server wolf OWNER x y z` | a tamed wolf that belongs to `OWNER` |
| `server kick NAME [REASON...]` | kicks the player via `NetServerHandler.kickPlayer` (`Packet255KickDisconnect` / `GuiConnectFailed`) |
| `server kick-login REASON...` | arms the next `NetLoginHandler` handshake to disconnect mid-login with `Packet255KickDisconnect` and `REASON` |
| `server drop eof\|rst\|bad-packet\|bad-dir\|bad-str-neg\|bad-str-long [login\|play]` | terminates the TCP connection cleanly (EOF), abruptly (`SO_LINGER=0` RST), or injects a malformed packet header/direction/string bound on the wire mid-login or mid-play |
| `server access ban\|unban\|ban-ip\|unban-ip\|whitelist-on\|whitelist-off\|max-players\|online-on\|online-off [ARG]` | toggles vanilla server access controls (player/IP bans, whitelist, `maxPlayers`, `onlineMode`) to exercise real mid-login rejection kicks and online-mode auth handshakes |
| `server s2c-edge KIND` | sends targeted S2C edge packet bundles (15 kinds: `vehicle-edges`, `entity-look`, `bad-entity-ids`, `duplicate-entity`, `open-window-bad`, `set-slot-edges`, `window-items-edges`, `sign-bad`, `map-bad`, `bed-edges`, `stat-bad`, `respawn-nether`, `weather-edges`, `keepalive`, `explosion-zero`) |
| `hold TICKS [PACKET]` | a slow line: for `TICKS` ticks (1..1000) the packets the client has read wait in its queue, from now on or from the moment the game handles a packet of number `PACKET` |
| `reconnect [PLAYER]` | opens a fresh `GuiConnecting` to the connect-mode server after a drop or kick (optionally overriding session username) |
| `type TEXT...` | each character as the key press and release that types it on a US layout, inside Shift when shifted |
| `peer connect NAME` / `peer walk YAW on\|off` / `peer aim YAW PITCH` / `peer dig on\|off` / `peer slot N` / `peer hit NAME` / `peer place x y z FACE` | the second client |

Server ops of tick N run before the server's tick N, which follows the client's tick N; tick 0 and
1 ops run once `startServer` has returned. `set`, `give`, `tp`, `spawn` and the other singleplayer
world ops act on the client's copy of the world only and are not used.

### Trace

The `client-trace` format is unchanged, plus:

- ticks before the login and after a disconnect are written as for `rejoin` (`-` world fields);
  the screens `connecting`, `terrain` and `connectfailed` and the entity name `OtherPlayerMP` are
  new;
- `c= cx cz <hash>`: a loaded chunk that a `Packet51MapChunk` handled this tick wrote, instead of
  one `b` line per cell;
- `ei id serverX serverY serverZ inc=N` for every traced entity: its last server position (1/32
  block) and the interpolation steps left (`newPosRotationIncrements`, the minecart's and boat's
  own counters);
- `mp x y z damage=.. prev=.. step=.. delay=.. hitting=.. item=..`: the `PlayerControllerMP` dig
  state, when it changes;
- `peer x=.. z=.. hp=..`: the peer's own position and health;
- `net < 0xID SIZE` for every packet `processReadPackets` takes from the read queue, and
  `net > 0xID SIZE` for every packet the writer takes from the send queues, in that order
  (`SIZE` is `Packet.getPacketSize`). A script with `# clientstep: publish-net` also publishes
  these lines as `NAME.net`, checked on every verify. That file is the `client-net 1` format: the
  first line is `client-net 1`, then one `TICK DIR ID SIZE` line per `net` line, `TICK` being the
  client tick it was written in (0 before tick 1).

The generated terrain under the scripts' stone platform is a new world: its lava and gravel settle
for the whole session, and those `Packet53`/`Packet52` changes reach the client as `b` lines.

### Frozen connect evidence

`evidence/b1.7.3/vanilla/client-simulation/connect/`. Every script shares the seeds, the spawn `0,100,0`,
time 1000 (14000 for the bed) and a stone platform at y 99 from x -12 to 44 and z -12 to 12; the
player spawns at (-3.5, 100, 8.5) and works east of x 16, outside the spawn protection, unless a
step is about the protection.

| Script | Ticks | Content | Trace SHA-256 |
| --- | --- | --- | --- |
| `mp-bed` | 200 | bed at night: Packet17, GuiSleepMP, chat from bed, Leave Bed (Packet19 action 3, Packet18 animation 3) | `b6e7ef308bcaaa3467bf0fd0de20b645a19a5d867867e116533c0192ae8cbc08` |
| `mp-chat` | 120 | the chat key opens GuiChat; a typed line and `/me` sent and echoed; Escape without sending | `86614478d21bd940c5524b999d7de9ebaca67ea8a23a74e092c7faa03d3e0c2a` |
| `mp-death` | 240 | `/kill` after the login invulnerability, GuiGameOver, Respawn (Packet9 both ways), the dropped stack | `2ee6a064c17ca3727a534e31bafbce91b8dabdda0b22d90005b6870a40dac803` |
| `mp-dig` | 230 | predicted hand dig of dirt and the drop picked up; a protected block the server puts back (Packet53); bedrock that never breaks | `19172d71ac1041e39c521c29d904af74c9d3b374f65ade2c9c722adf11666e05` |
| `mp-inventory` | 170 | 2x2 crafting in window 0 with Packet102/106; a click the server rejects (Transaction false, WindowItems, the client's ack); a chest window | `e02b3b4fbc789105f0d695178942649f074698bc2fe5efbd7de5073c96d70f97` |
| `mp-login` | 240 | GuiConnecting, handshake, login (`stat.joinMultiplayer`), terrain, idle, Disconnect from the pause menu (`leaveGame`, Packet255, the 40-tick close timer) | `cc66eef943344d661e257dcd842db9d39444d30736b3b5c840f85fca51160938` |
| `mp-mob` | 300 | a fenced pig: tracker moves and EntityLiving interpolation (`ei`), a hit (Packet7, Packet38, velocity) | `56ab2815595d538ce2389d97ef7040a9dc41a8bea0d7e156d5bb78adab8d7334` |
| `mp-move` | 320 | walking and jumping, a server teleport, a rubber band (a wall built ahead of the client; "moved wrongly" and its Packet13), a 4-block fall with server fall damage | `653e5093e4ecd4d5508919095a24f401b047a77a7d944b8f4eeab5a75990bf36` |
| `mp-peer` | 260 | the wire peer as a second client: Packet20, its walk interpolated, PvP both ways | `97914efd38505ff0677e793766bbfad18c1671ed69e7fc90d2d35260a0f3d6d0` |
| `mp-place` | 160 | two predicted placements; a protected placement the server reverts with Packet53 and a SetSlot | `0a2769c3c9108d9f20fd18f3f61f08513ac207cd06bb05f9a9f236e0c27183fc` |
| `mp-sign` | 160 | sign placed (client prediction opens GuiEditSign), three lines typed, Done sends Packet130, the server echoes it | `ea3a6ae082c556936ae0aad0153306fa5f6d5eba634579cae12ba7a12385dee3` |
| `mp-vehicles` | 340 | minecart: use, Packet39, steering Packet13s, dismount; boat on a pool: ride, steer, dismount | `106d6b01361cf6b37906ad3a761846a037973f6087f3f2be6046a664bf372930` |
| `mp-wire-login` | 111 | the start of the wire single-client session (wire fixture and seeds, `WirePlayer`) through its walk, dig, place and 2x2 craft clicks; packet sequence published | `9f89c8d99ffcd68cf8bd3fe0fb86c3ef1dd5853b9d8f91105237af357d44ff65` |
| `mp-packets-entities` | 340 | `Packet23VehicleSpawn` (arrow, snowball, egg, fish, chest/furnace minecarts, TNT, sand, gravel), `Packet25EntityPainting`, `Packet40EntityMetadata`, `Packet38EntityStatus` (wolf taming, sheep hurt/death), `Packet5PlayerInventory` (armor + held), `Packet60Explosion`, `Packet52MultiBlockChange`, `Packet21`/`22`, `GuiChat` | `37cb1aef992ce65702091fbbf9676a2161188d87dcdf470198f196fc890ee16e` |
| `mp-world-windows` | 460 | all 4 `Packet100OpenWindow` types (double chest, workbench, furnace + `Packet105UpdateProgressbar`, dispenser), `Packet101`/`104`, `Packet54PlayNoteBlock`, `Packet61DoorChange`, `Packet131MapData` (`ItemMap.func_28013_a`), `Packet70Bed`, `Packet71Weather`, `Packet9Respawn` dim `-1` (`nether true`), middle-click pick, `Packet255KickDisconnect` (`GuiConnectFailed`) | `a915ad2ff60bf2dbe154c54187b4ba37ae2de195b7dd34a2abeab7634ec7571a` |
| `mp-tail-callbacks` | 420 | peer sleeping in all 4 bed orientations (`Packet17Sleep`, `RenderPlayer` -> `EntityPlayer.getBedOrientationInDegrees`, `Packet18Animation(3)` wake), `GuiSleepMP` Leave Bed, `PlayerControllerMP` dig-abort & finish, sneak/drop/eat, `EntityOtherPlayerMP` walk/dig, `GuiChat` click, MP Nether Map | `eef347b8c5cb66ce303e723e13c2718abde09acacb90e82a089a14cd882a1d7f` |
| `mp-monsters-vehicles` | 340 | `monsters true`: Ghast fireball (`Packet23` type 63), Creeper/Skeleton/Spider/Slime MP combat & explosion, Boat (`Packet23` type 1) & empty Minecart (`Packet23` type 10) spawn + mount/dismount (`Packet39AttachEntity`) | `340cd96e84700a6fcb6faf2f28dc2b55caaba28fafde644781cff6a384b19082` |
| `mp-fault-drops` | 235 | `GuiConnecting` Cancel, `ThreadConnectToServer` catches (`ConnectException`, `UnknownHostException`, bad port), `GuiMultiplayer` IPv6/port parsing, mid-login EOF & RST drops, online-mode auth handshake (deny, HTTP 500 error, OK), mid-play EOF, RST, `bad-packet`, `bad-dir`, `bad-str-neg`, `bad-str-long`, `timeout`, `overflow` | `1e4181c054f3d024b7d66e66cae50ef2f95ac4d49d298e0b88b3508fb776efb1` |
| `mp-fault-kicks` | 240 | `Packet255KickDisconnect` -> `GuiConnectFailed` for every vanilla Beta 1.7.3 kick reason, mid-login (real ban, IP-ban, whitelist, server-full, outdated client/server, protocol error, login timeout, verify failure, internal error) and mid-play (another location, illegal stance/position, moved too quickly, flying, unexpected packet, chat length/chars, admin ban/kick) | `1c84aa1f840390505e8205b12662e44c2a26edeec5b642bff5011260825e689a` |
| `mp-rare-tail` | 200 | all 15 `NetClientHandler`/`WorldClient` S2C edge packet bundles (`Packet9Respawn` dim switch, unknown entity IDs, bad map/bed/window/sign/vehicle/stat/weather packets, duplicate entity replacement), `PlayerControllerMP` instant-break/vanished-block/target-switch/tool-break/use-air, `EntityClientPlayerMP` riding motion, `GuiSleepMP` Escape, `GuiGameOver` Title Menu in MP | `880abaa130d1dede156ca9c19ea7e310bbf713318b310eb9e3c4e8c0da4cb0ea` |
| `mp-use-blocks-tail` | 552 | every block that answers a right click or breaks in one hit, on the client's side of a session: the client predicts or waits, the server decides | `8bcd9270f5490b01a4f70ffb78502f493d83ff728a1ef77f0a6dad8519f16575` |
| `mp-use-items-tail` | 626 | every placeable or usable item on a floor, on the client's side of a session | `8038a95dfbc40fbe593be1889415d87e2fa75c5197915640622ff84ec76fda1f` |
| `mp-use-mobs-tail` | 785 | items on floors and plants that change them, items on mobs and vehicles, plates and blocks whose support the server takes away | `acbb7860c2875384d41f49bcddd8d585c10f42e69a2c7118ef349f8eb0e6e158` |

Every hash was frozen from four matching runs (two pairs per twin) and verified again by a second
`connect-verify` run. `mp-peer` and `mp-wire-login` were refrozen when the wire
client's scripted clicks moved to the vanilla input point: the peer's hit at tick 200 reaches this
client one tick earlier (`4c32e8db` -> `97914efd`), and `mp-wire-login` now replays the wire
client's first actions (`56969b73` -> `9f89c8d9`).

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

The census in [mod-surface-b1.7.3](mod-surface-b1.7.3.md) was regenerated with the merged
headless, connect and real-window client report (`merged-report.xml`: 45 headless, 17 connect,
12 real-window scripts at that snapshot) as its client
JaCoCo input, the same 148-mod corpus and the same 192-scene render report:

| Stage | Covered / <!-- worldline:value modsurface.b173.local.total -->3,483<!-- /worldline:value --> | Pct | Uncovered | Uncovered by status |
| --- | ---: | ---: | ---: | --- |
| 35 headless scripts + 192 render scenes | 3,426 / 3,483 | 98.4% | 57 | 41 client, 10 render-hook, 3 server, 3 unreachable-vanilla |
| 74 client cases + 192 render scenes | **3,449 / 3,483** | **99.0%** | **34** | **21 client, 7 render-hook, 3 server, 3 unreachable-vanilla** |
| Current ledger ([mod-surface-b1.7.3](mod-surface-b1.7.3.md)) | **<!-- worldline:value modsurface.b173.local.covered_ratio -->3,464 / 3,483<!-- /worldline:value -->** | **<!-- worldline:value modsurface.b173.local.pct -->99.5%<!-- /worldline:value -->** | **<!-- worldline:value modsurface.b173.local.uncovered -->19<!-- /worldline:value -->** | **<!-- worldline:value modsurface.b173.local.status.uncovered_client -->4<!-- /worldline:value --> client, <!-- worldline:value modsurface.b173.local.status.uncovered_render_hook -->0<!-- /worldline:value --> render-hook, <!-- worldline:value modsurface.b173.local.status.uncovered_server -->0<!-- /worldline:value --> server, <!-- worldline:value modsurface.b173.local.status.uncovered_unreachable_vanilla -->15<!-- /worldline:value --> unreachable-vanilla** |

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
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason:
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
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason.
- A script had at most 5,999 ticks then, so what needs five minutes of play stayed a known gap: a dropped
  item that vanishes of age and the periodic save of the statistics.

| Case | Ticks | Targets | Trace sha256 |
| --- | ---: | --- | --- |
| `cov-rare-blocks-tail` | 127 | Portals lit from either side, chests among every mix of walls, torches and rails that ask each other for power, items used on a taken face | `b99740de2bed97bf0cb9cd6c77265c909c4d963eeb804d93c446faa20cf40da1` |
| `cov-rare-calm-tail` | 522 | A peaceful world: a dispenser that shoots at the player, nights slept through, a death with and without a bed to return to, an empty world name | `e97955b2a645ccb567b16a488aeaef5ee9559f0307a68e4df951baa8c6aadc15` |
| `cov-rare-company-tail` | 1336 | A tame wolf called over hard ground, ghasts that shoot through water, nights at the top and bottom of the world | `58742fc3776f4684dc96c5f8f8d5f7dbe23efe9e3db4c229d7d229f820c8fb6c` |
| `cov-rare-dust-tail` | 258 | Two mazes of dust on random steps with torches, repeaters and note blocks that come and go | `b305b24f2c8490ff9924c09dd0152aa1a221dbf7edfa56ce50d41f6252ea5dd4` |
| `cov-rare-far-tail` | 164 | A generated world left behind chunk by chunk, saved to disk and read back with its animals, carts and lava | `14d9401afb1622a9a87fe87f5fe221a594bcc7c7bdfa1cb7282c10de25de31db` |
| `cov-rare-grid-tail` | 1331 | Fields of blocks at the last step before a chance tick, rails that meet a slope from the side | `1f192f9ace0f5fba8e8e83638c45bea1b44cc1dffc94560d6c331ec2d6ed33ca` |
| `cov-rare-last-tail` | 5090 | A jukebox broken by hand, a cake eaten to its end, death in armour, sand over fire, a night of thunder | `090531fa724ad9bf9fe47ec4ff113a6cd3fcfb64c8adb4d1642300f72c1bb75c` |
| `cov-rare-mobs-tail` | 3527 | Throws that meet two animals in a line, spiders by day, big slimes split by a sword, a full spawner | `4f208000479aa281407e2986aebb65e2d95dbb7b853d7cd47458f6e4f0893c44` |
| `cov-rare-mounts-tail` | 1669 | Boats into walls, carts that push, climb and spill, riders that die or stand in a portal | `c062983c2054203b79c9f5faa4edfd9dd8fb078e578c5ae1e762fa82916210e2` |
| `cov-rare-nature-tail` | 1193 | Slow changes at their last step: snow, saplings, reeds, fire under rain, water held back by doors and signs | `f66c4890d8d1f3a1070632f565aed8e5d856278e09d88852e3700f2d9c3c7a83` |
| `cov-rare-nether-tail` | 812 | The Nether with a map in the hand, left and entered again, and a death there | `4e9f9fc1f52bbf6dd4e20dffa8815e7cceb3112ecfc95efcde8266cdbabc3cd2` |
| `cov-rare-peace-tail` | 1157 | A peaceful world: a ghast that goes at once, an arrow on its shooter, a line cast at things that go | `2ca3b3204a728231a91cd41671e09468cb7726d89c3623f81cde423bc8f37b7e` |
| `cov-rare-pistons-tail` | 1610 | Pistons powered from every cell, moving blocks touched, blown up and looked at, cracks on a piston head | `bd7c1def9725920ff6f46a17a293d1ee3a45a5f32fd8cdd87dba451b77e95cd0` |
| `cov-rare-power-tail` | 378 | Power asked for from the side that does not give it: torches, repeaters, dispensers, detector rails, levers | `fb630c99c18f991ed74e8c8fb7f2fbd05cecd2e56c0960b08f185e7cac56ce08` |
| `cov-rare-screens-tail` | 693 | The debug screen, both-colour glasses, the smooth camera, a full pack, lists clicked beside their lines | `954fbff211663d8ea8b5e7be2a709bf8bf118170e11b4631385c61e17660f2b1` |
| `cov-rare-sleep-tail` | 1212 | Beds with no free place beside them, monsters that find the sleeper, death with and without a bed | `0eba8f234c22b90b53d3c98991f1a562b1b6b1838e26fc67912a54a6667b2552` |
| `cov-rare-travel-tail` | 650 | Long jumps that leave areas behind with all they hold, and lightning, sand and trees at the end of the loaded area | `d44bb98e9240c18423a5121aa1c5fb4f1438b46919c7c4ab2e374232069bdc39` |
| `cov-rare-uses-tail` | 1459 | Items used where the first test refuses them | `0ec38e2f34ee2cb0a84cccbcdaafdd1625acc68621796f460a686faedbf271b4` |
| `cov-rare-wolves-tail` | 1377 | Wolves tamed, fed, struck, drowned and driven, that follow, ride a cart or fight a skeleton | `6250ff4d854abe00c91e27eb1097889c519b6711529331b11f1c96228df1dd7c` |
| `cov-rare-worlds-tail` | 687 | The list of worlds: made, renamed and removed with odd names | `186281a145a96ae1ccbe748f4d6eac7bee3e6d2058187de4bdd6c3a1834c7f97` |
| `mp-rare-again-tail` | 729 | A night beside one who stays awake, a slime that splits, items used on blocks of the server | `40935c879c60073eeeaf682ecc76c896e20428586cce78dfd1eccfac00978b83` |
| `mp-rare-people-tail` | 1140 | Another player who turns, dies and comes back; shots, beds, a portal and a fall out of the world | `ef01bc862e114d580ce8447668292aff12ab6dbd3d8468a6651c9e83d34ae87d` |
| `mp-rare-things-tail` | 1120 | Boats, carts, paintings, dyes and discs on a client, a creeper's explosion, far teleports | `c965993dd125a1765d0596af5cd345ad1a230c1ec48506db1dac56906dcc2956` |

### Client known gaps closed (official client JAR, JaCoCo 0.8.12)

17 headless and 8 connect cases aim at the 51 known gaps that the section below left, and two of them at planted
defects that no case detected ([Sensitivity sweep](sensitivity-sweep.md)). The suite now has <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->103<!-- /worldline:value --> headless
and <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->28<!-- /worldline:value --> connect cases beside the real-window ones.

- Tested branches of the game code: `15,873` -> **<!-- worldline:value account.b173.client.tested -->15,931<!-- /worldline:value -->** of <!-- worldline:value account.b173.client.total -->18,030<!-- /worldline:value -->, or
  **<!-- worldline:value account.b173.client.tested_pct -->92.2%<!-- /worldline:value -->** of the reachable ones (`91.9%` before).
- Known gaps (`rare-state`): `51` -> **<!-- worldline:value account.b173.client.rare_state -->0<!-- /worldline:value -->**. Seven branches could not be closed: no code of the
  game can bring them about, so they are in the account as `guard`, each with its reason.
- Every branch that remains is in the
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason.

| Case | Ticks | Targets | Trace sha256 |
| --- | ---: | --- | --- |
| `cov-last-carts-against-the-curve-tail` | 268 | Rings of rail with several carts, so that some enter a curve against its turn | `2dde14fa8597b96e65a4431a81dd13f7ac334f9d01c242478a0c656af73cdea7` |
| `cov-last-cold-empty-columns-tail` | 221 | Rain and snow over columns with no ground in the coldest land, and a far ghast | `b6f7b84895a682b456ae5e2ddaae63e0eb4ffb28dc636bb434cf8d860ef98afd` |
| `cov-last-crack-portal-boat-tail` | 238 | A cracked piston head, a cart boarded inside a portal, boats seen from right below, a player who dies in a cart that is gone in the same tick | `df3afc5ac0287b5d79040e0d640df759084240fc81548e05861b6ecb5610ed08` |
| `cov-last-eggs-in-a-glass-room-tail` | 94 | A hundred eggs in a glass room, until four chickens come out of one | `f089f19c51a9b492d3fe1957f4d9beb4e493a49a15a4a5194f2e3b72ade34e17` |
| `cov-last-fireball-off-the-map-tail` | 34 | A fireball that 360 TNT throw so far in one tick that it stops over land that is not loaded | `ab5bd8e84351a09a4ff7493299323b6b7c1140acc1937a214d76812e9f5934b3` |
| `cov-last-fireball-sent-back-tail` | 124 | A fireball hit back at its ghast before it is 25 ticks old | `6f0f6f60faec870ea705659141e853e0e3e46a16bfe9988b787866888b6a442b` |
| `cov-last-fireball-two-bodies-tail` | 858 | Fireballs that meet two carts in one tick, the later one in the list nearer | `0d868de459a6c7b8bd7340fdfcda1eb38d2ea590d6072bbf0788090cb7f340f4` |
| `cov-last-full-world-list-tail` | 84 | A list of worlds long enough to drag, saves without a name, statistics that the service sent earlier, a second start over the same saves | `c77174f4ead1d8f872963d342674fa9b2c4806de07f5f3d317eddf9e077be3d6` |
| `cov-last-hidden-columns-tail` | 94 | Textures loaded twice as the 3D glasses ask, and the test of what other parts hide, seen from exactly x = 0 | `700a7fd6200fca7c4eee4f0a0d82f590b6127e3e06574da82c97dd1cc64c8f48` |
| `cov-last-look-around-tail` | 300 | A small room at the bottom of the world: a new look every tick, then TNT that throws animals around | `f357b991a99f99b8f6b4483cee187b7c107fb03ec0c4610b48c4d5caf62f393a` |
| `cov-last-night-at-4096-tail` | 400 | Night at x = 4096, where the size of a table decides the order in which the spawner visits chunks | `de1fdb815d1efdcd019769d1b5584a7048a54b188da92b7d69743b79b80f3554` |
| `cov-last-rare-ground-tail` | 45 | A snowy hill at the height where snow gives way, dead bushes with no sand under them, trees that find no room | `86eafd8bad7302a59e62d3c53ee42e2c155c6a0eae550371c16b9f8ee4f93043` |
| `cov-last-record-title-tail` | 362 | The title of a record between two ticks, a death on a mount that is gone, a cart in a portal | `11c556ed5291b193aa858f4d2708b495634c76a5af6a041cddec72038f5792fe` |
| `cov-last-region-cache-full-tail` | 162 | A paused game that writes at the corners of 66 region files, so the cache is emptied while it is full | `e8da3f27f514f2c67e073bd03fda1ff1234ec39957695833965bfb61a87b9d01` |
| `cov-last-sleep-on-a-ledge-tail` | 350 | Nights slept where a monster finds a place to stand beside the bed, and one with no way to it | `1311ea0723cb59d83c35c17e1c2aa573cdf2c36f5b798aad6b1f1427d073cfce` |
| `cov-last-steep-wet-land-tail` | 56 | Land that is wet, warm and as steep as the generator allows | `ade3a409d2260afec99026c0960fbd8096b744d504b8f53b98b7a89718d75e55` |
| `cov-last-ten-minutes-tail` | 12934 | More than ten minutes of play: an item that grows old, an oven that runs dry under a full plate, the check for a paid account at tick 6000 | `1e1ca7d2abd8416cfc8b0a4446dee8d4014a5fd6730691f44718ccb04e089688` |
| `mp-last-bucket-and-cake-tail` | 152 | Water poured where the same water stands, and the last slice eaten while the cake is dug | `0a62255147c38f3da7326607717368df18f49f86fcb9435326a3a9db2bbc6e5d` |
| `mp-last-carts-both-ways-tail` | 488 | Carts that run round a ring in both directions, and a hook that is blown aside | `fdbb85f1d5991e58c15b5b34d01aedb8b3a45c6314a7d4f8ceef2c94cfaf52e0` |
| `mp-last-hook-turned-round-tail` | 298 | A hook blown across due north while the line is slow | `96a62c23244fd1650e34ebf2d60e43429e57f6108b2f41cddaeb8397bef7b08f` |
| `mp-last-moving-stone-tail` | 206 | Clicks on stones that a piston moves | `2ca570165202ba6ce9346129110cc500ebd92a668687e150d1b9ba5640875dc4` |
| `mp-last-pistons-on-things-tail` | 174 | A piston without its head goes back, one presses a boat to the floor, one pushes a painting | `ac6cf3aa699a535ec8e2234e1b992ca2fecfcf0c3866d3aa11e418c214f188ea` |
| `mp-last-same-tick-flights-tail` | 198 | Arrows whose speed is told twice in one tick, and a wolf that belongs to somebody else | `938c34968f66d7c535aff239392543c7c532eeb899d811e0648c5dbc928bc7ec` |
| `mp-last-sand-on-a-slow-line-tail` | 238 | Sand that lands on a slab and sand that hangs in webs while the server is not heard | `84ce817e4bb40a4548e07f6e39ef78ed8ca3484f9dfb37aa2a1a0675a297de41` |
| `mp-last-slow-login-tail` | 144 | A slow line at the login, and snowballs and eggs whose speed is told twice in one tick | `2b286beee8e6ded43bcf10c94d0f651f597ecd911583a453e105c286aaa7e5da` |

### Client last gaps (official client JAR, JaCoCo 0.8.12)

14 headless and 2 connect cases aim at the 253 known gaps that the earlier cases left. Each froze after
4/4 matching runs, and no earlier hash changed. The suite now has 103 headless
and 28 connect cases beside the real-window ones.

- Tested branches of the game code: `15,738` -> **15,873** of 18,030, or
  **91.9%** of the reachable ones (`91.1%` before), with the measure of the section above.
- Known gaps (`rare-state`): `253` -> **51**. The new cases close part of them. The rest
  moved to another category after their code was read again.
- Every branch that remains is in the
  [branch account](unreachable-code.md#branch-account-tested-dead-or-listed-beta-173), with a category and a reason.
- A script had at most 5,999 ticks then, so what needs five minutes of play stayed a known gap. So did
  what needs more than 256 region files, or packets of the server in an order that a run seldom gives.

| Case | Ticks | Targets | Trace sha256 |
| --- | ---: | --- | --- |
| `cov-rest-bed-under-the-sky-tail` | 934 | Nights in a bed near the greatest height, in solid rock up to the last layer: animals that find no place to start, and some that start where they cannot walk | `321d358735ebab341eee9555e40fb26945dd9d7ee8dc107102cc5868304e131f` |
| `cov-rest-carts-on-slopes-tail` | 520 | A cart taken from the pig that rides it, carts that run back and forth in valleys, powered slopes, a furnace cart sent back while it rolls | `3967e8c79cc1bfb58e6a88f2e4f0b32493e5fd54b1f0e2bce1b5ac5687ac5288` |
| `cov-rest-door-on-crossed-ledges-tail` | 280 | A portal from the Nether that finds only ledges one block wide, crossed so that both directions fit | `c62bc1a76d01223ad208bcde3326f4594476087a619721c6da3ef816eccd86a3` |
| `cov-rest-edges-of-the-world-tail` | 466 | Fire in the rain, rain over an empty column, water and light at the lowest layer, an arrow that comes down in a peaceful world | `048e2dca710d89b66ddcecbc752eb752aa2e10bf060b62a11fc7a9a7c3b2a783` |
| `cov-rest-glasses-and-lists-tail` | 490 | Red and blue glasses and occlusion queries turned on in the options, wires in every shape, lists clicked beside their rows, coloured text | `a3a5468dc3b3bb51856d87d21c108e7954176ad8158194a5fa1195ba8d993dc7` |
| `cov-rest-long-wait-in-the-dark-tail` | 1510 | A room without light: a line in a small pool, sounds from the caves, slimes in the deep | `a7d3f5afa4f9251e316b260c5bda20aebbe0a1c2c2f1e80a4cfb7b7650e46aa9` |
| `cov-rest-loose-ends-tail` | 423 | Rails pushed along by pistons, a blast beside a moving stone, a pig that dies on the hook, tall grass that burns in the rain, a catch in the rain | `ca993a0d8a22f91daeccdb934a297e56bfba9de0081bd1e853067d7837414929` |
| `cov-rest-lost-sight-tail` | 690 | A ghast that loses its prey, a fall of half a kilometre, a player replaced while the hook is out, a bolt beside land that is not loaded | `7e8cd0523417c6488a9005cb192ae381aab92a7cbc1f1b1c569f8ce98203f968` |
| `cov-rest-mixed-company-again-tail` | 1249 | The crowd of the next case with other random draws: a fireball that starts beside its target, a spider that jumps back in daylight | `369b0845c17fb628e367ad5854db95c244d9412bf4d393c49b13f699fa53c6e1` |
| `cov-rest-mixed-company-tail` | 1249 | Skeletons and spiders in a pit with a player, a creeper shot by skeletons, a ghast struck by hand | `48935e510374ebac337b6ce8b30c155456bd5e5dd15cda782960ec535592f270` |
| `cov-rest-nights-in-a-glass-cell-tail` | 3814 | Nights in a bed that stands in rock near the top of the world, then in one that hangs in a glass cell in a dark hall | `b9a9860228889f4bfc557ea0925b2500b698b4427689554721b8bf9e84d284f6` |
| `cov-rest-pet-and-great-tree-tail` | 412 | A pet called through a wall to a place with few free cells, a great tree under a glass roof | `cc60b533b5bdb371a457217e21612aac96fd569ea14a201d7bcc66584e3e3e54` |
| `cov-rest-roads-through-the-nether-tail` | 1432 | Five portals between the worlds: beside an old one, without room, above the roof line, with room for one direction only, beside a shaft with no floor | `34a67df1a2a6e32b74df18c1a9c3ccb8942e94a5a1db1f98cdb646d291fdf450` |
| `cov-rest-small-things-tail` | 1553 | Arrows, eggs and hooks into a crowd, boats and carts pulled in by a rod, slabs climbed while sneaking, a cart boarded inside a portal | `03edeac4c43324a83731c0f827d7d5a834a51cffa3203b448991c3f0ac2c9700` |
| `mp-rest-side-by-side-again-tail` | 1792 | The scenes of the next case with other random draws: the owner of a hook leaves while the hook is still out | `0a0c71de29f6a4c6a3ec50e648ce1434b8ff6e426e71e2898b6eedcc3df44384` |
| `mp-rest-side-by-side-tail` | 1792 | Bread that heals, blows, digging, sand that finds no place, a flood of explosions, pistons, wolves, boats and carts, a neighbour that dies, a journey that waits | `25a71a2d23fd399ee0b065f4dde4e6e7ddba4bb181ebf74237231e05199dea45` |

### Client tail round 3 (official client JAR, JaCoCo 0.8.12)

Official-client JaCoCo 0.8.12 merged across the headless, connect and real-window runs as above.
BEFORE is the 83 cases of the fault-tail round against the ledger of that time (491 dead `logic`
and 14 dead `network` branches). AFTER adds five headless cases (`cov-tail-probes`,
`cov-world-edges`, `cov-place-faces`, `cov-projectile-tail`, `cov-block-neighbours`) for 55 headless, 20 connect and
13 real-window cases, and subtracts the ledger with two new rules (`local-const-only` and the
shadowed caller, [unreachable code](unreachable-code.md) rules 18 and 19): 449 `b1.7.3 client` rows,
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

### Crosscheck with the wire oracle

`mp-wire-login` replays the start of the wire oracle's b1.7.3 single-client session with this
client: the wire fixture world, the wire's seeds and `server.properties`, the player `WirePlayer`,
and for 111 ticks the wire client's inputs through the LWJGL queue: the walk east (its tick 62),
the dig (pitch 62, the attack button held), the walk over the drop, hotbar slot 2, the Cobblestone
placed on top of (12, 69, 8) (pitch 36, one use click) and, in the inventory screen, the five clicks
of the 2x2 craft. `CrossCheckClientWire` (default gate, cross-oracle step) compares its published
packet sequence with the frozen wire transcript `evidence/b1.7.3/vanilla/wire/session.trace`: a
server-to-client packet of wire tick T is handled in client tick T + 1, a client-to-server packet
taken in client tick K is covered by wire tick K + 1, and the wire's N5 and N6 normalizations
(consecutive Flying packets, non-player tracker motion) are applied to the client side. All 138
server-to-client and 72 client-to-server packets agree in id and tick, the Place, the Animation
and the five WindowClicks among them.

The wire client's scripted actions (`OfficialClientOps.input`: slot clicks, place and attack
clicks) run where `PlayerControllerMP.updateController` ends, the point after which a real
client's `runTick` handles screen, mouse and keyboard input, before `updateEntities` and the
writer wake in `WorldClient.tick`. Its clicks are taken at the wake of their own tick, as a real
client's are. The window ends before the wire client's walk to the workbench: the wire clicks
window 0 without opening `GuiInventory`, so it never sends the `Packet101` that a real client sends
when it closes that screen (`EntityClientPlayerMP.closeScreen`).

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
  beside the game under Ornithe's Knot, as on the server ([lazuli-loader](server-simulation.md#lazuli-loader-knot-ornithe-host)).
  With no adapter archive it injects no hook site: `lazuli-loader` runs the vanilla cases against
  vanilla, and `lazuli-loader+probe` runs `ornithe+probe`'s case with the loader's `mod` line added.
  `equivalent.variant` (`ClientstepEquivalence`) checks a variant against another loader's frozen
  evidence with the server's rules ([cross-loader equivalence](server-simulation.md#cross-loader-equivalence)):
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
  `KnotClient` and Calamus gen2 remapping every trace equals vanilla. Cross-checked against vanilla in `CrossCheckVariants` (`spawn.b173.ornithe-client-vs-vanilla`).
  See [Babric and Ornithe lockstep comparison](babric-vs-ornithe.md#8-client-lockstep-knotclient-comparison).

### First-party client probe variants

| Variant | Case | Twins | Frozen SHA-256 | Surfaces exercised |
| --- | --- | --- | --- | --- |
| `modloadermp+probe` | `probe-surfaces` | `official,official` | `100b8c196d72b006b3739348f0ba5ab1831e83c4dab731daba7d0b834d9df3c1` | Block 210, item 12010, entity 110 (`WorldlineProbeWalker`), tile entity `WorldlineProbeTE` (`GenerateSurface` + placement), block metadata pulses, item damage `0->1->2`, workbench crafting, `EntityRendererProxy` -> `ModLoader.OnTick` -> `OnTickInGame`, mod entity `nbt=` |
| `stationapi+probe` | `probe-surfaces` | `intermediary,intermediary` | `6f427f2465d89740768e7516b9a38ac6d1b4d017127229ee833096f754fbb650` | Extended block 256 in `FlattenedChunk`, item 2258, entity `worldline:probe_walker`, tile entity `worldline:probe_block_entity` (`WorldGenEvent.ChunkDecoration` + placement), block metadata pulses, item damage `0->1->2` (with singleplayer `0xFE` loopback), workbench crafting, mod entity `nbt=` |
| `ornithe+probe` | `probe-surfaces` | `intermediary,intermediary` | `6c9e3392a4dc9fad4bc650f732b06963772b570307453d5a1ff50fcaed2f90f5` | Fabric `main` + `client` entrypoints (`init=1`), `MinecraftTickMixin` tick counter, `ChunkGeneratorMixin` decoration (`WorldlineProbeTE`), block 210 metadata pulses, item 12010 damage `0->1->2` + `ProbePacket` `0xE7` loopback + `GuiIngame` HUD chat lines (`trace 2`), 3x3 workbench crafting of `12010:1:0`, entity 110 (`WorldlineProbeWalker`) `nbt=`, intact vanilla `TextureFX` hashes |

## Limits

- One frame per tick at partial tick 0; a real client renders a variable number of frames per tick
  at varying partial ticks, and so rebuilds renderers at a rate that depends on its speed.
- Mouse look happens once per frame, after the tick, through `turn`; a real client also turns between the ticks of a multi-tick frame.
- Multiplayer runs only in connect mode, against the official server; the singleplayer scripts never
  construct `WorldClient`, packets or `PlayerControllerMP`.
- Audio is observed as names in `client-trace 1`, full call parameters plus the `ticksBeforeMusic`
  countdown in `client-trace 2`, and with the call source in `client-trace 4`; OpenAL is never
  loaded headless. The file variant `SoundPool` picks (`step.grass1`..`4`), the music track and a
  client whose OpenAL works, where a playing track holds the music countdown, are observed by the
  real-window driver (Real window). OpenAL distance attenuation and stream overlap are mixed on wall
  time there, so only the call parameters (`s` lines) and the playing states (`wp`) are exact.
- Block changes are per-tick differences; a cell changed and restored inside one tick is not
  shown.
- The stats server exchange (`stats_<name>.dat`) is never reached; `stat.joinMultiplayer`
  (`NetClientHandler.handleLogin`) counts in the connect scripts. The stats file is recorded in stat id order,
  not in the identity-hash order the client writes.
- `world flat` replaces only the surface generator; the Nether is generated by vanilla code.

## Minecraft 1.2.5 (mod-surface-scoped)

Passing `--game 1.2.5` runs the mod-surface-scoped Minecraft 1.2.5 client lockstep driver
(`oracles/client-simulation/driver125/`) against official `minecraft-1.2.5-client.jar`
(`c1c3740a912ef523a8bd46605ab5708643498330140cba175c7ce6f177e468e1`) and the RetroMCP-recompiled
1.2.5 mapped client (`local/workspaces/1.2.5/minecraft/bin`), with `b1.7.3` remaining the default.
Scope is governed strictly by the bytecode mod-surface census in
[`docs/reference/mod-surface-1.2.5.md`](mod-surface-1.2.5.md) and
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
branches (<!-- worldline:value cov.125.client.cat.logic.reach_branches -->17,477 / 23,381<!-- /worldline:value --> = **<!-- worldline:value cov.125.client.cat.logic.reach_branches.pct -->74.7%<!-- /worldline:value -->** after subtracting the <!-- worldline:value cov.125.client.cat.logic.dead_b -->505<!-- /worldline:value --> dead `logic` branches verified by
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

- **Dead code proven in `unreachable.tsv` (<!-- worldline:value unreachable.125.client.dead_branches -->665<!-- /worldline:value --> branches / <!-- worldline:value unreachable.125.client.dead_methods -->180<!-- /worldline:value --> methods total; <!-- worldline:value cov.125.client.cat.logic.dead_b -->505<!-- /worldline:value --> branches / <!-- worldline:value cov.125.client.cat.logic.dead_m -->91<!-- /worldline:value -->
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
  ([recompile defects](../concepts/recompile-defects.md)), so NaN operands no longer split the twins.
- **`TextureFlamesFX.onTick()` float reassociation, fixed:** official `nh.a()` divides by
  `(float)var3 * 1.0600001F`. The unpatched RetroMCP 1.2.5 decompile wrote
  `(float)var3 * 0.1F * 0.1F * 106.0F` (three left-associative `fmul`s, a 1-ULP difference that
  could change an `(int)` pixel byte). The patched decompiler keeps the parentheses,
  `(float)var3 * (0.1F * 0.1F * 106.0F)`, which `javac` folds to the official constant, so both
  `TextureFlamesFX` instances (`fire-0`, `fire-1`) are in the `tfx` digests and match 4/4 like the
  other seven animations.

## Boundary seams: sound and AWT

Opt-in seam instrumentation extends headless client lockstep into two previously silent engine
boundaries (Beta 1.7.3 and Minecraft 1.2.5) without changing any existing `client-simulation`
trace, hash, or PIN. Every observation is controlled by script headers that default to off:

```text
sound-seam off|above|below|both     # default: off
awt-seam off|on                     # default: off

java oracles/client-simulation/ClientLockstep.java [--game b1.7.3|1.2.5] seams-verify[:NAME]
java oracles/client-simulation/ClientLockstep.java [--game b1.7.3|1.2.5] seams-freeze[:NAME]
java oracles/client-simulation/ClientLockstep.java [--game b1.7.3|1.2.5] seams:NAME
```

Evidence lives in separate domains (`evidence/b1.7.3/vanilla/client-seams/` and
`evidence/1.2.5/vanilla/client-seams/`), each with its own schema-2 PIN checked across both twins
(`2 mapped + 2 official`).

### Sound above vs. below `paulscode`

- **Above `paulscode` (`SoundManager`, `sa` lines):** enabled by `sound-seam above` or `both`.
  `ClientstepBoundaries.Sound` captures every call entering `SoundManager` (`playSound`,
  `playSoundFX`, `playStreaming`, and `playRandomMusicIfReady` selections), writing `sa sound|stream`
  with sound name, world `(x, y, z)` in raw IEEE-754 float bits, volume, and pitch per tick, and
  `sa fx|music` with `- - -` for listener-relative sounds. This runs at any `trace` level (`1..5`)
  without initializing an audio library or needing sound files.
- **Below `paulscode` (`paulscode.sound.SoundSystem`, `sb` lines):** enabled by `sound-seam below`
  or `both`. A synchronous null audio device under `oracles/client-simulation/headless/paulscode/`
  (`SoundSystem`, `Library`, `Source`, `Channel`, `LibraryLWJGLOpenAL`, `CodecJOrbis`, `CodecWav`,
  `HeadlessAudio`) runs with zero OS audio threads or wall-clock `snooze` sleeps. At boot,
  `ClientstepBoot` lets vanilla `SoundManager.loadSoundSettings` register `LibraryLWJGLOpenAL` and
  codecs, then populates deterministic in-memory `SoundPool` entries (`ClientstepSeamOps`) so
  vanilla `SoundManager` resolves pool variants, clamps volume, scales attenuation distance (`16.0`
  or `16.0 * vol`, `att=2`), updates listener position/orientation (`func_338_a` / `setListener`),
  stops conflicting `"BgMusic"` / `"streaming"` sources (`playing()` tracked per source), and cleans
  up on exit (`closeMinecraft`). Every `newSource`, `newStreamingSource`, `backgroundMusic`,
  `quickPlay`, `quickStream`, `play`, `stop`, `pause`, `rewind`, `removeSource`, `setPosition`,
  `setVolume`, `setPitch`, `setAttenuation`, `setDistOrRoll`, `setListenerPosition`,
  `setListenerOrientation`, and `cleanup` call is emitted per tick as `sb` lines.
- **Direct probes & uncovered audio surface:** opt-in script ops `sound-opts SOUND MUSIC` and
  `paulscode quickplay|move|att|stop` test `onSoundOptionsChanged` and `SoundSystem` APIs beyond
  vanilla `SoundManager`'s own calls. Ogg/WAV/Mus bitstream decoding and OpenAL PCM mixing are not
  simulated in the null codecs; mixed-audio WAV checksums stay in real-window OpenAL Soft runs.

Two scenes of each game play sounds that depend on movement, for defects that the first scenes missed:

| Script | What it plays | Trace SHA-256 |
| --- | --- | --- |
| `sound-steps-diagonal` | Diagonal steps over natural ground, then the world is left and joined again | `13a10faf0eeed67f07c03fcad3d5d5ffe544f3f9ce55e9394aff8cbe40624284` |
| `sound-chased` | A zombie that hears and follows the walking player | `cb9d666b52130551a72a49cb934166062d68d2ac158cb83d22936ebaa7e609d4` |
| `sound-steps-diagonal-125` | Diagonal steps over planks, grass, sand and wool | `d0b4f8ea2adbf10aa68cae99d8025e91242d9dcd650810cbc9f0842732acf484` |
| `sound-chased-125` | The same chase in 1.2.5 | `e8dcca15e2132bc0a08a45c6a53052ec426f07ad493371a10118962d82c70370` |

### AWT text (`awt-seam on`, `awt` lines)

When `awt-seam on` is set, `ClientstepAwtRewriter` + `ClientstepAwt` observe Java AWT text paths
under `-Djava.awt.headless=true` without lowering headless checks (`awt-seam off` executes plain
`g.drawString` pass-throughs and leaves `TextArea` throwing `HeadlessException`):

- **`Graphics.drawString` & missing-texture warning:** `ClientstepAwtRewriter` redirects game calls
  to `Graphics.drawString(String, int, int)` and `Graphics2D.drawString(...)` through
  `ClientstepAwt`. Booting `RenderEngine` records `awt drawstring 1 10 missingtex`, and
  `@ TICK awt missing-tex PATH` exercises `RenderEngine.getTexture` missing-resource fallback to
  `missingTextureImage` (`awt missing-tex`).
- **`PanelCrashReport` crash panel:** heavyweight `java.awt.TextArea` construction inside
  `PanelCrashReport` is redirected to `ClientstepAwtArea` (`extends Component`), and `Sys.getVersion`
  rewrites to `"headless"` (without adding `org.lwjgl.Sys` to the classpath, so `lwjgl-natives:false`
  holds). During `@ TICK awt crash general|driver REASON...`, `ClientstepBoundaries.Client` builds a
  real `PanelCrashReport` (including `CanvasMojangLogo`, three `CanvasCrashReport` borders, and
  headless `Canvas.paint` over `gui/logo.png` in b1.7.3 or `gui/crash_logo.png` in 1.2.5), emitting
  both `"Minecraft has crashed!"` and `"Bad video card drivers!"` report text while normalizing
  volatile date/OS/Java/VM strings, frame lines, and dynamic `hashCode` hex values so traces agree
  across twins and JDKs.
- **Uncovered AWT surface:** heavyweight `java.awt.Frame` (`MinecraftImpl`), `java.applet.Applet`
  (`MinecraftApplet`, `MinecraftAppletImpl`), `Minecraft.loadScreen` startup canvas paint, and
  `CanvasIsomPreview` (whose help banner coordinates depend on host OS Java2D font metrics) remain
  excluded headless.

### Trade-offs for the Lazuli renderer

- **Sound boundary (`SoundManager` vs. `paulscode.sound.SoundSystem`):** Stopping at `SoundManager`
  captures every sound name, coordinate, volume, and pitch that gameplay emits with zero library
  state or codec code — ideal when Lazuli drives its own audio mixer or replays events remotely, but
  blind to `SoundPool` variant rolls, volume clamping/0.25x FX scaling, rolloff/attenuation model
  arguments, and `BgMusic` vs. `streaming` interruption logic inside `SoundManager`. Backing
  `SoundSystem` with a synchronous null audio device exercises unmodified `SoundManager` bytecode
  all the way down into `SoundSystem` parameters deterministically while keeping Ogg decoding and
  mixer scheduling outside the lockstep boundary.
- **AWT boundary:** Minecraft mixes OpenGL HUD/screen rendering (`FontRenderer`) with two AWT paths:
  Java2D `drawString` into an offscreen `BufferedImage` (`"missingtex"`) and AWT `PanelCrashReport`
  for fatal startup/GL errors. Intercepting `Graphics.drawString` and substituting heavyweight
  `TextArea` inside a headless `Panel` lets Lazuli verify missing-texture fallbacks and crash UI
  content without X11/Wayland toolkits or host font-metric nondeterminism.
