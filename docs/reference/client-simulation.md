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

The runner needs JDK 21. The game processes behind the frozen Beta 1.7.3 cases ran on Temurin 8
([game JDK](game-jdk.md)); `HashMap` iteration order is part of the observed behaviour. The pinned inputs are those of the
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

## Pages

- [Client simulation formats](client-simulation/formats.md): The client-script format and versions 1 to 5 of client-trace.
- [Client simulation evidence](client-simulation/evidence.md): The frozen Beta 1.7.3 client cases that run without a window.
- [Client simulation coverage](client-simulation/coverage.md): Which branches of the Beta 1.7.3 client the cases run, by round of cases.
- [Client simulation in a real window](client-simulation/window.md): Cases that open the game window on a private display, with their evidence.
- [Client simulation connect mode](client-simulation/connect.md): Cases that join the official server: connection, timing, script, trace and evidence.
- [Client simulation loader variants](client-simulation/variants.md): The loaders and probe mods that run on the client lockstep.
- [Client simulation for Minecraft 1.2.5](client-simulation/minecraft-1.2.5.md): The 1.2.5 client: trace, run loop, evidence and coverage.
- [Client simulation seams](client-simulation/seams.md): The sound and AWT boundaries that the client cases record.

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

### Music countdown (CANONICAL)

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
