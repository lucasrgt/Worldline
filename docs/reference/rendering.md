---
title: Rendering and GUI oracle
description: Offscreen Beta 1.7.3 rendering scenes, animation sequences, GUI census, procedural texture pack, client options round-trip, Vulkan tolerance calibration, and JaCoCo coverage.
status: stable
since: 2.0
---

# Render & GUI oracle

The render & GUI oracle executes the real Minecraft Beta 1.7.3 client renderer and GUI stack
strictly offscreen on software Mesa `llvmpipe` with no visible window, no X11 or Wayland display
connection, no wall clock, no background network or audio threads, and deterministically seeded
randomness. It freezes raw framebuffer SHA-256 digests and perceptual-tolerant image statistics
across **<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> canonical scenes** and **<!-- worldline:value render.b173.total_frames.plain -->1430<!-- /worldline:value --> frames**: **<!-- worldline:value render.b173.still -->203<!-- /worldline:value --> still scenes** (`render-scene 1` /
`render-evidence 1`; 18 world/entity/pack scenes, 13 coverage scenes, 140 GUI/options/HUD/view/flow/file probe
scenes, 9 render noise scenes, and 23 still visual criteria scenes) covering Overworld
& Nether terrain, the Beta 1.7.3 video options matrix, entity angle and hurt-effect closeups,
first-person arm/item and F5 third-person views, block render-type closeups, every reachable
`GuiScreen` subclass, container hover tooltips, a first-party procedural texture pack, GUI flows
driven through real button, slot and key input, a frame per visible settings value, HUD and
first-person overlays, client file paths and the vanilla pixel noise, plus **<!-- worldline:value render.b173.sequences -->41<!-- /worldline:value --> multi-tick animation sequences**
(`render-scene 2` / `render-evidence 2`, <!-- worldline:value render.b173.seq_frames.plain -->1227<!-- /worldline:value --> frames) covering Beta 1.7.3 mob, player (including
loopback cloak, `deadmau5` ears, and bed sleep pose), damage and
death animations, block cracks, the first-person swing, the portal texture, remote players,
thrown, falling and primed entities, pistons, spawners, particles, weather, the held map and the
statistics and achievement screens, with per-frame luminance delta grids. The `probe` scenes also write widget, field, slot and file dumps (see Scene
probes). A 4-process client
`options.txt` persistence round-trip runs beside the scenes.

## Commands

The entry point needs JDK 21 and refuses any other feature release. The frozen scenes come from
game processes on Temurin 8 ([game JDK](game-jdk.md)):

```text
java -Xmx1g oracles/rendering/RenderOracle.java verify [scene...]     # 4 fresh JVMs x scenes
java -Xmx1g oracles/rendering/RenderOracle.java freeze [scene...]     # regenerate evidence
java -Xmx1g oracles/rendering/RenderOracle.java scenes                # list still and sequence scripts
java -Xmx1g oracles/rendering/RenderOracle.java dump [scene...]       # local PNGs in .worldline/
java -Xmx1g oracles/rendering/RenderOracle.java options-verify        # 4-JVM options.txt roundtrip
java -Xmx1g oracles/rendering/RenderOracle.java options-freeze        # freeze options.txt evidence
java -Xmx1g oracles/rendering/RenderOracle.java calibrate [run...]     # defects, noise, criteria
java -Xmx1g oracles/rendering/RenderOracle.java coverage [scene...]   # JaCoCo 0.8.12 report
```

Cold-start verification command (rebuilds the native EGL shim, all twin classes, and extracted
resources from scratch with display variables unset):

```text
rm -rf .worldline/render && unset DISPLAY WAYLAND_DISPLAY XAUTHORITY && \
  java -Xmx1g oracles/rendering/RenderOracle.java verify
```

Every `verify` and `freeze` invocation executes the selected scenes across **4 separate fresh JVM
processes** run sequentially (`-Xmx1g` per child JVM):

1. **official #1** (`OfficialRenderMain`, compiled directly against the untouched official client
   JAR pinned by `games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties`, SHA-256 verified before every run);
2. **official #2** (second independent official JVM proving run-to-run determinism);
3. **mapped #1** (`MappedRenderMain`, compiled against the RetroMCP-recompiled client classes in
   `local/workspaces/b1.7.3/minecraft/bin` plus official non-class resources extracted from the
   verified official client JAR);
4. **mapped #2** (second independent mapped JVM).

Inside each JVM process, every scene executes in its own fresh `RenderLauncher` `URLClassLoader`
and fresh Mesa EGL surfaceless Pbuffer context, so no static game state (`Entity.nextEntityID`,
`RenderManager.instance`, `ModelRenderer` display lists, `GLAllocation`, `Tessellator`) or OpenGL
state leaks between scenes. All 4 processes must exit `0`, pass the no-window check, produce
`non_black_pixels > 0` on every frame (and `active_pairs > 0` on every animation sequence), and
emit byte-identical `render-evidence 1` / `render-evidence 2` files matching the committed
frozen evidence under `evidence/b1.7.3/vanilla/rendering/`.

## Offscreen renderer pin & no-window guarantee

The oracle never loads LWJGL 2.9.4's legacy 2015 `liblwjgl64.so` (which links `libX11` and fails
on JDK 21 due to `libjawt.so` missing `SUNWprivate_1.1`). Instead, `oracles/rendering/gl/`
provides a minimal pure-offscreen `org.lwjgl.*` surface delegating OpenGL 1.1 and optional
`ARBOcclusionQuery` calls through `worldline.render.bridge.WorldlineGlBridge` to a small JNI C
shim (`oracles/rendering/native/worldline_render_gl.c`), compiled on demand into the gitignored
`.worldline/render/native/libworldline_render_gl.so` and linked strictly against `-lEGL -lOpenGL`
(no `libGLX`, `libX11`, or `libwayland` `DT_NEEDED` entries).

### Pinned environment (enforced in `RenderProcess`)

- `DISPLAY`, `WAYLAND_DISPLAY`, and `XAUTHORITY` are explicitly removed from every child JVM
  environment.
- `LIBGL_ALWAYS_SOFTWARE=1`
- `GALLIUM_DRIVER=llvmpipe`
- `LP_NUM_THREADS=1` (single-threaded rasterization for cross-run bit-level determinism)
- `EGL_LOG_LEVEL=fatal`
- `__EGL_VENDOR_LIBRARY_FILENAMES=/usr/share/glvnd/egl_vendor.d/50_mesa.json`
- `-Djava.awt.headless=true`

### Recorded reference renderer

- **EGL platform:** `EGL_PLATFORM_SURFACELESS_MESA` (`EGL_OPENGL_API`, `EGL_PBUFFER_BIT`
  `854x480` RGBA8 + 24-bit depth, `EGL_CONTEXT_OPENGL_COMPATIBILITY_PROFILE_BIT`)
- **`GL_VENDOR`:** `Mesa`
- **`GL_RENDERER`:** `llvmpipe (LLVM 23.1.5, 256 bits)`
- **`GL_VERSION`:** `4.6 (Compatibility Profile) Mesa 26.3.1-arch1.3` (the scenes were first frozen with
  the package build `arch3.1`; no pixel changed)
- **Default viewport / UI settings:** `854x480`, `guiScale=2` (`427x240` scaled), `FOV=70` (60 when
  submerged in water), `renderDistance=1` (Normal, 128m far plane), `viewBobbing=false`,
  `anaglyph=false`, `advancedOpengl=false`, `limitFramerate=0`, `showDebugInfo=false`.

### Runtime no-window verification (`RenderNoWindow`)

Before and after every scene and options round-trip, each twin process fails closed unless:

1. `System.getenv("DISPLAY") == null` and `System.getenv("WAYLAND_DISPLAY") == null`;
2. `java.awt.headless == true` and `GraphicsEnvironment.isHeadless() == true`;
3. `!Display.isCreated()` (and `Display.create()` throws unconditionally);
4. `GL_VENDOR` contains `Mesa` and `GL_RENDERER` contains `llvmpipe`;
5. Kernel socket audit of `/proc/self/fd` cross-referenced with `/proc/net/unix` proves
   `x11_wayland_sockets=0`.

## Layout

| Path | Role |
| --- | --- |
| `oracles/rendering/RenderOracle.java` | Standalone JDK 21 JEP 330 entry point |
| `oracles/rendering/native/worldline_render_gl.c` | Minimal Mesa EGL surfaceless + OpenGL + occlusion-query JNI shim |
| `oracles/rendering/bridge/` | Parent-classloader JNI bridge (`worldline.render.bridge.WorldlineGlBridge`) |
| `oracles/rendering/gl/` | Windowless `org.lwjgl.*` surface (`GL11`, `GLU`, `ARBOcclusionQuery`, `Display`, `Keyboard`, `Mouse`, `GLContext`) |
| `oracles/rendering/launcher/` | Per-scene isolated `RenderLauncher` (with `-Drender.dump` for JaCoCo), ASM `RenderRewriter`, and the calibrate-only mapped-twin defects `RenderAblation`, `RenderAblationSky`, and `RenderAblationVulkan` |
| `oracles/rendering/common/` | Name-independent `RenderGame`, `RenderDriver`, `RenderSceneEvents`, `RenderProbe`, `RenderProbeExtras`, `RenderProbeMedia`, `RenderProbeState`, `RenderProbeSlots`, `RenderProbeFiles`, `RenderNames`, `RenderRunLoop`, `RenderDeferred`, `RenderScene`, `RenderSceneParser`, `RenderSceneExtras`, `RenderStats`, `RenderRoi`, `RenderAblationHooks`, `RenderSequenceStats`, `RenderPng`, `RenderNoWindow`, `RenderClock`, `RenderRandom`, `RenderReflect`, `ProceduralTexturePack` |
| `oracles/rendering/mapped/` | RetroMCP-mapped client twin (`MappedRenderGame`, `MappedRenderWorld`, `MappedRenderEntities`, `MappedRenderEvents`, `MappedRenderScreens`, `MappedRenderSupport`, `MappedRenderMain`, `MappedOptionsMain`) |
| `oracles/rendering/official/` | Untouched official-JAR client twin (`OfficialRenderGame`, `OfficialRenderWorld`, `OfficialRenderEntities`, `OfficialRenderEvents`, `OfficialRenderScreens`, `OfficialRenderSupport`, `OfficialRenderMain`, `OfficialOptionsMain`) |
| `oracles/rendering/runner/` | `RenderRunner`, `RenderBuilder`, `RenderProcess`, `RenderCoverage`, `RenderOfficialCoverage`, `RenderCoverageReport`, `RenderOptionsRunner`, `RenderCalibrate`, `RenderFeatures`, `RenderFeaturesVulkan`, `RenderEvidenceStats`, `RenderRegionMetrics` |
| `oracles/rendering/scenes/` | Committed scene scripts: <!-- worldline:value render.b173.still -->203<!-- /worldline:value --> `render-scene 1` stills + <!-- worldline:value render.b173.sequences -->41<!-- /worldline:value --> `render-scene 2` animation sequences (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> files) |
| `evidence/b1.7.3/vanilla/rendering/` | Committed evidence: <!-- worldline:value render.b173.still -->203<!-- /worldline:value --> `render-evidence 1` stills + <!-- worldline:value render.b173.sequences -->41<!-- /worldline:value --> `render-evidence 2` sequences (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> files) plus `client-options.{txt,schema,evidence}` (no pixels or PNGs committed) |

## Scene script formats (`render-scene 1` and `render-scene 2`)

UTF-8 text with LF endings (`#` starts a comment; blank lines ignored). First non-comment line must
be `render-scene 1` (single still frame) or `render-scene 2` (deterministic multi-tick animation
sequence).

| Directive | Arguments / meaning |
| --- | --- |
| `name` | Scene identifier (matches `<name>.scene`) |
| `world` | `overworld` (dim 0), `nether` (dim -1), `flat` (dim 0 flattened stage), or `none` |
| `seed` / `preload` | Signed 64-bit world seed (default `17320110707`) and chunk preload radius |
| `camera` | `x y z yaw pitch` (`y` is feet altitude or `~offset` above surface `getHeightValue`) |
| `graphics` | `fancy` or `fast` (`ambient-occlusion` defaults to `graphics` unless set explicitly) |
| `ambient-occlusion` | Explicit `0` or `1` override for `GameSettings.ambientOcclusion` |
| `render-distance` | `0` (Far, 256m), `1` (Normal, 128m), `2` (Short, 64m), `3` (Tiny, 32m) |
| `gui-scale` | `0` (Auto), `1` (Small), `2` (Normal, default), `3` (Large) |
| `view-bobbing` / `walk-bob` | `0\|1` and `distanceWalked bobAmplitude` for `setupViewBobbing` |
| `anaglyph` / `advanced-opengl` | `0\|1` for 3D anaglyph and `ARBOcclusionQuery` culling in `RenderGlobal` |
| `limit-framerate` / `smooth-camera` | `0\|1\|2` framerate cap and `0\|1` smooth camera flag |
| `third-person` | `0\|1` F5 third-person camera (adds player to `world.loadedEntityList`) |
| `time` / `weather` / `partial-ticks` / `ticks` | World time, `clear\|rain\|thunder`, frame partial tick, and settle ticks (default 200, see Run loop) |
| `screen` | Any of the 27 reachable screens (`none`, `main-menu`, `options`, `video-settings`, `controls`, `texture-packs`, `select-world`, `create-world`, `rename-world`, `delete-world`, `multiplayer`, `connecting`, `connect-failed`, `download-terrain`, `conflict-warning`, `error-oom`, `pause`, `inventory`, `crafting`, `furnace`, `chest`, `dispenser`, `edit-sign`, `chat`, `sleep`, `achievements`, `stats`, `death`) |
| `mouse-gui` | `scaledX scaledY` cursor position for hover highlights and tooltips |
| `texture-pack` | `none`, `procedural`, or `procedural-available` |
| `hide-gui` / `health` / `air` / `armor` | HUD visibility, health (`0..20`), air (`0..300`), and 4 armor slot item IDs |
| `hurt-time` / `fire` / `portal-time` / `sleep` | Player hurt camera tilt, first-person fire overlay, portal wobble/overlay, and sleeping state |
| `held` / `hotbar` / `inv` | Selected hotbar slot (`0..8`) and player inventory stacks (`slot itemId count damage`) |
| `chest-item` / `furnace-item` / `craft-item` / `dispenser-item` | Container slot contents; `furnace-state burn currentBurn cook` |
| `chat-msg` / `chat-input` / `record-msg` | In-game chat history, chat input text, and jukebox now-playing banner |
| `last-server` / `stats-tab` / `rename-folder` / `edit-sign` / `seed-save` | Deterministic GUI screen state setup |
| `achievement-toast` | `AchievementList.achievementList` index and optional milliseconds (default 1500): `GuiAchievement.queueTakenAchievement`, the virtual clock moved that far (the toast is fully shown from 375 to 2625 ms of its 3 s), and `updateAchievementWindow` after the frame, as `Minecraft.run` calls it |
| `fill` / `block` / `sign` / `spawner` | World block, sign text, and mob spawner edits |
| `mob` | `type x y z yaw [k=v,...]` (`color`, `sheared`, `size`, `saddle`, `tamed`, `sitting`, `angry`, `hurt`, `death`, `powered`, `ignited`, `flap`, `swing`, `jump_delay`, `owner`, `health`, `airborne`) |
| `drop` / `minecart` / `boat` / `arrow` / `painting` | Non-mob entity showcase directives |
| `tnt` / `falling` / `projectile` | Primed TNT, falling sand, and `snowball\|fireball\|lightning` entities |
| `roi` | `NAME X Y W H GW GH`: a framebuffer rectangle (pixels, top-left origin) whose statistics the evidence records as a `roi` line (Evidence formats); `W` and `H` divide by the `GW x GH` luma cell grid |
| `blobs` | `NAME X Y W H MIN`: a framebuffer rectangle whose pixels at BT.601 luma `MIN` (1..255) or above the evidence records as a `blobs` line (Evidence formats): their count, 8-connected components, largest component, mean luma and centroid |

### Sequence extension directives (`render-scene 2` only)

| Directive | Arguments / meaning |
| --- | --- |
| `sequence` | `ticks=<N> [step=<S>] [from=<F>] [partials=<p0,p1,...>]` — steps `N` consecutive deterministic game ticks (`tick 0..N-1`) with fixed camera and captures every `partial` on ticks where `tick >= F` and `(tick - F) % step == 0` (`F` defaults to 0 and is written in the evidence header only when set). Each tick advances `RenderClock` by 50 ms, runs the sequence tick of Run loop (mob spawning off) and drains light and dirty chunks before rendering `partials` (testing both tick-to-tick simulation and sub-tick interpolation). |
| `player-in-world` | `0` or `1` — registers the fixed camera `EntityPlayerSP` in `world.playerEntities` (without adding it to `loadedEntityList`) so mobs (`EntityCreeper`, `EntityGhast`, `EntitySlime`, `EntityWolf`) detect the player organically while the camera stays fixed. |
| `other-player` | `username x y z yaw [held=<itemId>]` — spawns a deterministic local-skin `EntityOtherPlayerMP` (`skinUrl=null`, `/mob/char.png`) tracked by index after `mob` directives. |
| `event` | `<tick> <action> [args...]` — triggers an authentic Beta 1.7.3 gameplay action at the start of `<tick>` before advancing that tick: `walk <idx> <tx> <ty> <tz>` (`world.getEntityPathToXYZ`), `walk-direct <idx> <tx> <ty> <tz>` (direct `PathEntity`), `target <idx> <camera\|idx\|none>`, `look-interest <idx> <camera\|idx> [ticks]`, `hold-slot <slot>`, `damage <idx> <amount> [attacker]`, `camera-hurt <yaw>`, `heal <idx> <amount>`, `shear <idx>` (`EntitySheep.interact` with shears), `move-player <idx> <x> <y> <z> <yaw> <steps>` (`setPositionAndRotation2`), `swing <idx>` (`EntityPlayer.swingItem`), `slime-hop <idx> [delay]`. `RenderSceneEvents` adds verbs that are each one vanilla call (`<who>` is an index or `camera`): `equip <who> <slot> <itemId> [damage]` (`outfitWithItem`, the `Packet5` handler; slot 0 held, 1..4 boots to helmet, `-1` empties), `sneak <who> 0\|1` (`DataWatcher.updateWatchedObjectsFromList` with flag bit 1 of byte 0, the `Packet40` handler), `status <who> <code>` (`handleHealthUpdate`, the `Packet38` handler), `use-item <who>` (`PlayerController.sendUseItem` with the held stack, skipped without one as `Minecraft.clickMouse` does), `use-block <x> <y> <z> <side>` (`sendPlaceBlock` for the camera player), `break-block <x> <y> <z> <side>` (`sendBlockRemoved`), `set-block <x> <y> <z> <id> [meta]` (`World.setBlockAndMetadataWithNotify`), `strike <x> <y> <z>` (`World.addWeatherEffect` with a new `EntityLightningBolt`), `key-state <code> 0\|1` (`EntityPlayerSP.handleKeyPress`), `join-camera` (`World.spawnPlayerWithLoadedChunks`: the world ticks the camera player from then on, and the run loop stops replaying its held tick), `craft <itemId> <count>` (`ItemStack.onCrafting`, the stats call of `SlotCrafting.onPickupFromSlot`). |

## Scene probes (`probe`, `probe-before`, `probe-after`)

A probe drives the open screen through its own input methods and writes what it sees into the
evidence, between the image statistics and the `end` line. Scenes without a probe directive are
unchanged. `RenderProbe`, `RenderProbeState`, `RenderProbeSlots` and `RenderProbeFiles` are common
code: `RenderNames` resolves RetroMCP names to the official ones through the copy of
`conf/mappings.tiny` that `RenderBuilder` puts beside the official twin
(`worldline-names.tiny`), so both twins run the same probe code and write the same lines.

`probe-before` runs after boot and before the scene's `screen`; `probe` runs after it;
`probe-after` runs after the frame and before the capture. In `render-scene 2`, `event TICK probe
OP...` runs a probe op at the start of that tick. Every op first writes `probe <op line>`.

| Op | Effect |
| --- | --- |
| `widgets` | Dumps the open screen (below) |
| `click ID` | `GuiScreen.mouseClicked` at the centre of button `ID`, then `mouseMovedOrUp` on the screen now open (`GuiScreen.handleMouseInput` order) |
| `press X Y` / `slider ID FRACTION` | The same at GUI coordinates / at `FRACTION` of a slider's track |
| `slot INDEX BUTTON` | The same at the centre of `Container.slots[INDEX]` of the open `GuiContainer` |
| `type TEXT` / `key CODE [CHAR]` | `keyTyped(c, 0)` per character (`\s` is a space) / one `keyTyped((char) CHAR, CODE)` |
| `slot-press X Y` | Three `drawScreen` calls with mouse button 0 up, down, up: `GuiSlot` polls `Mouse.isButtonDown` in `drawScreen` and only takes a press after a frame that saw it released |
| `update N` | `updateScreen` `N` times (cursor blink, counters) |
| `threads` | Runs the threads the last actions started (`RenderDeferred`, below) |
| `set TARGET Owner.field VALUE` / `get TARGET Owner.field` | Writes or reads one field of `mc`, `player`, `settings`, `controller`, `ingame`, `renderer`, `global` or `mouse` |
| `partial-time` | Calls `PlayerController.setPartialTime(partial)` before every frame, as `Minecraft.run` does |
| `vignette N` | `GuiIngame.renderVignette` `N` times with the player's brightness (each call moves `prevVignetteBrightness` 1%, as one frame does) and the value after them; the frame itself shows the settled vignette (Run loop) |
| `chat-age N` | Every HUD chat line aged `N` ticks |
| `mouse GX GY BUTTON` | The cursor at GUI coordinates and button 0 held (`1`) or released (`0`); every following frame's `updateCameraAndRender` passes them to `drawScreen`, and `GuiSlot` and `GuiAchievements` poll the button there |
| `fish X Y Z` | `new EntityFish(world, player)` moved to `X Y Z` and joined to the world |
| `sound-boundary` | `SoundManager.loadSoundSettings` (volumes must be 0, so no library loads), then the manager is marked loaded with a `SoundSystem` subclass that is never constructed and ignores `stop`/`setVolume`: the volume sliders run unchanged |
| `home` | `Minecraft.minecraftDir` set to the run directory (`GuiTexturePacks` reads `getMinecraftDir()`) |
| `options` | `options.txt` size, SHA-256 and every line |
| `files DIR` | Every file and directory under `DIR` with size and SHA-256, sorted |
| `touch PATH` / `delete PATH` | An empty first-party file / removes one |
| `app-dir OSNAME` | `Minecraft.getAppDir("minecraft")` with `os.name` and `user.home` set for the call |
| `resources` | `new ThreadDownloadResources(mcDataDir, mc)` (not started) and `reloadResources`; dumps the three sound pools |
| `screenshot` | `ScreenShotHelper.saveScreenshot(mcDataDir, 854, 480)`: the chat message, the file name and the PNG size (never the pixels) |
| `loading PERCENT TITLE\|MESSAGE` | `LoadingScreenRenderer.printText`, `displayLoadingString`, one virtual tick, `setLoadingProgress`; the frame is captured without `renderFrame` |

Screen dumps write `gui screen NAME w= h=`, one `gui button` line per `controlList` entry (id,
class, position, size, `enabled`, `enabled2` as `visible`, label), `gui field` for every primitive
or `String` instance field of the screen class and its superclasses below `GuiScreen` (RetroMCP
names, sorted), `gui text` for `GuiTextField`s, `gui list` for list fields (each element's
primitive fields), `gui slotlist` for `GuiSlot` fields, `gui sign` for the edited
`TileEntitySign`, and for containers `gui container`, every non-empty `gui slot` and the
`gui cursor` stack. While the same screen class stays open only changed lines are written;
`gui gone` marks a line that disappeared without a replacement. The run directory is written as
`$RUN`.

Threads: `GuiConnecting`'s constructor starts `ThreadConnectToServer`. `RenderRewriter` turns that
one `Thread.start` (RetroMCP and official class names) into `RenderDeferred.start`, and the
`threads` op runs it on the main thread, where the real thread would first get the CPU after the
click. `flow-multiplayer-connect` connects to `127.0.0.1:1`: a loopback connection that is
refused at once, so no packet leaves the machine.

F3: `RenderRewriter` turns `Runtime.maxMemory`, `totalMemory` and `freeMemory` into fixed
`RenderClock` values (1024, 512 and 384 MB); only the F3 overlay reads them.

## Run loop

Both twins replay the vanilla client loop through `common/RenderRunLoop.java`. It reaches the game
through RetroMCP names (`RenderNames`), so the official and the recompiled twin run the same code.
`census/run-loop/run-loop-census.tsv` gives every call of `Minecraft.run` and `Minecraft.runTick` its
render status. Line numbers below are RetroMCP `Minecraft.java` lines.

- **Frame** (every prepare, still and sequence frame; `run:507-598`): the bounding-box and vector
  pools, `RenderBlocks.fancyGrass`, `GL_TEXTURE_2D`, one `World.updatingLighting`, the
  third-person reset inside an opaque block, `PlayerController.setPartialTime`,
  `updateCameraAndRender`, the F3 chart (tick time 0), `GuiAchievement.updateAchievementWindow`,
  the F2 poll and `isGamePaused`.
- **Settle tick** (`ticks`, default 200, before a still frame and before sequence tick 0): the
  client half of `runTick`: `getMouseOver`, `setCurrentChunkOver`, `updateController`, the terrain
  bind and `updateDynamicTextures`, the difficulty, `updateRenderer` (fog and held item),
  `updateClouds`, the tutorial toast, `randomDisplayUpdates` around the camera and
  `updateEffects`. The world does not tick, and the HUD counters, chat ages and the open screen
  stay as the scene writes them.
- **Sequence tick**: all of `runTick` except input and the player join: `GuiIngame.updateTick`,
  the death and sleep screen checks, `updateScreen`, the lightning flash countdown,
  `updateEntities`, `World.tick` with mob spawning off, `randomDisplayUpdates` and
  `updateEffects`, each skipped while `isGamePaused` as in vanilla.

What a still frame shows is the settled client:

- **Fog.** `EntityRenderer.updateRenderer` moves `fogColor1` 10% per tick from 0. It reaches its
  float fixed point within 144 ticks for every light level and render distance; the former 40
  ticks left the fog and clear colour about 1.5% dark.
- **Vignette.** `GuiIngame.renderVignette:294` moves `prevVignetteBrightness` 1% per frame from 1.0.
  The settle replays that call frame by frame until the float stops changing (at most about 9,900
  frames), under the conditions `updateCameraAndRender:393` draws the overlay, inside a 1-pixel
  scissor that the frame then clears. Before, one frame left it at about 0.99: a near-full vignette
  in every fancy-graphics scene.
- **Ambient particles.** `runTick:1156` calls `World.randomDisplayUpdates` around the player every
  tick: torch smoke and flames, portal, lava, fire, redstone dust and spawner particles. They live
  at most 80 ticks, so 200 ticks reach their steady population. Its block `Random` is the World
  role's first site (`RenderRandom`).
- **Tutorial toast.** A fresh profile has not opened the inventory, so
  `EntityPlayerSP.onLivingUpdate:35-36` queues the "Taking Inventory" hint every tick and
  `updateAchievementWindow` draws it at the top right of every frame, over screens too; an
  information toast never times out. The camera player is held outside the entity list, so the
  twins run those two lines in its place. `startGame:248` sets the key formatter, so the hint reads
  `Press 'E' to open your inventory.` `achievement-toast` unlocks the achievement and its parents
  first (`EntityPlayerSP.addStat` needs the parent), and `screen achievements` unlocks Taking
  Inventory, so those scenes show no hint.
- **Light before chunks.** Each vanilla frame runs the queued light updates (`run:541`) before it
  builds chunks, and building a chunk can load a neighbour whose light is then queued. The twins
  drain the light, then every dirty renderer, and repeat until no light update is left. Before,
  chunks loaded during the drain were meshed with their light still queued.
- **Chunk centre.** `changeWorld:1304-1309` and `runTick:941-948` centre
  `ChunkProviderLoadOrGenerate` on the player. Beyond 15 chunks from that centre `provideChunk`
  returns the blank chunk, so a scene far from the origin needs it before the preload.

Not replayed:

- input (`handleInput`, key and mouse events); probes call the screens directly;
- the player join (`joinEntityInSurroundings` every 30 ticks): the camera is a held observer, so
  mobs only see it with `player-in-world 1`, and F3 `E:` and `T: All:` are one lower than in
  vanilla;
- the once-a-second fps text (`mc.debug`): it counts frames per wall-clock second and render
  scenes have no frame rate, so F3 line 1 reads `Minecraft Beta 1.7.3 ()`;
- the stats sync, the paid-copy check thread at tick 6000 and the multiplayer `GuiSleepMP`.

## GUI flows and probe scenes

`flow-*` scenes click through screens and record every transition; the frame is the last screen.

| Scene | What is driven |
| --- | --- |
| `flow-options-general` | Title -> Options; Difficulty x4 (Normal, Hard, Peaceful, Easy, Normal), Invert Mouse x2, Music/Sound/Sensitivity sliders (`*yawn*` at 0, value x 200 % otherwise) |
| `flow-options-video` | Options -> Video Settings; every option cycled back (Render Distance Normal, Short, Tiny, Far; Performance Max FPS, Balanced, Power saver); GUI Scale ends on Large |
| `flow-options-controls` | Options -> Controls; all 10 bindings rebound by `keyTyped` (Escape binds Escape), Done, Controls again |
| `flow-pause-options` / `-stats` / `-achievements` | Pause menu buttons; Options from a world; Statistics tabs; Back to game |
| `flow-achievements-done`, `flow-title-quit`, `flow-conflict-warning`, `flow-connect-failed-back`, `flow-connecting-cancel`, `flow-error-screens`, `flow-download-terrain`, `flow-death-title` | The remaining buttons and keys of those screens |
| `flow-multiplayer-connect` | Title -> Multiplayer; address editing; Connect -> GuiConnecting -> connect thread -> GuiConnectFailed `Connection refused`; `lastServer:127.0.0.1_1` |
| `flow-world-rename` / `-delete` / `-old-backup` | World list selection, GuiRenameWorld, GuiYesNo Cancel and Delete, the list read from `level.dat_old` |
| `flow-world-create` / `-create-play` / `-play` / `-convert` | Name and seed fields, the `-` folder suffix, Create (`startWorld`, the loading screen, the new world), Play on a McRegion save and on a version-0 save (conversion) |
| `flow-texture-packs` / `-done` / `-remove` | Pack selection (`skin:` in `options.txt`), Open folder, Done, pack unload and default fallback after removal |
| `flow-inventory-craft`, `flow-crafting-take`, `flow-furnace-take`, `flow-chest-move`, `flow-dispenser-move` | Left and right slot clicks, crafting results, closing the inventory |
| `flow-chat-type` / `-send`, `flow-edit-sign`, `flow-sleep` | Typing, the 100- and 15-character caps, line moves, Enter, Done |

Settings, overlay, renderer and file scenes:

| Scenes | Subject |
| --- | --- |
| `opt-gui-scale-small`, `-large`, `-auto` | HUD at GUI scale 1, 3 and 0 (Auto is 2 at 854x480) |
| `opt-limit-framerate-power` | Power saver: same pixels as Max FPS once chunks are drained |
| `opt-mouse-sens-zero`, `-max`, `opt-mouse-invert`, `opt-mouse-smooth` | One mouse delta through `updateCameraAndRender` at sensitivity 0 and 1, inverted, and smoothed |
| `opt-fast-run-loop`, `opt-cave-fast-ao`, `opt-ao-night-on`, `-off`, `-fast` | Fast graphics as `Minecraft.run` leaves it (`RenderBlocks.fancyGrass = false`); smooth lighting on and off in a torch-lit night scene; fast graphics with smooth lighting on |
| `hud-debug-f3`, `hud-vignette-day`, `-night`, `-cave`, `hud-bars-1`, `-half`, `-full` | F3 text, the settled vignette, health/air/armour bars underwater |
| `hud-pumpkin-blur`, `hud-portal-low`, `-full`, `hud-fire`, `hud-in-wall`, `hud-block-outline` | First-person overlays |
| `hud-achievement-in`, `-in-late`, `-out`, `-gone` | The toast at 100, 250, 2800 and 3100 ms (`achievement-toast INDEX MS`) |
| `hud-sleep-start`, `-end`, `hud-chat-fade`, `-hidden`, `hud-record-fade` | Sleep dimming, chat line fade, record banner fade |
| `anim-block-break`, `anim-first-person-swing`, `anim-portal-fx` | Crack stages 0..9, the 8-tick swing at partial ticks 0 and 0.5, `TexturePortalFX` frames |
| `view-bob-item-a`, `-b`, `view-held-map`, `view-fishing` | View bobbing with a held block, `MapItemRenderer`, `RenderFish` |
| `file-app-dir`, `file-screenshot`, `file-resources`, `file-loading-screen` | Client directories, F2 names, the local resource walk, `LoadingScreenRenderer` |

## Probe scene findings and key digests

| Scene | Frozen `rgba_sha256` or `sequence_sha256` |
| --- | --- |
| `flow-options-video` | `bcd579459e9c79561bf33e1e1def4eb2b0214f90fd6d48bf69fbfdf9b57579dd` |
| `flow-options-controls` | `3959d7eb6cd44427b582fa68c2fdacceeb949a0d0dc09bbb3e84d9bdc1af56b4` |
| `flow-multiplayer-connect` | `9382447ea9cd41b8ebf8b34f632e772f3a0b0a33f0d4e985dc872d550727319b` |
| `flow-world-create-play` | `60ccdfc24862b0ad9d6c585913a1ced5f56a62dbfc53be408363edd09f0bd73f` |
| `opt-ao-night-on` / `-off` / `-fast` | `366e7390…` / `7466d2a0…` / `fd610602…` |
| `opt-fast-run-loop` | `f1c1d2c4597d6ce1d2a6c268b69091e6744fbcae8e0b4c02c013c9fcd8dd7936` |
| `hud-debug-f3` | `4f82b5d88fb4781398ef97af45b4654cd4d53c895a8ab92b9b93aba5ecada304` |
| `hud-achievement-in` / `-out` | `4362d6ed…` / `58b8c9ff…` |
| `anim-block-break` (sequence) | `be64c5100daf1ff2f3c2ef504dc8a99890e0ef9777c0de5f9a0ee0cd4fa01a6c` |
| `anim-first-person-swing` (sequence) | `e59b8c52979be086ee4c2ec934a07cd008a7e2a7d30053ac35b6301a8894f983` |
| `anim-portal-fx` (sequence) | `f0567cf1c0541c61983a7786711f8a4eac34b603b08ffd7ab973b7b17eaa67db` |

`options.txt` after the general flow's Done: 383 bytes,
`97dc3ed6f79095af115d6add921dcaa15e3cb395d8b9bb7a4b12b201f926de65`; after the key rebinding:
386 bytes, `e8d2f0007c2243aae1a3ad202ab331fbd826f989500399f055c14f199b52da89`.

Findings a reimplementation can get wrong:

- Sliders do not save. `options.txt` keeps the last option button click until Done (or the next
  button) calls `saveOptions`. The file is written with `\n` line ends and a trailing newline.
- Sensitivity shows `*yawn*` at 0, `HYPERSPEED!!!` at 1 and `value x 200 %` otherwise (0.5 shows
  `100%`). Render Distance cycles Normal, Short, Tiny, Far; the fog key does the same and Shift+fog
  goes back (`(value + delta) & 3`). Difficulty from Normal goes Hard, Peaceful, Easy, Normal.
- GUI Scale Large and Auto both give scale 2 at 854x480: `ScaledResolution` stops when
  `width / (scale + 1) < 320`.
- `lastServer` stores `:` as `_` and the multiplayer field reads it back as `:`. A refused
  connection shows `Failed to connect to the server` and `Connection refused`.
- In singleplayer the chat key opens nothing (`runTick` checks `isMultiplayerWorld()`), Enter in
  `GuiChat` closes it without adding a line, and F1/F3/F5/F8 are ignored while a screen is open.
- A short `GuiSlot` list is centred (`amountScrolled` goes negative), so the first world of two is
  at y 88..123, not at the top. A press is only taken after a frame that saw the button up.
- Renaming rewrites `level.dat` in place and leaves `level.dat_old`; the world list falls back to
  `level.dat_old` when `level.dat` is missing. A new world's folder gets `-` appended while the
  name exists. Loading a save creates the four region files around spawn with only their 8 KiB
  headers; converting a version-0 save rewrites `level.dat` with version 19132.
- The seed field has `maxStringLength` 0, which means no limit; the name field allows 32.
- Rebinding shows `> KEY <` while waiting; Escape binds Escape. Key names are LWJGL's.
- Screenshots are named from the clock in the default time zone, `_2` for a second shot in the same
  second. `getAppDir` gives `~/.minecraft` on Linux and Solaris, `%APPDATA%/.minecraft` (or
  `~/.minecraft` without `APPDATA`) on Windows, `~/Library/Application Support/minecraft` on macOS
  and `~/minecraft` elsewhere.
- `streaming/` sound names keep their digits only after `loadSoundSettings`; a resource file at
  the top of `resources/` fails to install.
- The achievement toast slides in over 375 ms and out after 2625 ms of its 3000 ms; HUD chat lines
  are shown fully until 180 ticks, fade until 200 and then hide.
- Fast graphics drops the grass side overlay (`RenderBlocks.fancyGrass`, set by `Minecraft.run`),
  and smooth lighting is its own option: fast graphics with smooth lighting on is valid.

## Beta 1.7.3 video options audit

Direct inspection of `net.minecraft.src.GameSettings` (`kv`), `EnumOptions` (`ht`), and
`GuiVideoSettings` (`nj`) in the official Beta 1.7.3 client JAR confirms:

- Beta 1.7.3 has **no brightness or gamma slider** (gamma was introduced in Beta 1.8). Scene
  lighting contrast is therefore tested across daytime sky, moonlit night, Nether, underwater,
  submerged lava, and enclosed torch-lit cave interiors with slabs and stairs.
- Beta 1.7.3 has **no standalone clouds toggle**. Clouds are controlled by `fancyGraphics` (3D
  extruded clouds vs flat 2D clouds) and `renderDistance` (sky dome renders only for Far=`0` and
  Normal=`1`; Short=`2` and Tiny=`3` skip `renderSky` and tighten linear fog).
- Every video option present in Beta 1.7.3 `GuiVideoSettings` is exercised across dedicated scenes:
  `fancyGraphics` (`fancy`/`fast`), `ambientOcclusion` (`on`/`off`, decoupled from `fancyGraphics`
  in `opt-cave-ao-on` vs `opt-cave-ao-off` vs `opt-cave-fast`), `renderDistance` (`0` Far, `1`
  Normal, `2` Short, `3` Tiny), `viewBobbing` (`on`/`off`), `anaglyph` (`on`/`off`),
  `advancedOpengl` (`on`/`off` with real `GL_ARB_occlusion_query`), `guiScale`, and `limitFramerate`
  (verified in `options.txt` persistence and `GuiVideoSettings`).

## Bytecode-derived GUI screen census

Scanning every class in `local/artifacts/minecraft-b1.7.3-client.jar` for inheritance from
`GuiScreen` (`da`) yields **29 subclasses**: 1 abstract base (`GuiContainer` / `id`), **27 concrete
reachable screens**, and **1 unreachable dead screen** (`GuiUnused` / `ce`).

| Official | Mapped | Status | Scene(s) |
| --- | --- | --- | --- |
| `id` | `GuiContainer` | Abstract base (covered via all 5 subclasses) | `gui-inventory`, `gui-crafting`, `gui-furnace`, `gui-chest`, `gui-dispenser`, `gui-tooltip-*` |
| `fu` | `GuiMainMenu` | Rendered (4/4 MATCH) | `gui-main-menu` |
| `co` | `GuiOptions` | Rendered (4/4 MATCH) | `gui-options` |
| `nj` | `GuiVideoSettings` | Rendered (4/4 MATCH) | `gui-video-settings` |
| `up` | `GuiControls` | Rendered (4/4 MATCH) | `gui-controls` |
| `ft` | `GuiTexturePacks` | Rendered (4/4 MATCH) | `gui-texture-packs` (with procedural pack loaded) |
| `rq` | `GuiSelectWorld` | Rendered (4/4 MATCH) | `gui-select-world` (2 seeded worlds: McRegion + legacy) |
| `fj` | `GuiCreateWorld` | Rendered (4/4 MATCH) | `gui-create-world` |
| `jk` | `GuiRenameWorld` | Rendered (4/4 MATCH) | `gui-rename-world` |
| `qt` | `GuiYesNo` | Rendered (4/4 MATCH) | `gui-delete-world` |
| `lq` | `GuiMultiplayer` | Rendered (4/4 MATCH) | `gui-multiplayer` |
| `vx` | `GuiConnecting` | Rendered (4/4 MATCH) | `gui-connecting` (allocated without starting TCP thread) |
| `ex` | `GuiConnectFailed` | Rendered (4/4 MATCH) | `gui-connect-failed` |
| `gg` | `GuiDownloadTerrain` | Rendered (4/4 MATCH) | `gui-download-terrain` |
| `qh` | `GuiConflictWarning` | Rendered (4/4 MATCH) | `gui-conflict-warning` |
| `x` | `GuiErrorScreen` | Rendered (4/4 MATCH) | `gui-error-oom` |
| `oz` | `GuiIngameMenu` | Rendered (4/4 MATCH) | `gui-pause` |
| `ue` | `GuiInventory` | Rendered (4/4 MATCH) | `gui-inventory`, `gui-tooltip-inventory` |
| `oo` | `GuiCrafting` | Rendered (4/4 MATCH) | `gui-crafting`, `gui-tooltip-crafting` |
| `ov` | `GuiFurnace` | Rendered (4/4 MATCH) | `gui-furnace` |
| `hp` | `GuiChest` | Rendered (4/4 MATCH) | `gui-chest`, `gui-tooltip-chest` |
| `gq` | `GuiDispenser` | Rendered (4/4 MATCH) | `gui-dispenser` |
| `yc` | `GuiEditSign` | Rendered (4/4 MATCH) | `gui-edit-sign` |
| `gc` | `GuiChat` | Rendered (4/4 MATCH) | `gui-chat` |
| `gh` | `GuiSleepMP` | Rendered (4/4 MATCH) | `gui-sleep` |
| `xm` | `GuiAchievements` | Rendered (4/4 MATCH) | `gui-achievements` (with unlocked tooltip hover) |
| `dv` | `GuiStats` | Rendered (4/4 MATCH) | `gui-stats-general`, `gui-stats-blocks`, `gui-stats-items` |
| `ch` | `GuiGameOver` | Rendered (4/4 MATCH) | `gui-death` |
| `ce` | `GuiUnused` | **Unreachable** | See below |

### Unreachable screen (`GuiUnused` / `ce`)

`javap -p -c ce` on `minecraft-b1.7.3-client.jar` proves `GuiUnused` (`ce`) is dead code from an
earlier Minecraft release:

1. ProGuard stripped its `<init>` constructor entirely from the official JAR bytecode; it has no
   constructor and cannot be instantiated via `new`.
2. It has no construction site anywhere in the client JAR; the only reference is the guard
   `if (!(this.currentScreen instanceof GuiUnused))` in `Minecraft.displayGuiScreen`.
3. Its two private fields (`a`, `i` / `message1`, `message2`) are never written; calling
   `drawScreen` with `null` strings throws `NullPointerException` inside `FontRenderer`.

## First-party procedural texture pack

`ProceduralTexturePack.java` generates `worldline-procedural.zip` at runtime into the gitignored
`.worldline/render/.../texturepacks/` directory with fixed ZIP entry timestamps and file `mtime`
(`2011-07-07T12:00:00Z`). It is 100% first-party geometric Java code (color ramps, concentric
rings, checkerboards, cutout frames, bitmap `"WL"` thumbnail) and never commits `.zip` or `.png`
files. Four scenes load it through Beta 1.7.3's real `TexturePackList` and `TexturePackCustom`:
`gui-texture-packs`, `pack-terrain-day`, `pack-blocks-closeup`, and `pack-cave-ao` (all 4/4 MATCH).

## Client `options.txt` persistence round-trip

`java -Xmx1g oracles/rendering/RenderOracle.java options-verify` drives the real Beta 1.7.3
`GameSettings` (`kv`) save and load paths across 4 fresh windowless JVMs (`official-save`,
`official-reload`, `mapped-save`, `mapped-reload`):

1. Mutates all **15 persisted options** (`music`, `sound`, `invertYMouse`, `mouseSensitivity`,
   `viewDistance`, `guiScale`, `bobView`, `anaglyph3d`, `advancedOpengl`, `fpsLimit`, `difficulty`,
   `fancyGraphics`, `ao`, `skin`, `lastServer`) and all **10 key bindings** (`key_key.forward`,
   `left`, `back`, `right`, `jump`, `sneak`, `drop`, `inventory`, `chat`, `fog`) via real
   `setOptionFloatValue`, `setOptionValue`, and `setKeyBinding` calls, then calls `saveOptions()`.
2. Launches a fresh JVM per twin that constructs `new GameSettings(mc, dir)` (invoking
   `loadOptions()`), dumps all 25 reloaded values plus `getKeyBinding` and `getOptionDisplayString`
   labels, and re-saves `options.txt` to verify round-trip byte idempotency.
3. Frozen plain-text evidence under `evidence/b1.7.3/vanilla/rendering/`:
   - `client-options.txt` (`sha256=18dd0e4b6f279e8edc458512c4a4cd00a2a4932b41964c869c69ebf22ed8063f`)
   - `client-options.schema` (`client-options-schema 1`, 25 keys in exact write order,
     `sha256=bb5cee5c53f2b7e50c69d58fa218d9831b74706bf808b92d5c75858fc1824fd3`)
   - `client-options.evidence` (reloaded state `sha256=cfe96d79052482c9570e4b791799d9bf6fd59e506adc25976f12a6664222566f`, `roundtrip_idempotent true`, 4/4 MATCH).

## Evidence formats (`render-evidence 1` and `render-evidence 2`) and Vulkan tolerance calibration

Each `evidence/b1.7.3/vanilla/rendering/<scene>.evidence` stores metadata, exact raw framebuffer
`rgba_sha256`, `non_black_pixels`, `channel_mean` (R/G/B/A), 16-bin histograms (`hist_*_16`), and
a `32x18` BT.601 `luma_grid` (576 cells).

A scene with `roi` directives adds one line per region before the `end` line (before any probe
lines), and a sequence adds one per region and frame (`frame=<i>` after the name):

```text
roi <name> [frame=<i>] x=<X> y=<Y> w=<W> h=<H> mean=r:<.4f>,g:<.4f>,b:<.4f> luma=<.4f> luma_sd=<.4f> grid=<GW>x<GH> <cells>
```

`mean` is the region's channel means, `luma` and `luma_sd` the mean and standard deviation of the
per-pixel BT.601 luma (`(77r + 150g + 29b) >> 8`), and `<cells>` the `GW x GH` rounded cell luma
means, cells separated by spaces and rows by `;`. Scenes without `roi` directives are unchanged.

A `blobs` directive adds a line in the same place:

```text
blobs <name> [frame=<i>] x=<X> y=<Y> w=<W> h=<H> min=<MIN> pixels=<P> count=<C> max=<M> luma=<.4f> cx=<.4f> cy=<.4f>
```

`pixels` counts the pixels at luma `MIN` or above, `count` their 8-connected components and `max`
the largest one; `luma` is their mean luma and `cx`, `cy` their centroid in framebuffer pixels
(`-1` with no pixel).

### Animation sequences (`render-evidence 2`)

- Header adds `sequence ticks=<N> step=<S> partials=<...> frames=<F>`, `sequence_sha256` (SHA-256
  over all per-frame `rgba_sha256` lines), and `motion_summary active_pairs=<A>/<P>
  total_changed_pixels=<T> max_frame_changed_pixels=<M> max_cell_abs_delta=<D>`.
- Every captured frame `i` (`0..F-1`) records:
  - `frame <i> tick=<t> partial=<p> rgba_sha256=<hex> non_black_pixels=<n> channel_mean=r:<f>,g:<f>,b:<f>,a:<f>`
  - `hist_r_16`, `hist_g_16`, `hist_b_16`, `hist_a_16`
  - `luma_grid_32x18`: compact 18 semicolon-separated rows of 32 BT.601 cell luminances (`0..255`).
- Every consecutive frame pair `i > 0` (`frame[i] - frame[i-1]`) additionally records a
  **per-frame difference signature**:
  - `delta changed_pixels=<n> mean_abs_rgb_delta=<.4f> max_abs_rgb_delta=<n> mean_abs_luma_delta=<.4f> max_abs_luma_delta=<n>`
  - `delta_luma_grid_32x18`: 18 semicolon-separated rows of 32 signed integers
    (`luma[i][y][x] - luma[i-1][y][x]` in `-255..+255`). Positive cells indicate newly illuminated
    or occupied regions and negative cells indicate vacated or darkened regions, allowing a
    reimplementation to be checked on animation timing, motion speed, and direction under
    perceptual tolerance.

Note: Beta 1.7.3 clears color alpha to `0.0F` (`EntityRenderer.updateFogColor`). `rgba_sha256` and
`hist_a_16` record the authentic GL alpha channel verbatim, while local-only `dump` PNGs under
`.worldline/render/dump/` are written as opaque `TYPE_INT_RGB` images matching desktop swapchain
presentation. Sequence dumps are written per frame under
`.worldline/render/dump/<scene>/f<idx>_t<tick>_p<pct>.png`.

### Deliberate-defect ablations (`RenderOracle.java calibrate`)

`calibrate` builds the twins, runs each deliberate defect on the **mapped twin only**, and compares
the output with the frozen evidence (which both twins produce byte for byte). A defect is a
load-time transform: `launcher/RenderAblation.java` rewrites RetroMCP-named classes as the scene
class loader defines them (`-Dworldline.ablation=NAME`; the light, sky, vignette and smooth
lighting defects live in `launcher/RenderAblationSky.java`), and `GL11` handles the three GL-level
defects (`no-fog`, `no-vignette`, `fog-color`). Game files on disk are never changed.
`RenderLauncher` refuses an ablation for any main class other than `MappedRenderMain` and for
pre-rewritten (Java 8) twins, and a transform that finds none of its sites fails the run.
`calibrate NAME...` reruns only the named runs (`report` runs none) and reports from the saved
outputs under `.worldline/render/calibrate/`; the report goes to `calibration.tsv` there.

Option and ablation pairs (whole-frame metrics). These rows predate the catalog; `vignette-off`
and `fog-off` now run on the mapped twin and give the same values as before on the official one:

| Ablation pair | `MeanMax` (0..255) | `HistL1` (0..1) | `HistEMD` (bins) | `LumaL1` (0..255) | `LumaL2` (0..255) | `LumaMax` (0..255) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `vignette-off (day)` | `0.000` | `0.0000` | `0.0000` | `0.000` | `0.000` | `0` |
| `vignette-off (cave)` | `5.914` | `0.1716` | `0.3619` | `5.856` | `7.944` | `26` |
| `ao-off (cave+slabs)` | `2.157` | `0.0356` | `0.1359` | `3.134` | `4.845` | `27` |
| `fog-off (day)` | `50.042` | `0.5421` | `3.1905` | `46.491` | `66.872` | `146` |
| `fog-off (nether)` | `15.723` | `0.2218` | `1.1555` | `9.953` | `19.843` | `87` |
| `fog-off (underwater)` | `5.413` | `0.5800` | `0.7517` | `4.415` | `9.645` | `46` |
| `fog-off (lava)` | `63.266` | `0.6728` | `3.9931` | `21.632` | `30.477` | `104` |
| `fancy-vs-fast (day)` | `0.616` | `0.0379` | `0.0770` | `1.450` | `3.724` | `22` |
| `fancy-vs-fast (sky)` | `0.541` | `0.0530` | `0.1496` | `2.938` | `8.892` | `95` |
| `fancy-vs-fast (cave)` | `8.335` | `0.2059` | `0.5092` | `8.448` | `10.461` | `31` |
| `anaglyph-on (day)` | `18.531` | `0.6032` | `1.1095` | `3.021` | `7.715` | `65` |
| `texpack-swap (day)` | `8.379` | `0.1097` | `0.5312` | `8.788` | `23.875` | `127` |
| `texpack-swap (blocks)` | `13.521` | `0.2538` | `0.8426` | `18.479` | `23.226` | `71` |
| `rd-normal-vs-tiny` | `47.281` | `0.7661` | `3.0885` | `45.292` | `64.038` | `149` |

Measured against the settled frames (Run loop). In daylight the settled vignette is gone
(`prevVignetteBrightness` reaches 0 at full brightness), so `vignette-off (day)` shows no change and
the cave row is the vignette check. `fancy-vs-fast (day)` is now small: fast graphics draws no grass
side overlay, and the day scene shows no vignette in either mode.

### Calibrated Lazuli (Vulkan) acceptance thresholds

To tolerate sub-LSB GPU rasterization and triangle-edge rounding while catching every ablated
defect above (smallest: `fancy-vs-fast (sky)` and `fancy-vs-fast (day)`), compare a Vulkan frame
against frozen `render-evidence 1` using **all six** gates concurrently:

| Profile | `MeanMax` | `HistL1` | `HistEMD` | `LumaL1` | `LumaL2` | `LumaMax` |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 3D world / entity / block scenes | `<= 0.50` | `<= 0.025` | `<= 0.06` | `<= 1.25` | `<= 2.50` | `<= 12` |
| 2D menu / GUI screens (`world none`) | `<= 0.25` | `<= 0.015` | `<= 0.03` | `<= 0.50` | `<= 1.00` | `<= 4` |

Each of the 13 ablations that changes the frame fails all six 3D thresholds at once, by `1.08x`
to `127x` (missing vignette in the cave by `2.2x–12x`, missing fog by `3.5x–127x`, missing AO by
`1.4x–4.3x`, fast instead of fancy graphics by `1.08x–17x`). `vignette-off (day)` changes nothing
(above). These thresholds are unchanged. For a sequence the same gates apply to every frame.

### Renderer noise floor

Legitimate noise is what another correct renderer changes. `calibrate` measures it with five
mapped-twin runs over thirty-one scenes (the twenty-six criteria scenes, `terrain-day-fancy`,
`opt-cave-ao-on`, `gui-inventory`, `gui-main-menu`, `anim-block-break`):

| Run | Change | Whole-frame result | Worst gate ratio |
| --- | --- | --- | ---: |
| official #1 vs #2, official vs mapped | (`verify`) | byte-identical | `0` |
| `noise-threads-4` | `LP_NUM_THREADS=4` | byte-identical | `0` |
| `noise-vector-128` | `LP_NATIVE_VECTOR_WIDTH=128` (`llvmpipe (LLVM 23.1.5, 128 bits)`) | byte-identical | `0` |
| `noise-no-linear-rast` | `LP_PERF=no_rast_linear` | byte-identical | `0` |
| `noise-subpixel-a` | every projection moved by `+0.30, +0.20` pixels | edge pixels move | `1.38` |
| `noise-subpixel-b` | every projection moved by `-0.25, +0.40` pixels | edge pixels move | `1.78` |

llvmpipe is deterministic across its thread count, vector width and rasterizer paths, so those
runs give a zero floor. The sub-pixel runs (`-Dworldline.noise.jitter=X,Y`, applied by `GL11`
after every projection `glLoadIdentity`, GUI included) move every triangle edge the way another
GPU's rasterization rules and precision do; they set the floor. Outside the glowstone-wall scenes
the worst sub-pixel run stays under every whole-frame gate (gate ratio `0.67`,
`anim-item-spin-bob`, `LumaMax 8`). `feature-vignette-cave` and `feature-vignette-fast` fill the
frame with glowstone at about 1.2 pixels per texel; a sub-pixel offset moves that texture enough to
exceed the 3D `LumaL1` and `LumaL2` gates (gate ratio `1.10` to `1.78`), and `feature-entity-shadow`
reaches `1.02` on `noise-subpixel-b` along the high-contrast spider legs; their region criteria
stay far below threshold (`0.0024` vs `0.04` for `feature-entity-shadow`).

### Visual acceptance criteria

The six whole-frame gates average a small defect away. Each named feature below is a classic port
defect; `calibrate` runs it as a mapped-twin ablation on the scenes that show it. Whole-frame
signal is the worst gate ratio over those scenes (`> 1` rejects; the noise floor is `0.67`). Where
that signal is missed or thin, a region criterion over `roi` lines of a criteria scene catches it.
A criterion's noise is the worst over the five noise runs; it must stay at or under half the
threshold, and the ablation signal must reach twice the threshold (`calibrate` fails otherwise).

| Feature | Ablation (mapped twin) | Scenes | Whole-frame signal | Criterion metric | Threshold | Noise floor | Ablation signal | Detected |
| --- | --- | --- | --- | --- | ---: | ---: | ---: | --- |
| GUI block icon lighting | `gui-item-light-flat`: `GuiContainer.drawScreen` and `GuiIngame.renderGameOverlay` call `disableStandardItemLighting` instead of `enableStandardItemLighting` (one colour on every face) | `gui-inventory`, `gui-chest`, `gui-tooltip-inventory`, `hud-gameplay`, `feature-gui-block-light` | caught `1.75x–3.08x`, by `LumaMax` only | `face-ratio` wool top/left/right | `0.03` | `0.0146` | `0.492` (`16.4x`) | yes |
| GUI block icon lighting | same | `feature-gui-block-light` | (above) | `face-ratio` stone top/left/right | `0.03` | `0.0147` | `0.496` (`16.5x`) | yes |
| World face shading | `face-shade-flat`: multipliers `0.5/0.6/0.8` become `1.0` in both `RenderBlocks` standard-block paths | `terrain-day-fancy`, `terrain-day-fast`, `blocks-showcase`, `block-closeup-slabs-stairs`, `feature-face-light` | caught `2.16x–14.31x` | `face-ratio` cube top/left/right | `0.03` | `0.0012` | `0.380` (`12.7x`) | yes |
| Light curve | `light-linear`: `lightBrightnessTable` made linear between the same end points (`WorldProvider`, `WorldProviderHell`) | `terrain-night`, `opt-cave-ao-on`, `terrain-nether`, `feature-light-ramp` | caught `2.76x–60.6x` | `face-ratio` glowstone ramp `g14`..`g0` | `0.03` | `0` | `0.275` (`9.2x`) | yes |
| Light curve | same | `feature-light-ramp` | (above) | `face-ratio` `g14`, torch ramp `t14`..`t0` | `0.03` | `0` | `0.275` (`9.2x`) | yes |
| Torch light level | `torch-light-15`: `Block` static init gives the torch light value `1.0` (15) instead of `0.9375` (14) | `terrain-night`, `opt-cave-ao-on`, `feature-light-ramp` | unchanged on `terrain-night`, caught `5.74x–14.9x` | `face-ratio` `g14`, torch ramp `t14`..`t0` | `0.03` | `0` | `0.274` (`9.1x`) | yes |
| Darkness at light 0 | `light-floor`: `WorldProvider.generateLightBrightnessTable` floor `0.15` instead of `0.05` | `opt-cave-ao-on`, `hud-vignette-cave`, `feature-light-ramp`, `feature-night-sky` | caught `4.79x–32.7x` | `roi-mean` `g0`, `t0`, dark corner | `2.0` | `0.008` | `22.6` (`11.3x`) | yes |
| Darkness at light 0 | same | `feature-night-sky` | (above) | `roi-mean` wool at sky light 4 | `2.0` | `0.286` | `21.0` (`10.5x`) | yes |
| Night sky light | `night-skylight`: `World.calculateSkylightSubtracted` scales by `8` instead of `11` (sky light 7 at midnight) | `terrain-night`, `opt-ao-night-on`, `feature-night-sky` | caught `1.69x–4.77x` | `roi-mean` wool at sky light 4 | `2.0` | `0.286` | `21.0` (`10.5x`) | yes |
| Night fog and sky | `night-fog`: `WorldProvider.func_4096_a` night floor `0.18, 0.18, 0.21` instead of `0.06, 0.06, 0.09` (day colour kept) | `terrain-night`, `feature-night-sky` | caught `19.6x–21.2x` | `roi-mean` horizon | `2.0` | `0.013` | `16.8` (`8.4x`) | yes |
| Star count | `star-count`: `RenderGlobal.renderStars` tries 750 stars instead of 1500 | `feature-night-sky`, `feature-moon` | missed (`0.25x–0.33x`) | `blob-count` stars (34 at luma 32) | `0.15` | `0.029` | `0.560` (`3.7x`) | yes (criterion) |
| Star size | `star-size`: star half-size `0.5 + 0.5 r` instead of `0.25 + 0.25 r` | same | missed (`0.83x–0.99x`) | `blob-size` stars | `0.15` | `0.027` | `1.323` (`8.8x`) | yes (criterion) |
| Star brightness | `star-bright`: `World.getStarBrightness` peaks at `1.0` instead of `0.5` | same | missed (`0.83x–0.96x`) | `blob-luma` stars | `8` | `0.021` | `187.1` (`23.4x`) | yes (criterion) |
| No stars by day | `stars-by-day`: `World.getStarBrightness` returns `0.5` at every time | `terrain-day-fancy`, `opt-sky-clouds-fancy`, `feature-sun` | missed (`0.17x–0.30x`) | `blob-count` clear day sky (0 at luma 200) | `0.15` | `0` | `2.944` (`19.6x`) | yes (criterion) |
| Sun size | `sun-size`: `RenderGlobal.renderSky` sun half-size `40` instead of `30` | `feature-sun` | caught `2.30x` | `blob-pixels` sun core (2652 pixels at luma 250) | `0.15` | `0` | `0.549` (`3.7x`) | yes |
| Moon size | `moon-size`: moon half-size `30` instead of `20` | `feature-moon` | caught `8.50x` | `blob-pixels` moon (1156 pixels at luma 80) | `0.15` | `0` | `0.855` (`5.7x`) | yes |
| Sun and moon position | `celestial-linear`: `WorldProvider.calculateCelestialAngle` returns the time fraction without its cosine easing | `terrain-night`, `feature-sky-sunset`, `feature-sun`, `feature-moon` | caught `6.25x–172x` | `blob-centroid` sun | `3` | `0.707` | `72.4` (`24.1x`) | yes |
| Sun and moon position | same | `feature-moon` | (above) | `blob-centroid` moon | `3` | `0` | `33.0` (`11.0x`) | yes |
| Smooth lighting follows the option | `ao-inverted`: `Minecraft.isAmbientOcclusionEnabled` returns the opposite | `opt-cave-ao-on`, `opt-cave-ao-off`, `noise-block-edges-seams`, `feature-ao-on`, `feature-ao-off`, `feature-ao-fast` | caught `4.31x–9.14x` | `face-ratio` open floor, beside each wall, inner corner (on) | `0.03` | `0.0058` | `0.535` (`17.8x`) | yes |
| Smooth lighting follows the option | same | `feature-ao-off` | (above) | `face-ratio` the same regions (off) | `0.03` | `0.0041` | `0.308` (`10.3x`) | yes |
| Smooth lighting follows the option | same | `feature-ao-fast` | (above) | `face-ratio` the same regions (fast, on) | `0.03` | `0.0058` | `0.535` (`17.8x`) | yes |
| Smooth lighting weights | `ao-face-weight`: each vertex average `(a + b + c + face) / 4` of `renderStandardBlockWithAmbientOcclusion` becomes `(a + b + c + 2 face) / 5` (24 sites) | `opt-cave-ao-on`, `noise-block-edges-seams`, `feature-ao-on` | missed in the cave (`0.80x`), caught `1.81x–1.83x` | `face-ratio` the same regions (on) | `0.03` | `0.0058` | `0.106` (`3.5x`) | yes (criterion) |
| Fog present | `no-fog` (`GL11`) | `terrain-day-fancy`, `terrain-nether`, `terrain-underwater`, `opt-lava-fog` | caught `23.2x–127x` | whole-frame | | `0.67` | | yes |
| Fog start | `fog-start`: `GL_FOG_START` at `0.5` instead of `0.25` of the far plane | `terrain-day-fancy`, `noise-grazing-flat`, `terrain-nether` | caught `10.9x–19.7x`; Nether unchanged (it uses its own fog distances) | whole-frame | | `0.67` | | yes |
| Fog colour | `fog-color` (`GL11`): `GL_FOG_COLOR` 15% darker than the clear colour | `terrain-day-fancy`, `noise-grazing-flat`, `terrain-nether` | caught `1.75x–36.1x` | whole-frame | | `0.67` | | yes |
| Sky colour by biome | `sky-temperature`: `getSkyColorByTemp` gets temperature `0` | `terrain-day-fancy`, `opt-sky-clouds-fancy`, `noise-water-horizon`, `feature-sky-sunset` | missed on 3 of 4 (`0.79x–2.53x`) | `roi-mean` sky band | `0.5` | `0.019` | `1.330` (`2.7x`) | yes (criterion) |
| Sunrise and sunset colours | `sunrise-off`: `calcSunriseSunsetColors` returns `null` | `terrain-day-fancy`, `opt-sky-clouds-fancy`, `feature-sky-sunset` | missed on the two day scenes (no glow), caught `3.47x` at sunset | `roi-mean` glow | `2.0` | `0.320` | `45.8` (`22.9x`) | yes |
| Water and ice blend pass | `water-ice-pass0`: `BlockFluid` and `BlockIce` `getRenderBlockPass` return `0` | `noise-water-horizon`, `block-closeup-fluids-fire-portal`, `noise-glass-sky`, `terrain-underwater` | caught `1.57x–80.7x`; missed under water (`0.11x`) | whole-frame | | `0.67` | | yes |
| Fancy leaves | `leaves-fast`: `BlockLeaves.setGraphicsLevel(false)` under fancy graphics | `terrain-day-fancy`, `opt-sky-clouds-fancy` | caught `2.50x–3.17x` | whole-frame | | `0.67` | | yes |
| Cloud height | `cloud-height`: `getCloudHeight` `128` instead of `108` | `opt-sky-clouds-fancy`, `opt-sky-clouds-fast` | caught `4.92x–6.33x` | whole-frame | | `0.67` | | yes |
| Cloud drift speed | `cloud-speed`: cloud offset `0.06` instead of `0.03` per tick (after the 200 settle ticks) | `opt-sky-clouds-fancy`, `opt-sky-clouds-fast` | caught `1.75x–8.42x` | whole-frame | | `0.67` | | yes |
| Dropped item spin speed | `item-spin`: `RenderItem.doRenderItem` spins at `age / 10` instead of `age / 20` | `entities-objects`, `anim-sheep-walk-shear`, `anim-item-spin-bob` | missed on both old scenes (`0x`, `0.42x`), `2.33x` on the new sequence | `roi-motion` diamond and log | `4.6` | `2.264` | `10.17` (`2.2x`) | yes (criterion) |
| Dropped item bob speed | `item-bob`: bob at `sin(age / 5)` instead of `sin(age / 10)` | same | missed on both old scenes, `8.17x` on the new sequence | `roi-motion` diamond and log | `4.6` | `2.264` | `12.65` (`2.8x`) | yes |
| Hotbar selection position | `hotbar-offset`: the `- 1` of `w / 2 - 91 - 1 + 20 * slot` dropped (2 pixels right) | `hud-gameplay`, `hud-overlays`, `terrain-day-fancy`, `feature-hotbar-select` | missed everywhere (`0.33x–0.58x`) | `roi-dssim` frame | `0.10` | `0.0486` | `0.326` (`3.3x`) | yes (criterion) |
| Font shadow | `font-shadow-off`: `drawStringWithShadow` skips its shadow `renderString` | `gui-main-menu`, `gui-options`, `hud-overlays`, `feature-hotbar-select` | caught `1.25x–2.25x`; missed on the chat line (`0.67x`) | `roi-profile` chat line | `8` | `0` | `43` (`5.4x`) | yes |
| Vignette | `no-vignette` (`GL11`) | `terrain-day-fancy`, `opt-cave-ao-on`, `feature-vignette-day`, `feature-vignette-cave` | caught `11.8x–39.6x` in the dark (no vignette at full daylight) | `face-ratio` centre, three left-edge regions (dark) | `0.05` | `0.0123` | `0.574` (`11.5x`) | yes |
| Vignette follows light | `vignette-inverted`: `GuiIngame.renderVignette` takes `1 - brightness` of its argument first (full vignette in daylight, almost none in the dark) | `hud-vignette-day`, `hud-vignette-cave`, `feature-vignette-day`, `feature-vignette-cave` | caught `5.28x–71.5x` | `face-ratio` the same regions (dark) | `0.05` | `0.0123` | `0.545` (`10.9x`) | yes |
| Vignette follows light | same | `feature-vignette-day` | (above) | `face-ratio` the same regions (day) | `0.05` | `0.0125` | `0.593` (`11.9x`) | yes |
| No vignette when fast | `vignette-fast`: the `Minecraft.isFancyGraphicsEnabled` check of `GuiIngame.renderGameOverlay` reads true (the run loop does not settle a fast vignette, so it shows near `1.0`) | `terrain-day-fast`, `opt-cave-fast`, `feature-vignette-fast` | caught `16.7x–74.4x` | `face-ratio` the same regions (fast, dark) | `0.05` | `0.0249` | `0.604` (`12.1x`) | yes |
| Damage tint | `hurt-tint-off`: the `RenderLiving` red overlay alpha `0.4` becomes `0` | `entity-hurt-effects`, `anim-entity-hurt`, `feature-entity-hurt` | caught `3.11x–14.73x` | `roi-mean` `body` | `4.0` | `1.4561` | `63.6003` (`15.9x`) | yes |
| Block-break crack order | `crack-reverse`: crack texture `240 + (9 - stage)` | `anim-block-break`, `feature-block-crack` | caught `1.72x–4.55x` | `roi-mean` `crack` | `5.0` | `0.2285` | `21.2335` (`4.2x`) | yes |
| Player armor pass | `armor-off`: `RenderPlayer.setArmorModel` returns `false` | `feature-entity-armor` | caught `7.00x` | `roi-mean` `torso` | `4.0` | `0.8396` | `70.5004` (`17.6x`) | yes |
| Held map canvas | `map-canvas-off`: drops `MapItemRenderer.func_28157_a` call in `ItemRenderer.renderItemInFirstPerson` | `feature-held-map` | caught `12.61x` | `roi-mean` `canvas` | `4.0` | `0.2685` | `20.2970` (`5.1x`) | yes |
| Anaglyph colour mask | `anaglyph-mask-off`: every `glColorMask` in `EntityRenderer.renderWorld` forced to `(true,true,true,true)` | `feature-anaglyph-mask` | caught `15.72x` | `roi-mean` `edge-l`, `edge-r` | `4.0` | `0.9334` | `105.3093` (`26.3x`) | yes |
| Entity ground shadow | `entity-shadow-off`: `this.shadowSize` forced to `0.0F` in `Render.doRenderShadowAndFire` | `feature-entity-shadow` | caught `6.92x` | `face-ratio` `floor`, `shadow` | `0.04` | `0.0024` | `0.3669` (`9.2x`) | yes |
| Biome grass tint | `biome-tint-off`: `BlockGrass.colorMultiplier` returns `0xFFFFFF` | `feature-biome-tint` | caught `180.35x` | `roi-mean` `grass` | `4.0` | `0.3055` | `95.0022` (`23.8x`) | yes |
| Redstone wire tint | `redstone-tint-off`: divides wire power by `10000.0F` instead of `15.0F` in `RenderBlocks.renderBlockRedstoneWire` | `feature-redstone-tint` | caught `30.52x` | `roi-mean` `wire` | `3.0` | `0.1367` | `12.4134` (`4.1x`) | yes |
| Stair block orientation | `stair-orient-flat`: `getBlockMetadata` forced to `0` in `RenderBlocks.renderBlockStairs` | `feature-block-orient` | caught `7.25x` | `roi-mean` `left`, `right` | `5.0` | `1.0132` | `92.7224` (`18.5x`) | yes |
| GUI tooltip backdrop | `gui-tooltip-bg-off`: replaces `0xC0000000` gradient backdrop with `0x00000000` in `GuiContainer.drawScreen` | `feature-gui-tooltip` | caught `4.92x` | `roi-mean` `tooltip` | `3.0` | `0.0000` | `76.1100` (`25.4x`) | yes |
| Particle vertex tint | `particle-tint-white`: forces `EntityReddustFX` RGB to `(1, 1, 1)` | `feature-particle-tint` | caught `23.88x` | `roi-mean` `dust` | `4.0` | `0.6462` | `165.8315` (`41.5x`) | yes |

Region metrics (`runner/RenderRegionMetrics.java`), each the worst over the listed regions and the
frames of a sequence:

- `face-ratio`: luma of each later region divided by the first region's luma (top face), largest
  absolute ratio difference. Beta's GUI wool icon reads `0.736` (left) and `0.495` (right), the
  world cube `0.783` and `0.600`; with the defects both become `1.0`.
- `roi-mean`: largest absolute R, G or B mean difference (`0..255`).
- `roi-profile`: largest absolute luma difference of one grid cell (`0..255`).
- `roi-dssim`: `1 -` mean SSIM over every 3x3 window of the cell grid (`C1 = (0.01 * 255)^2`,
  `C2 = (0.03 * 255)^2`).
- `roi-motion`: mean absolute difference between the two cell-wise frame-to-frame luma deltas,
  worst frame pair. A constant offset cancels; a different speed does not.
- `blob-pixels`, `blob-count`, `blob-size`: `|ln|` of the ratio of the bright-pixel counts, the
  component counts or the mean component sizes (`(pixels + 1) / (count + 1)`), each count plus
  one; a factor of two reads `0.69`.
- `blob-luma`: absolute difference of the bright pixels' mean luma (`0..255`).
- `blob-centroid`: distance between the bright-pixel centroids (pixels).

Region placement keeps the noise floor low. Floor cells seen straight down at a whole number of
pixels per block show the same texels in every cell, so a sub-pixel offset moves each region the
same way and the ratios between them do not change: the light ramp reads `0` noise. The glowstone
top face (`g15`) is frozen but in no criterion: its texture against the wool reference moves the
ratio by `0.032` under the sub-pixel runs, over half of `0.03`, and no defect here changes level
15 itself (the torch criterion separates 14 from 15). The vignette regions are `96x96` on the left
edge (the toast and the arm cover the right corners) with threshold `0.05`: the glowstone and wool
walls carry `0.012` to `0.025` of texture noise, and the defects move the ratio by `0.54` to `0.60`.

The six whole-frame gates miss four defects entirely (hotbar position, item spin, item bob, and the
biome sky colour outside sky-filled frames) and catch three only near the noise floor (GUI block
lighting by `LumaMax` alone, `1.75x` on `gui-chest`; font shadow `1.25x` on the HUD; crack order
`1.72x`). The region criteria catch each with a gap of `2.2x` to `16.5x` over the threshold while
the noise floor stays at or under half of it. The sky criterion is the weakest real defect
(`2.7x`): Beta's sky changes little with temperature. Eleven additional Vulkan-port region criteria
(`RenderAblationVulkan` + `RenderFeaturesVulkan`) now also gate block-break crack order, damage
tint, player armor, held map canvas, anaglyph colour masking, entity ground shadow, biome grass
tint, redstone wire tint, stair orientation, GUI tooltip backdrop, and particle vertex tint with
`4.1x` to `41.5x` signal gaps over threshold.
The gates also miss every star defect (`0.17x–0.99x`) and the smooth-lighting weights in the
cave (`0.80x`); the blob and floor criteria catch them with gaps of `3.5x` to `23.4x`.
`feature-ao-fast` renders the same frame as `feature-ao-on`: smooth lighting is its own option.

## JaCoCo 0.8.12 render & GUI coverage (before vs after)

Measured on the mapped client twin via `java -Xmx1g oracles/rendering/RenderOracle.java coverage`
across all **<!-- worldline:value render.b173.classes -->143<!-- /worldline:value --> Beta 1.7.3 client render, entity-renderer, tile-renderer, model, texture, GUI
screen, HUD/widget, and settings classes** (rewritten bytecode dumped via `-Drender.dump` so every
class ID matches without mismatch):

| Category | Classes | Lines BEFORE (19 scenes) | Lines AFTER (67 scenes + options) | Branches BEFORE | Branches AFTER |
| --- | ---: | ---: | ---: | ---: | ---: |
| `core-render` | 25 | `3767/5947` (`63.3%`) | `4278/5947` (`71.9%`) | `1255/2300` (`54.6%`) | `1477/2300` (`64.2%`) |
| `entity-render` | 27 | `783/1382` (`56.7%`) | `995/1382` (`72.0%`) | `161/342` (`47.1%`) | `227/342` (`66.4%`) |
| `tile-render` | 5 | `150/157` (`95.5%`) | `152/157` (`96.8%`) | `34/52` (`65.4%`) | `37/52` (`71.2%`) |
| `models` | 23 | `814/865` (`94.1%`) | `829/865` (`95.8%`) | `78/110` (`70.9%`) | `82/110` (`74.5%`) |
| `textures` | 13 | `423/600` (`70.5%`) | `542/600` (`90.3%`) | `175/236` (`74.2%`) | `203/236` (`86.0%`) |
| `gui-screens` | 30 | `307/1471` (`20.9%`) | `897/1471` (`61.0%`) | `32/520` (`6.2%`) | `128/520` (`24.6%`) |
| `hud-widgets` | 16 | `237/1062` (`22.3%`) | `713/1062` (`67.1%`) | `54/464` (`11.6%`) | `176/464` (`37.9%`) |
| `settings` | 4 | `96/230` (`41.7%`) | `206/230` (`89.6%`) | `19/126` (`15.1%`) | `108/126` (`85.7%`) |
| **TOTAL** | **143** | **`6577/11714` (`56.1%`)** | **`8612/11714` (`73.5%`)** | **`1808/4150` (`43.6%`)** | **`2438/4150` (`58.7%`)** |

### Census tail sequences (172 vs 187 scenes)

The same command over the 172 scenes before the census tail sequences and over all 187:

| Category | Lines 172 | Lines 187 | Branches 172 | Branches 187 |
| --- | ---: | ---: | ---: | ---: |
| `core-render` | `4618/5947` (`77.7%`) | `4794/5947` (`80.6%`) | `1595/2300` (`69.3%`) | `1644/2300` (`71.5%`) |
| `entity-render` | `1114/1382` (`80.6%`) | `1233/1382` (`89.2%`) | `252/342` (`73.7%`) | `276/342` (`80.7%`) |
| `tile-render` | `152/157` (`96.8%`) | `154/157` (`98.1%`) | `37/52` (`71.2%`) | `42/52` (`80.8%`) |
| `models` | `831/865` (`96.1%`) | `843/865` (`97.5%`) | `84/110` (`76.4%`) | `92/110` (`83.6%`) |
| `textures` | `553/600` (`92.2%`) | `553/600` (`92.2%`) | `209/236` (`88.6%`) | `209/236` (`88.6%`) |
| `gui-screens` | `1224/1471` (`83.2%`) | `1264/1471` (`85.9%`) | `297/520` (`57.1%`) | `332/520` (`63.8%`) |
| `hud-widgets` | `868/1062` (`81.7%`) | `922/1062` (`86.8%`) | `258/464` (`55.6%`) | `309/464` (`66.6%`) |
| `settings` | `212/230` (`92.2%`) | `212/230` (`92.2%`) | `119/126` (`94.4%`) | `119/126` (`94.4%`) |
| **TOTAL** | **`9572/11714` (`81.7%`)** | **`9975/11714` (`85.2%`)** | **`2851/4150` (`68.7%`)** | **`3023/4150` (`72.8%`)** |

`RenderPlayer` branches go from `48/88` to `66/88`, `RenderLiving` lines from `95/139` to
`133/139`, and `EntityRenderer` branches from `198/276` to `207/276`.

### Official-client JaCoCo coverage (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> scenes + `unreachable.tsv`)

Measured on the untouched official `minecraft-b1.7.3-client.jar` via
`RenderOracle.java coverage-official` (`WORLDLINE_RENDER_COVERAGE=append` across all **<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value -->**
verified frozen scenes + options round-trip: <!-- worldline:value cov.b173.render.all.exec_classes -->498<!-- /worldline:value -->/<!-- worldline:value cov.b173.render.all.classes -->717<!-- /worldline:value --> classes, <!-- worldline:value cov.b173.render.all.raw_methods_pct -->2,823 / 5,518 (51.2%)<!-- /worldline:value --> methods,
<!-- worldline:value cov.b173.render.all.raw_instr_pct -->150,482 / 255,072 (59.0%)<!-- /worldline:value --> instructions), filtered to the **<!-- worldline:value render.b173.classes -->143<!-- /worldline:value --> render & GUI classes** and
subtracting the **<!-- worldline:value cov.b173.render.dead_b -->154<!-- /worldline:value -->** mechanically proven dead client branches in
`census/unreachable/unreachable.tsv`:

| Category | Classes | Raw branches (192) | Raw branches (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value -->) | Ledger dead | Reachable branches (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value -->) | Instructions (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value -->) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `core-render` | <!-- worldline:value cov.b173.render.cat.core-render.classes -->25<!-- /worldline:value --> | `1644/2302` (`71.4%`) | <!-- worldline:value cov.b173.render.cat.core-render.raw_branches_pct -->1,904 / 2,302 (82.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.dead_b -->112<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.reach_branches_pct -->1,904 / 2,190 (86.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.raw_instr_pct -->37,864 / 40,605 (93.2%)<!-- /worldline:value --> |
| `entity-render` | <!-- worldline:value cov.b173.render.cat.entity-render.classes -->27<!-- /worldline:value --> | `276/342` (`80.7%`) | <!-- worldline:value cov.b173.render.cat.entity-render.raw_branches_pct -->311 / 342 (90.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.dead_b -->2<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.reach_branches_pct -->311 / 340 (91.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.raw_instr_pct -->6,853 / 7,336 (93.4%)<!-- /worldline:value --> |
| `tile-render` | <!-- worldline:value cov.b173.render.cat.tile-render.classes -->5<!-- /worldline:value --> | `42/52` (`80.8%`) | <!-- worldline:value cov.b173.render.cat.tile-render.raw_branches_pct -->45 / 52 (86.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.reach_branches_pct -->45 / 52 (86.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.raw_instr_pct -->791 / 795 (99.5%)<!-- /worldline:value --> |
| `models` | <!-- worldline:value cov.b173.render.cat.models.classes -->23<!-- /worldline:value --> | `92/110` (`83.6%`) | <!-- worldline:value cov.b173.render.cat.models.raw_branches_pct -->92 / 110 (83.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.dead_b -->5<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.reach_branches_pct -->92 / 105 (87.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.raw_instr_pct -->6,051 / 6,131 (98.7%)<!-- /worldline:value --> |
| `textures` | <!-- worldline:value cov.b173.render.cat.textures.classes -->13<!-- /worldline:value --> | `209/236` (`88.6%`) | <!-- worldline:value cov.b173.render.cat.textures.raw_branches_pct -->212 / 236 (89.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.dead_b -->3<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.reach_branches_pct -->212 / 233 (91.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.raw_instr_pct -->3,628 / 3,697 (98.1%)<!-- /worldline:value --> |
| `gui-screens` | <!-- worldline:value cov.b173.render.cat.gui-screens.classes -->30<!-- /worldline:value --> | `332/520` (`63.8%`) | <!-- worldline:value cov.b173.render.cat.gui-screens.raw_branches_pct -->395 / 520 (76.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.dead_b -->17<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.reach_branches_pct -->395 / 503 (78.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.raw_instr_pct -->7,629 / 8,318 (91.7%)<!-- /worldline:value --> |
| `hud-widgets` | <!-- worldline:value cov.b173.render.cat.hud-widgets.classes -->16<!-- /worldline:value --> | `309/464` (`66.6%`) | <!-- worldline:value cov.b173.render.cat.hud-widgets.raw_branches_pct -->380 / 464 (81.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.dead_b -->15<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.reach_branches_pct -->380 / 449 (84.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.raw_instr_pct -->5,738 / 6,230 (92.1%)<!-- /worldline:value --> |
| `settings` | <!-- worldline:value cov.b173.render.cat.settings.classes -->4<!-- /worldline:value --> | `119/126` (`94.4%`) | <!-- worldline:value cov.b173.render.cat.settings.raw_branches_pct -->119 / 126 (94.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.reach_branches_pct -->119 / 126 (94.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.raw_instr_pct -->1,432 / 1,664 (86.1%)<!-- /worldline:value --> |
| **TOTAL** | **<!-- worldline:value render.b173.classes -->143<!-- /worldline:value -->** | **`3023/4152` (`72.8%`)** | **<!-- worldline:value cov.b173.render.raw_branches_pct -->3,458 / 4,152 (83.3%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.dead_b -->154<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.reach_branches_pct -->3,458 / 3,998 (86.5%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.raw_instr_pct -->69,986 / 74,776 (93.6%)<!-- /worldline:value -->** |

Baseline reachable render branch coverage at 192 scenes was `3023/4052` (`74.6%`); the added
scenes lift it by `+435` branches (`+10.7` points) to **<!-- worldline:value cov.b173.render.reach_branches_pct -->3,458 / 3,998 (86.5%)<!-- /worldline:value -->**, with
`RenderBlocks` at `874/997` (`87.7%`), `RenderPlayer` at `83/88` (`94.3%`), `ItemRenderer` at
`66/72` (`91.7%`), `EffectRenderer` at `48/52` (`92.3%`), and `GuiSlotStats` at `63/68` (`92.6%`).

### Key class breakdown (19 -> 67 scenes, mapped)

| Class | Lines BEFORE | Lines AFTER | Branches BEFORE | Branches AFTER |
| --- | ---: | ---: | ---: | ---: |
| `EntityRenderer` | `436/647` (`67.4%`) | `525/647` (`81.1%`) | `130/276` (`47.1%`) | `175/276` (`63.4%`) |
| `RenderGlobal` | `587/954` (`61.5%`) | `763/954` (`80.0%`) | `230/441` (`52.2%`) | `301/441` (`68.3%`) |
| `RenderBlocks` | `1697/2597` (`65.3%`) | `1819/2597` (`70.0%`) | `592/995` (`59.5%`) | `657/995` (`66.0%`) |
| `ItemRenderer` | `185/357` (`51.8%`) | `249/357` (`69.7%`) | `41/72` (`56.9%`) | `48/72` (`66.7%`) |
| `RenderItem` | `149/162` (`92.0%`) | `149/162` (`92.0%`) | `32/48` (`66.7%`) | `33/48` (`68.8%`) |
| `RenderPlayer` | `76/192` (`39.6%`) | `80/192` (`41.7%`) | `43/88` (`48.9%`) | `43/88` (`48.9%`) |
| `RenderLiving` | `62/139` (`44.6%`) | `93/139` (`66.9%`) | `14/40` (`35.0%`) | `32/40` (`80.0%`) |
| `RenderEngine` | `126/337` (`37.4%`) | `141/337` (`41.8%`) | `38/126` (`30.2%`) | `43/126` (`34.1%`) |
| `GuiIngame` | `128/279` (`45.9%`) | `227/279` (`81.4%`) | `45/106` (`42.5%`) | `67/106` (`63.2%`) |
| `GuiScreen` | `37/85` (`43.5%`) | `37/85` (`43.5%`) | `4/30` (`13.3%`) | `4/30` (`13.3%`) |
| `GuiContainer` | `53/110` (`48.2%`) | `68/110` (`61.8%`) | `10/66` (`15.2%`) | `21/66` (`31.8%`) |
| `GameSettings` | `57/178` (`32.0%`) | `167/178` (`93.8%`) | `19/122` (`15.6%`) | `108/122` (`88.5%`) |
| `TexturePackList` | `27/56` (`48.2%`) | `41/56` (`73.2%`) | `6/22` (`27.3%`) | `14/22` (`63.6%`) |
| `TexturePackCustom` | `0/59` (`0.0%`) | `40/59` (`67.8%`) | `0/14` (`0.0%`) | `7/14` (`50.0%`) |

## Scene suite and frozen digests (67 scenes)

Every scene was refrozen with the settled run loop (Run loop) and matches 4/4 across twins.

| Scene | Category | Non-black px | Frozen `rgba_sha256` |
| --- | --- | ---: | --- |
| `terrain-day-fancy` | Terrain (baseline) | `406208` | `9244e8819611e9dac0486f618bdfeaa840dda8c73716b7d2f1d4c88318c05108` |
| `terrain-day-fast` | Terrain (baseline) | `406208` | `f1c1d2c4597d6ce1d2a6c268b69091e6744fbcae8e0b4c02c013c9fcd8dd7936` |
| `terrain-night` | Terrain (baseline) | `406208` | `5368e112797fc20e2f14448826b00307637428f64bbb7b17b1ac279528286dd0` |
| `terrain-rain` | Terrain (baseline) | `406208` | `cf93e5737ec76233440917e12d77949c2b2d13b34f9c421f1bf9f1454bfb7e33` |
| `terrain-underwater` | Terrain (baseline) | `405720` | `7e2a6441a0ba0d9accec425edf703ee69312bc56c6b9068813d12782a36e4730` |
| `terrain-nether` | Terrain (baseline) | `406208` | `22e57e0fe2ea05af01f070c563d410f342c51c675cae90bfa7087f579e7626bb` |
| `blocks-showcase` | Blocks (baseline) | `407857` | `79c4935844b6ef19015c22d95df241f929eda5d0a1aeb8d6112b363021bdc11f` |
| `entities-passive` | Entities (baseline) | `408345` | `f92ea0f9964dfe6b4c0ef070c9ab575da20e6a05ad21b35e71b7c49075251211` |
| `entities-hostile` | Entities (baseline) | `408303` | `ed7d6e101a3f99adb3499aa552789af813e1ca54ba12a83cf613261c871ec86d` |
| `entities-objects` | Entities (baseline) | `408400` | `61a12c55f2a2af82ca41d94c377c253a243c017994bb8a7b34bfd26ba9af2e50` |
| `hud-gameplay` | HUD (baseline) | `404656` | `7707ffa8970aa925b364cd721c963c6614dc46183153bab40337d9d2fe8023ff` |
| `gui-main-menu` | GUI (baseline) | `402832` | `ea818198a1cfc1fc5e5e128ce6cd46dbaec6e8b36fb05fa84deaf34b552b19fe` |
| `gui-options` | GUI (baseline) | `397704` | `40d19901aa835d0d669807e076985528423a19b8eac017a788dc190285c4005a` |
| `gui-pause` | GUI (baseline) | `401352` | `d024ed8407dd0bfdef441fe1ab5191cca6c06f931e216e14b4aabd694b480f57` |
| `gui-inventory` | GUI (baseline) | `398780` | `1c16443af731feb342d94d55c9365d7f5ea5a2bea30fbeda780bb1a5bdf4f82b` |
| `gui-crafting` | GUI (baseline) | `405760` | `822436785140faa43ffb3e1411c60447096bac13f6fed98f3cd7d5fdfd21bf9f` |
| `gui-furnace` | GUI (baseline) | `405760` | `1a54837f3eb4b262c6bd55a539c2458fbb0ae568253917592ca96bdab6619f95` |
| `gui-chest` | GUI (baseline) | `405524` | `236f99f24df7f2b4fd3a953dcbedcb2a33b80283de2a1db6e7f287eae54e4a62` |
| `gui-death` | GUI (baseline) | `404952` | `fcfdb6f3798a1f27649f9a5f0f97a5e2984c7848646be0a4040ff676fef7465a` |
| `opt-rd-far` | Options (`renderDistance=0`) | `406208` | `9cde769028c50f923efc3cb5bb7d4d5e03151a87a8ddb7b730399dcf56b56c89` |
| `opt-rd-short` | Options (`renderDistance=2`) | `406208` | `0f53a32c67abfdba10631b73e8934d68007d155e505bce664a81ccb6f28b420d` |
| `opt-rd-tiny` | Options (`renderDistance=3`) | `406208` | `d14a051c8133460409f2edb610a80f80932f1bf36c2e203e50c89d7e7c379739` |
| `opt-anaglyph` | Options (`anaglyph=true`) | `406208` | `e44c3a5d29279ef1b10c1157e06bc9d2e0f6ab72eac2c699daa3baafb62f52d7` |
| `opt-advanced-opengl` | Options (`advancedOpengl=true`, lossless occlusion) | `406208` | `9244e8819611e9dac0486f618bdfeaa840dda8c73716b7d2f1d4c88318c05108` |
| `opt-view-bobbing` | Options (`viewBobbing=true`) | `406208` | `7d1fbd41fad39b41ee59603461bab142e66967d42b7f902c9f326ca26784a0c1` |
| `opt-sky-clouds-fancy` | Options (sky dome + 3D clouds) | `408440` | `9a141bf62ef915c686b6e8de64739f50286d3f9c2c8866db89d001778b017e51` |
| `opt-sky-clouds-fast` | Options (sky dome + 2D clouds) | `408440` | `653c50831a142cf04ed6fe2599d89a098869c9ba629e0d345445b81be0393344` |
| `opt-cave-ao-on` | Options (cave + slabs + low health, fancy + AO on) | `406136` | `a69b1e6ae17f6e4d637aec9a72bf6bfce110d9b0b311d1143c577aabcefb0ec2` |
| `opt-cave-ao-off` | Options (cave + slabs, fancy + AO off) | `406136` | `2c0efba147769ad3f7236abb1f6c708ed46f000b145c64321c499fc1cf03a8cd` |
| `opt-cave-fast` | Options (cave + slabs, fast, no vignette/AO) | `406136` | `f680b289c0fab887293627b6ebe172d486dfeab36c3f28c244ceca42af49c132` |
| `opt-lava-fog` | Options (submerged lava fog + fire overlay) | `406208` | `684587a156a6417168a0e718e39e9336e7a1871edba9fd89c712153724107f9a` |
| `view-first-person-arm` | View (first-person Steve arm) | `406208` | `41729d4acc066f579eca137431770fb91c6805e34299236f49ad6b9da66db27d` |
| `view-first-person-item` | View (first-person 3D held block) | `406208` | `46f35b20010a706b3d44b757c09a5e6a877487e4a14a4cb2668ba1974cff43a7` |
| `view-third-person-f5` | View (F5 third-person armored player) | `405276` | `e1f3eaf725e09770a2c6270dee7f781a0408f76e95a2d91fd03c593454da59da` |
| `entity-closeup-angles` | Entities (front/side/back angles, chicken wings, spider pose) | `408368` | `5d0b56420c109f979eda2726f66e2089a09d6d3727a72835faa344ad7fa7226a` |
| `entity-hurt-effects` | Entities (hurt tilt, `GL_EQUAL` flash, creeper, TNT, lightning, giant) | `408175` | `58591d62f1129184ead6b780c229ea433f19303fc2f54c92325615d0d6489a8f` |
| `block-closeup-slabs-stairs` | Blocks (single/double slabs, stairs, wall torches, fences) | `408440` | `12e4ca37f73d92045d66290f4bfb8304bddd7282d8cc927e143619e41ec3f6bc` |
| `block-closeup-doors-beds-rails` | Blocks (wood/iron doors, beds, curved/sloped/powered rails) | `408440` | `b6daea47fb2f52ab0a61ef3fead817654d3abea15defe9add3f6b9dcda745042` |
| `block-closeup-fluids-fire-portal` | Blocks (flowing water & lava, fire, Nether portal) | `408213` | `fe51a6e9ef74f86771ed3ab6657efd116ac45f838851a0101f7e47ed5593043e` |
| `hud-overlays` | HUD (pumpkin blur, portal overlay, low health, chat, record) | `405236` | `affd8212aff58110aa1edcb4c57cca3ba1cfc94ba38aaf0f438442fab6274854` |
| `hud-achievement-toast` | HUD (`GuiAchievement` toast, `flyPig`, fully shown) | `406160` | `0d73485a382de4aec5264b0bb78964b95031d2f9163e1c1ad06b2bd4ff23fc41` |
| `gui-video-settings` | GUI (`GuiVideoSettings`) | `397424` | `97b8962239aac3fae29255dc1651ffced474829fcf02f8c93fe944feca2819e4` |
| `gui-controls` | GUI (`GuiControls`) | `401136` | `3ca9147c6f62054fcb636d934eaffeef4ac285dcb28bd11d1542049adad9b41b` |
| `gui-texture-packs` | GUI (`GuiTexturePacks` + procedural pack) | `387828` | `6ffb519d9d0a8e840c6bc9106e8c257b66d7d4d830d08fcaac49d12e9834f0f5` |
| `gui-select-world` | GUI (`GuiSelectWorld`) | `404480` | `88459ed90d240c1e81eda47bdff26bf44e5800fd62f6bd63c29381905b2fd3ec` |
| `gui-create-world` | GUI (`GuiCreateWorld`) | `375248` | `f221ef5eb14bc09eed254cf5ff78c769a79f2ea1bd205698445fdd7d278ca9aa` |
| `gui-rename-world` | GUI (`GuiRenameWorld`) | `391704` | `c45159088287da19be4f61ecc607a0a9af4eb9b92507de5cf83d225157a839ad` |
| `gui-delete-world` | GUI (`GuiYesNo`) | `407232` | `297691c6218490b1916dfd891181b45581cb93ca6831be259976da75dacfff6c` |
| `gui-multiplayer` | GUI (`GuiMultiplayer`) | `392640` | `a453e165cc0442a41fae0fd37b8b3135799cb5ea90463ad3fc2826c439b5cd1d` |
| `gui-connecting` | GUI (`GuiConnecting`) | `408176` | `5b52da74fdee4f55c74ab80bea8b31ac90f1c6a4d7bcc3274e5cff8c59e87141` |
| `gui-connect-failed` | GUI (`GuiConnectFailed`) | `408176` | `57b16e0aa4c81d8d21f2f2f142881d49f0275c343d88c80be203c41914b19ba1` |
| `gui-download-terrain` | GUI (`GuiDownloadTerrain`) | `409920` | `6a64226efcb338a76233f2e1dea441cb58ac887738f47c39196c8d800493d877` |
| `gui-conflict-warning` | GUI (`GuiConflictWarning`) | `408176` | `a079fe0316eb8f2f45003553ffdb094bb8b62e61408059a0a84efa5a697b318d` |
| `gui-error-oom` | GUI (`GuiErrorScreen`) | `409920` | `1e998e9ee46ff3a233722209874da446ec8cac9b70e84f2f3266338773feb9ee` |
| `gui-chat` | GUI (`GuiChat`) | `406208` | `1f73dc4214213d2de9042cea060b11ec04c22d6236b5e1821b03eb7414007acb` |
| `gui-sleep` | GUI (`GuiSleepMP`) | `406696` | `7bd8081b584d80e6d20069e208d8bf11cd196bfdea5874451a36863f36f6e0ca` |
| `gui-dispenser` | GUI (`GuiDispenser`) | `405704` | `31e4f4e825f952f0e33c8836392e43f6f2bab806eb4eb148afc155a0bd56d2b3` |
| `gui-edit-sign` | GUI (`GuiEditSign`) | `404859` | `566580da9204bf42622d8183711ba49aeabdbb17bd81e6a228a6b8b2fe49cd63` |
| `gui-achievements` | GUI (`GuiAchievements` + tooltip) | `403368` | `04a091d22476d2e2f58dcfd26ce8c4b50665faa18998afb31afac233c5ab9c57` |
| `gui-stats-general` | GUI (`GuiStats`, General tab) | `402968` | `57ef59ff68a1b04dc4da28c27bb28c0425dbca43e315dc0bd6f0ae21ed0fb75e` |
| `gui-stats-blocks` | GUI (`GuiStats`, Blocks tab) | `404264` | `69c05e6e1b16a49ca881256597c4386fc5f3d59f72b3792ac78908e40bf59d39` |
| `gui-stats-items` | GUI (`GuiStats`, Items tab) | `404264` | `bfbaf0b703c7d92e21f65ca1e12c7f45da0354a8e236b82ed85e4d5c15002d10` |
| `gui-tooltip-inventory` | Tooltip (`GuiInventory` hovering Wooden Planks x64) | `398912` | `316da545ec4ed57bdee43d5f318b5b05855475f965bac198bc1356d0a0300f68` |
| `gui-tooltip-chest` | Tooltip (`GuiChest` hovering Cobblestone x64) | `405636` | `ecd86bae89c4ef1445a5b8829811bb6012b063b98ea5a124c1e0f802847f458c` |
| `gui-tooltip-crafting` | Tooltip (`GuiCrafting` hovering Diamond Pickaxe output) | `405776` | `a47a18fc6cc138db5c119e3e492e2c2429e1a8cdf4c1b48eb17bf5de9c4d0456` |
| `pack-terrain-day` | Texture pack (procedural Overworld day) | `406208` | `eefb95e5306918ec835953a036c5e7b0680c61ce15ae18f16a4b194987373568` |
| `pack-blocks-closeup` | Texture pack (procedural slabs/stairs/fences) | `408440` | `e4227c5b750d276485c423c739aaae4e15f2c5205c5f9a235a41ed6e5738bc55` |
| `pack-cave-ao` | Texture pack (procedural cave + AO + vignette) | `406136` | `5088c9f87ad28e4ed873a8285c0bdf6fce14d7d2b73ded7f00c1ebc894ba802a` |

## Render noise scenes

The vanilla image has pixel noise of its own: texel aliasing (Beta 1.7.3 has no mipmaps), edge
sparkles where adjacent faces meet, seams between coplanar faces, float rounding far from the
origin, and blend and alpha-test edges of water and glass. A reimplementation must reproduce it,
so these scenes freeze it. `noise-precision-*` differ only in x and avoid biome tints: grass,
leaves and the sky colour follow the biome at each x, and Tiny render distance keeps the biome sky
colour out of the fog. x=10000 and x=100000 give the same frame, which differs from x=0 in a few
pixels.

| Scene | Subject | Non-black px | Frozen `rgba_sha256` |
| --- | --- | ---: | --- |
| `noise-grazing-far` | Far natural terrain and water at a 2-degree pitch, Far render distance | `408440` | `543df4900579dc943618957e1488024b3023333b7c0249e090414c24a1123e7b` |
| `noise-grazing-flat` | 144 m of flat grass at a 1-degree pitch up to the fog line | `408440` | `51fffc98f8afa995a51db75af63666635e18037e72294d5fcf92bc048cff075f` |
| `noise-block-edges-sky` | Outer block edges and corners close up against the sky (edge sparkles) | `408440` | `571cb71fb3ee2f6ab4d8332a4e6dab8d9c18b7f05bb970f703bf3fbefa616707` |
| `noise-block-edges-seams` | Checkerboard floor and an inside corner with smooth lighting (face seams) | `408440` | `d565bbff7e9cf942dc40ec5ba577a99ff71827eee81f63c130d5b6294fcb2308` |
| `noise-precision-x0` | One untinted build at x=0, Tiny render distance | `408440` | `eb086aaf216d4601848d49fe497d605b330a5de79b7154a0210a360066326b28` |
| `noise-precision-x10000` | The same build at x=10000 | `408440` | `b33e1da36706ad6fda9d74207b718ab951719faa5372f966f4901cdecf9aa683` |
| `noise-precision-x100000` | The same build at x=100000 | `408440` | `b33e1da36706ad6fda9d74207b718ab951719faa5372f966f4901cdecf9aa683` |
| `noise-water-horizon` | Still water to the horizon against the sky | `408440` | `ed2447430c19399ede4a0d4fc55d77ca2cebafa54822d987d7e5858ca1b2be21` |
| `noise-glass-sky` | Glass blocks and a water tank from below against the sky | `408440` | `b244489d8baf12e590d47c28b603e96bcbb94d2303d9283176cc3edd4591bd89` |

## Visual criteria scenes

Frozen 4/4 for the region criteria of Visual acceptance criteria; each carries `roi` lines.

| Scene | Regions | Non-black px | Frozen digest |
| --- | --- | ---: | --- |
| `feature-gui-block-light` | Inventory with white wool, planks and stone icons: top, left and right face of each | `397902` | `rgba_sha256` `b838a3a4bf64ee5b81a98ade078f44d45bb4150031cd7261c0d719189569396e` |
| `feature-face-light` | 3x3x3 white wool cube, full sky light, fast graphics: top and two side faces | `408440` | `rgba_sha256` `1cfaace5a53a8f2726bb48e623819152c548e8c378009c0f7c12f0a11b8c6969` |
| `feature-hotbar-select` | Hotbar slot 4 selected and a chat line, flat clear colour behind (Tiny render distance) | `406132` | `rgba_sha256` `51a4dc296c562b9e384a49f83e21988da518586b1d73520d7ba020557bdfebcc` |
| `feature-sky-sunset` | Time 12000: sky band and sunset glow | `408440` | `rgba_sha256` `1054e729dd3665222ac8dd2aa070a5b00495204ac3541530372b261c72d4cf4a` |
| `feature-light-ramp` | Closed hall under the flat world at midnight, fast graphics, from above: wool floor beside a glowstone block (levels 14 to 0, `g14`..`g0`), its top face (`g15`), floor beside a floor torch (`t14`..`t0`) and a corner at light 0 | `408440` | `rgba_sha256` `912fcbbb53fa3e9c2afce619d83f095895e4a3fc44207f5564d8f247c2283802` |
| `feature-night-sky` | Midnight over a wool plain, fancy graphics: star blobs (luma 32), fogged horizon, wool at sky light 4 | `408440` | `rgba_sha256` `57151b968600c04115f9ee2f1bd2acf5551f4d17b4bd5a911dc2ea6339fac2ba` |
| `feature-moon` | Time 16000, facing the moon 54.5 degrees up toward -Z: moon blob (luma 80) | `408440` | `rgba_sha256` `db29c7cae01f8f0e0188ee2eec5b700b021508b2b3811a8e8f2d6a40abe458fe` |
| `feature-sun` | Time 2000, facing the sun 42 degrees up toward -Z: sun core blob (luma 250), clear sky with no star (luma 200) | `408440` | `rgba_sha256` `ae5ecaded485c89a8ab509019bf055218d1b08615b13a07d1d83decabbe42e3b` |
| `feature-vignette-day` | Wool wall in full sky light at noon, HUD on: centre and three left-edge regions | `406208` | `rgba_sha256` `70f8743da939745d0c5aee90004a3156b4e4126e43d65c234e2c6c6b952147bf` |
| `feature-vignette-cave` | Glowstone wall 18 blocks ahead in a closed hall, player at light 0, fancy graphics: the same regions | `406208` | `rgba_sha256` `09596f3f8cab0313ff173ba0ceb6b4effa7757cf5972844f4bf67588b873ea38` |
| `feature-vignette-fast` | The same hall with fast graphics (no vignette) | `406208` | `rgba_sha256` `16516972137b7ce9e0c839dd6c51da91cf5f71552116b4d2d5e019fe67fcd8e4` |
| `feature-ao-on` | Wool floor and an L of wool walls at noon from above, smooth lighting on: open floor, the floor beside each wall and the inner corner (same quadrant of each cell) | `408440` | `rgba_sha256` `a7f67ef1f2e2ce135a72d1aa98bf37be4e4b688cda1effad269627430edb03e2` |
| `feature-ao-off` | The same, smooth lighting off | `408440` | `rgba_sha256` `de6f9d6d37d8e3fe5ca7dbb5845cbc3e7a92063987e1ac1ad20fd27cec0b2aa6` |
| `feature-ao-fast` | The same, fast graphics with smooth lighting on (the same frame as `feature-ao-on`) | `408440` | `rgba_sha256` `a7f67ef1f2e2ce135a72d1aa98bf37be4e4b688cda1effad269627430edb03e2` |
| `anim-item-spin-bob` | Dropped log and diamond, `ticks=40 step=2 partials=0.00` (20 frames, `19/19` active pairs, max cell delta `108`) | | `sequence_sha256` `1797d379e4f44d1766a48dffbe15e69bc4b24185e10635c5823920c63a76287a` |
| `feature-block-crack` | Stone wall close-up with block-break crack stage 2 (`break-target`, `crack` ROI) | `408440` | `rgba_sha256` `8bec86b19126adb1e220e885325f3f204139c007ed436bbb287713350871331b` |
| `feature-entity-hurt` | Close-up sheep with active `hurtTime` (`body` ROI) | `408440` | `rgba_sha256` `88cb5e221cba985e03a3bbc9b84fe2048a7bc19f881ceae73a1fd8881c0a60c5` |
| `feature-entity-armor` | Third-person player wearing diamond armor (`torso` ROI) | `408440` | `rgba_sha256` `92da4b2bcc66fcaee66108cf3357ca401e46f271512055e32f92571065e4b719` |
| `feature-held-map` | First-person `map_0` held over water/gold (`ticks=4 step=2 partials=0.00`, 2 frames, `canvas` ROI) | | `sequence_sha256` `ad58122ece74400d2f8f61a8842d56ff8368c15c3596c27ce3d51023db1c6cee` |
| `feature-anaglyph-mask` | High-contrast wool pillar against dark obsidian with `anaglyph=1` (`edge-l`, `edge-r` ROIs) | `408440` | `rgba_sha256` `533dd86f2b30956a5e45ac7b8f67932235ed122b169b099d2251e3cc9fcdafe2` |
| `feature-entity-shadow` | Spider on white wool floor casting circular ground shadow (`floor`, `shadow` ROIs) | `408440` | `rgba_sha256` `6743082fa89c3b349c0c9059fcf78fc29f21ef1d235dfc0cfc422c71fe3247ec` |
| `feature-biome-tint` | Top-down flat grass field (`grass` ROI) | `408440` | `rgba_sha256` `49712137a465abb3a94fdfdfeb77b36365d10348cbe42970ca04bf2515633d05` |
| `feature-redstone-tint` | Top-down powered redstone wire grid fed by a redstone torch on obsidian (`wire` ROI) | `408440` | `rgba_sha256` `c645f1dcdb140a08ac1c93cb2ce18e5080f0312a4eeb95fad4b4921a047cadbd` |
| `feature-block-orient` | Opposite-facing cobblestone stairs (`meta=0` vs `meta=1`, `left`, `right` ROIs) | `408440` | `rgba_sha256` `1313c46a96e25fe36dbd511b893e8a17056e071dee65f4ee9f900c19e97fd19c` |
| `feature-gui-tooltip` | `GuiInventory` hovering planks with translucent tooltip backdrop (`tooltip` ROI) | `397956` | `rgba_sha256` `834a64c6f2644bae8c7a5738ee1033529d1f1cdc18bdabfe8fce98521a124cc4` |
| `feature-particle-tint` | Dense cluster of 25 redstone dust particles over obsidian (`ticks=3 step=1 from=1`, 2 frames, `dust` ROI) | | `sequence_sha256` `32b9f4b85b09f7a9c65a73944a2bd1b2616905e55b57f33212706cc748891e28` |

## Animation sequence suite and frozen digests (16 scenes, 640 frames)

Every sequence advances `ticks=40` consecutive Beta 1.7.3 game ticks and samples every 2 ticks at
`partials=0.00,0.50` (**40 frames per scene**, 39 consecutive frame-delta pairs, 640 sequence frames
total).

| Scene | Frames | Active pairs | Max cell delta | Beta 1.7.3 behavior exercised | Frozen `sequence_sha256` |
| --- | --- | --- | --- | --- | --- |
| `anim-chicken-flap` | `40` | `39/39` | `52` | Airborne `EntityChicken` feather-fall glide (`motionY *= 0.6`), rapid wing flap (`destPos -> 1.0`, `field_752_b`), and landing | `0a5f0352f022d7a04c8731a5214bb0ae84ab82e789074b1aa6c8ff7d527e2d8e` |
| `anim-pig-walk` | `40` | `39/39` | `38` | `EntityPig` quadruped walk cycle (`ModelQuadruped` alternating leg swing via `field_703_S` / `field_704_R`) | `16a2807cedc0d68ad4b4b3e98c0c37dcd0dfbf59583b3b6f37e548a436e8d9ae` |
| `anim-cow-walk` | `40` | `39/39` | `126` | `EntityCow` quadruped walk cycle (`ModelCow` / `ModelQuadruped` leg swing in 3/4 profile) | `fbdd666b1a1181f38c772c95ade36400e931b02fe3f759aef788007f27528a5d` |
| `anim-sheep-walk-shear` | `40` | `39/39` | `71` | Red-fleeced `EntitySheep` walking (`ModelSheep1` wool overlay + `ModelSheep2` body), sheared via `EntitySheep.interact` at tick 18 into bare body + bouncing wool item drops (see Beta 1.7.3 note below) | `de4d10e5746261e7da33b25b30ef235e72b8348c15e4d57d3d80c85e39d9cc9c` |
| `anim-wolf-tamed` | `40` | `39/39` | `22` | Tamed sitting `EntityWolf` (`/mob/wolf_tame.png`, red collar): smooth head tilt (`looksWithInterest` -> `getInterestedAngle`) toward raw porkchop and return on slot switch, plus health-driven tail elevation (`health` 6 -> 13 -> 20 via `setTailRotation`) | `6f32bea8e6f6ae5578f4c90dd5cebcdca996261e715794b81cde35bc52ca3dab` |
| `anim-wolf-angry` | `40` | `39/39` | `53` | Angry `EntityWolf` (`/mob/wolf_angry.png`, red eyes, stiff horizontal tail `0.49 * PI`, `wolfTail.rotateAngleY = 0`) chasing and lunging at a target player | `34e29fa45ea0209584b396d5c25e09e40886be32a9bb639165fe65617ba03464` |
| `anim-creeper-fuse` | `40` | `39/39` | `214` | `EntityCreeper` inside 3-block ignition radius (`creeperState = 1`, `timeSinceIgnited` 0..29): body swell (`RenderCreeper.updateCreeperScale`), alternating white `GL_EQUAL` fuse flash (`updateCreeperColorMultiplier`), and tick-30 explosion crater + smoke cloud | `1b5641484cd809998da0b5d02fd8bdfc745076c1d40f1cdeda8af4794f9b77b9` |
| `anim-spider-climb` | `40` | `39/39` | `44` | Nighttime `EntitySpider` running into and climbing a vertical sandstone wall (`isOnLadder() == isCollidedHorizontally`, `motionY = 0.2`) with leg skittering and glowing eye pass | `67759339780721bc2ef43ba52e998834d07e0c710867dd1c852abe49449a54de` |
| `anim-skeleton-walk` | `40` | `39/39` | `19` | `EntitySkeleton` holding its bow walking under a shaded colonnade (prevents daylight burning): `ModelSkeleton` / `ModelZombie` outstretched arms bobbing + alternating leg stride | `aafa252fa710418dfdd4ac5e3f0c243d0c51397d8c91f78ec07ee3bf21394b66` |
| `anim-zombie-walk` | `40` | `39/39` | `28` | `EntityZombie` walking under a shaded colonnade: `ModelZombie` raised-arm idle wave + alternating leg walk cycle | `f9aa1702c9b0c57563ed1c33eba538c2f55cdb7b22582ae41795350893b817ee` |
| `anim-ghast-attack` | `40` | `39/39` | `127` | `EntityGhast` waving all 9 tentacles (`ModelGhast`), switching to open red attack face (`dataWatcher 16 == 1` when `attackCounter > 10`, `/mob/ghast_fire.png`) with `RenderGhast` inflation stretch, firing a live `EntityFireball` at tick 20, and returning to neutral face | `8b8aec11785fa216318ff581835c5b2bd1755ec4e5c47f23cdd8e83e88740df5` |
| `anim-slime-hop` | `40` | `39/39` | `68` | Size-3 `EntitySlime` hopping (`RenderSlime.scaleSlime`), stretching on takeoff (`field_768_a = 1.0`), squishing flat on landing (`field_768_a = -0.5`), and spawning slime landing particles | `87e704494ff1e4370148ece24d71feee8bc65b3b9812fdbbfef47a8077674325` |
| `anim-squid-swim` | `40` | `39/39` | `41` | Submerged `EntitySquid` swimming inside a lit underwater basin: full tentacle splay/close cycle (`field_21085_g` / `field_21083_i`) plus body pitch and yaw rotation (`RenderSquid`) | `46dbf0e95b8ade4cb55eb1b5d17bfc8c961705eba33739469eec36b27c9420e9` |
| `anim-player-walk-swing` | `40` | `39/39` | `99` | Third-person `EntityOtherPlayerMP` (local `/mob/char.png` holding Diamond Sword) walking via `setPositionAndRotation2` while triggering three 8-tick right-arm sword swings (`swingItem`, `ModelBiped` body twist + arm arc + leg stride) | `8986e26a1d36b95016456b389a8ab84f298bd0a80243f52bad1817b8e8bd04ac` |
| `anim-entity-hurt` | `40` | `39/39` | `125` | `EntityCow` taking non-lethal damage (ticks 4 and 24: `RenderLiving` red `GL_EQUAL` hurt overlay + knockback hop + limb jolt) combined with first-person `EntityRenderer.hurtCameraEffect` tilt (`hurtTime = 10`, `attackedAtYaw = 45.0` at tick 18) | `cc1a60a2ed785aa10fd81a1fdba644a16498eedf43a8bdb85a1cb009af17fab8` |
| `anim-entity-death` | `40` | `39/39` | `98` | `EntityPig` taking lethal damage at tick 4: `RenderLiving` red `GL_EQUAL` overlay + 90-degree death roll-over (`deathTime` 1..20 via `rotateCorpse`), followed at tick 25 by 20 rising `"explode"` death-puff particles and bobbing raw porkchop drops | `6fcd130528869a912853ee2ea54c4927512bbdafa06d75c4c2cd0333564d0e27` |

### Census tail sequences (15 scenes, 473 frames)

Each one closes a `PARTIAL` row of the [subsystem census](subsystem-census.md) (`renderer:RenderPlayer`
stays `PARTIAL`, see Limitations). Every change in them is a vanilla call (Sequence extension
directives) or an existing directive.

| Scene | Frames | Active pairs | Census rows | What is driven | Frozen `sequence_sha256` |
| --- | --- | --- | --- | --- | --- |
| `anim-remote-player-gear` | `40` | `39/39` | `renderer:RenderPlayer` | Five remote players in leather, chain, iron, diamond and gold (all four slots), a pumpkin head, sword, block, bow, apple and rod; swings, the `Packet38` hurt tint, `Packet40` sneaking, gear changes; nameplates of players at 7 m, 40 m (sneaking from tick 20) and 70 m moving to 50 m (`RenderPlayer.renderName` draws within 64 m, 32 m while sneaking) | `96da78689ed08b30cd6f9d9c1939ff3230153fd6302755640cb585e54ec1dbc2` |
| `anim-fishing-cast` | `36` | `35/35` | `renderer:RenderFish` | Two remote players cast onto water and stone; the line over ticks and partials, the rod drawn as a stick, one reel-in | `53052486054010f2369470a538740327d746bc16ff8d692e9c63629bdc8d23df` |
| `anim-lightning-strike` | `32` | `31/31` | `renderer:RenderLightningBolt` | A thunder strike: the bolt's own random segments, re-strikes, the sky flash, the fire | `3cbdf23409b5f4d14ce2c7cfdd81405f8c719daa84ff9fb3b294478339d448b3` |
| `anim-held-map-walk` | `32` | `30/31` | `renderer:MapItemRenderer`, `file:map-data-dat` | The joined camera player walks with a held map; `map_0` explored tick by tick, two cursors; `world/data/idcounts.dat` (12 bytes, `409ed7fe…`) in the probe lines | `771fc0bec2c2039f3502b0c1ae1d1400eac1e4b9a6178738ece8500062779e7f` |
| `anim-piston-extend` | `28` | `25/27` | `renderer:TileEntityRendererPiston` | Levers right-clicked: a piston and a sticky piston extend and retract at partial progress | `03564efb58a9bf8c41dd9f8429f60900dbe708cac2cf6b236dccf773693b96bd` |
| `anim-thrown-projectiles` | `24` | `23/23` | `renderer:RenderSnowball` | Snowballs and eggs thrown by remote players and their `snowballpoof` on the stone | `0a6244129f8e575f881626b519114545eb971cf96f55d1c7f874ff5615ce6718` |
| `anim-rain-snow-edge` | `16` | `15/15` | `overlay:weather-precipitation` | Rain and snow scrolling at the Tundra/Shrubland edge at x=-344 of the default seed, rain splashes | `d5bf2e570e89d5fd0eb0b945a2f850291b796d8ac3fbf1fd04609c58aa8eddee` |
| `anim-tnt-fuse` | `48` | `47/47` | `renderer:RenderTNTPrimed` | The fuse flash every 5 ticks, the swell over the last 10 by partial, the explosion | `6092bdbc8c7d4d5a0ed8764c2943ff4550ac636c422fcb4ba13bc045e7a9d267` |
| `anim-falling-sand` | `30` | `29/29` | `renderer:RenderFallingSand` | Sand and gravel placed in the air fall and land (frames from tick 120) | `4bdaf17269950686eeac86918984f0a0d30f112091cc792c967e821a6fef1f0d` |
| `anim-giant-walk` | `32` | `31/31` | `renderer:RenderGiantZombie` | A giant walking a path, then hurt | `5e4ec2228109376a9ac652913fd7935b698b93a75489164a4bf368b36e083183` |
| `anim-underwater-warp` | `16` | `7/15` | `overlay:underwater-texture` | Mouse deltas turn a submerged camera; the warped overlay moves with yaw and pitch (frames without a delta repeat) | `06c63026b96824bc8623c5111bf5a2d5ed4ec26a866befb26f39abb03715fa35` |
| `anim-spawner-spin` | `32` | `31/31` | `renderer:TileEntityMobSpawnerRenderer` | A pig spawner with the player in range turning its mob by partial, flame and smoke | `3ee2505432f5f7e37f1a097fe6b3d22594e5f5208048996100ea9050f749f3c1` |
| `anim-particle-layers` | `40` | `39/39` | `renderer:EffectRenderer` | Torch particles, a broken block's digging burst, a snowball's poof and the drop's pickup: all four layers at once | `7478b2ebca663769ffe1d624d30abba2060da308ac23c667a4fbe32c3521c780` |
| `anim-stats-sort` | `19` | `14/18` | `gui:GuiStats` | Counters earned through vanilla calls; Blocks and Items tabs; header presses sort and flip the order | `309851b84180b0011878c160a9784c3a3546e200338871f7aa2c4e72c5eaf627` |
| `anim-achievements-drag` | `48` | `47/47` | `gui:GuiAchievements` | Drags with the held button; the map clamps at its top, left, bottom and right edges | `0c40a44da19e72dd9369937b86826277e9e6d42d912920162757fef799d83c18` |

Findings a reimplementation can get wrong:

- A fresh world queues about 117000 scheduled block ticks and `World.tick` runs 1000 per tick in
  time order, so a block placed in the first 117 ticks waits for that queue: sand placed at once
  does not fall for about six seconds.
- A primed TNT spawned at floor height takes its brightness inside the floor and draws black
  between flashes.
- The `Packet5` held stack has size 1, so a remote player throws one snowball per stack.

### Beta 1.7.3 animation findings

- **Sheep grazing does not exist in Beta 1.7.3:** Inspecting `EntitySheep`, `ModelSheep1`,
  `ModelSheep2`, and `RenderSheep` confirms Beta 1.7.3 has no grass-eating AI, no grazing timer,
  and no head-down grazing pose (sheep grass-eating and wool regrowth were added in Release 1.1).
  Both `ModelSheep1` (dyed fleece overlay) and `ModelSheep2` (body) inherit `ModelQuadruped`
  directly without custom `setRotationAngles` or `setLivingAnimations` overrides. Accordingly,
  `anim-sheep-walk-shear` captures what Beta 1.7.3 actually animates: dual-pass quadruped walking
  plus the live `EntitySheep.interact` shearing transition (`dataWatcher 16` bit 4) into a bare
  walking sheep and bouncing wool `EntityItem` drops.
- **Wolf head-tilt item depends on tamed state:** `EntityWolf.onLivingUpdate` sets
  `looksWithInterest = true` only when `hasCurrentTarget() && !hasPath() && !isWolfAngry()`, for
  `Item.bone` on untamed wolves and for favorite meat (`ItemFood.getIsWolfsFavoriteMeat()`, e.g.
  raw porkchop `319`) on tamed wolves.
- **Hurt tilt (`attackedAtYaw`) vs hurt flash (`hurtTime`):** In Beta 1.7.3, `RenderLiving` reads
  `hurtTime > 0` for the crimson `GL_EQUAL` overlay pass (`glColor4f(brightness, 0, 0, 0.4F)`)
  while `attackedAtYaw` tilts the active camera in `EntityRenderer.hurtCameraEffect`.
  `anim-entity-hurt` exercises both rendering paths in one sequence.
- **Daylight undead combustion:** `EntitySkeleton.onLivingUpdate` and `EntityZombie.onLivingUpdate`
  ignite under open daytime sky (`canBlockSeeTheSky`); both walk scenes therefore place an overhead
  stone canopy with glowstone floor strips so limb motion is captured cleanly without fire
  occlusion.

## Determinism hazards encountered and fixed

| Hazard | Root cause in Beta 1.7.3 / host stack | Resolution |
| --- | --- | --- |
| LWJGL 2.9.4 native binary incompatible with JDK 21 | Prebuilt 2015 `liblwjgl64.so` requires `libjawt.so@SUNWprivate_1.1` (removed after JDK 8) and links `libX11`. | Replaced with minimal offscreen `org.lwjgl.*` bridge + JNI shim (`worldline_render_gl.c`) linked strictly to `-lEGL -lOpenGL`. |
| GLVND NVIDIA ICD auto-selection | Hosts with both NVIDIA and Mesa EGL ICDs can select `libEGL_nvidia.so.0` under default GLVND discovery. | Pin `__EGL_VENDOR_LIBRARY_FILENAMES=/usr/share/glvnd/egl_vendor.d/50_mesa.json` alongside `LIBGL_ALWAYS_SOFTWARE=1`, `GALLIUM_DRIVER=llvmpipe`, `LP_NUM_THREADS=1`. |
| Multi-threaded llvmpipe floating-point non-determinism | Parallel llvmpipe rasterizer threads can vary accumulation order across runs. | Pin `LP_NUM_THREADS=1` in every child JVM. |
| Wall-clock chunk-mesh build cutoff (`EntityRenderer.renderWorld`) | `updateRenderers` stops when `System.nanoTime()` crosses a frame deadline, leaving partial chunks unbuilt depending on CPU speed. | Drain the queued light, then every dirty `WorldRenderer` (`updateRenderers(entity, true)` then loop `updateRenderers(entity, false)`), until no light update is left, before rendering and after every sequence tick, with `limitFramerate=0`. |
| `RenderGlobal.renderEntitiesStartupCounter = 2` | `loadRenderers()` skips all entity and tile-entity rendering for the first two frames. | Run 2 warmup `renderWorld(partialTicks, 0L)` passes before capturing frames. |
| Cold `EntityRenderer.fogColor1/2` & `TextureFX` state | Fog brightness starts at `0.0F` (black fog) and procedural `TextureWaterFX`/`TextureLavaFX`/`TextureFlamesFX` start flat on tick 0; held item starts lowered (`equippedProgress=0.0F`). | Run 200 settle ticks (Run loop) before still capture or sequence tick 0: the fog reaches its fixed point within 144. |
| Wall-clock animations & holiday splashes | `GuiMainMenu` pulses splash scale from `System.currentTimeMillis() % 1000L` and checks `new Date()`/`Calendar` for holiday overrides; `RenderGlobal` animates overlays via `System.currentTimeMillis()`. | `RenderRewriter` rewrites `System.currentTimeMillis()`, `System.nanoTime()`, and no-arg `new Date()` to `RenderClock` pinned at `2011-07-07T12:00:00Z` (advancing 50 ms per sequence tick) with `Locale.US` and `UTC`. |
| Unseeded `new Random()` & `Math.random()` | `World`, `Entity`, `GuiMainMenu`, `TextureWaterFX`/`LavaFX`/`FlamesFX`, `EntityItem`, etc. draw from unseeded RNGs. | `RenderRewriter` rewrites every no-arg `new Random()` and `Math.random()` in game classes to role-seeded `RenderRandom` (matching `TerrainOracle`/`SavesOracle`). |
| Background HTTP/sync threads (`EntityPlayerSP`, `EntityOtherPlayerMP`, `StatFileWriter`) | Player constructors set `skinUrl` / `playerCloakUrl` triggering `ThreadDownloadImage`; `StatFileWriter` starts `StatsSyncher` threads; `MouseHelper` dereferences `mcCanvas`. | Clear `skinUrl`/`playerCloakUrl`/`cloakUrl`, allocate no-op `StatFileWriter` and `MouseHelper` subclasses without constructors, and never start `SoundManager` or `ThreadDownloadResources`. |
| Vanilla `GLAllocation.deleteTexturesAndDisplayLists()` bug | Beta 1.7.3 flips an empty `IntBuffer` (`limit=0`) before calling `put()`, throwing `BufferOverflowException`. | Reclaim GL objects cleanly by destroying the per-scene EGL context (`eglDestroyContext` / `eglTerminate`) instead of calling `GLAllocation.deleteTexturesAndDisplayLists()`. |
| Cross-scene static game state | `Entity.nextEntityID`, `RenderManager.instance`, `ModelRenderer.compiled` display lists, and `Tessellator.instance` persist across calls in one classloader. | `RenderLauncher` loads each scene inside a fresh `URLClassLoader` with a fresh EGL context, stopping `"Timer hack thread"` and invoking GC between scenes. |

## Limitations & open scope

- **Exact `rgba_sha256` portability:** Raw framebuffer hashes are bit-exact for the pinned software
  stack (`Mesa 26.3.1` / `llvmpipe LLVM 23.1.5` / `LP_NUM_THREADS=1`). Cross-GPU or Vulkan
  reimplementations (Lazuli) should compare against the calibrated `channel_mean`, `hist_*_16`, and
  `luma_grid` thresholds and the region criteria above.
- **Noise model:** llvmpipe is deterministic under every setting tried, so the criteria noise floor
  comes from sub-pixel projection offsets. A GPU whose differences go beyond edge placement
  (texture filtering, blending precision) is not modelled; a criterion it fails is to be
  re-measured, not relaxed without a note.
- **Interactive GUI events:** `flow-*` scenes drive button clicks, slot clicks, typing and
  `GuiSlot` selection through the screens' own input methods (see Scene probes);
  `anim-stats-sort` and `anim-achievements-drag` hold the mouse button across frames. Not driven:
  the `GuiSlot` scroll bar drag, the multiplayer-only actions (Leave Bed and Escape in `GuiSleepMP` send a
  `Packet19` through `EntityClientPlayerMP`; `GuiDownloadTerrain.updateScreen` needs a
  `NetClientHandler`; chat and sign packets are only sent in multiplayer), and `GuiUnused`
  (unreachable, above).
- **Run loop:** see Run loop for what each frame and tick replays and what it does not.
- **Audio and network boundaries:** Volume sliders run against a never-constructed `SoundSystem`
  (`sound-boundary`), so the values and labels are evidence but not the sound. `resources/` is
  only walked locally; the HTTP download in `ThreadDownloadResources.run` is not started. The
  connect flow only reaches a refused loopback port.
- **F2:** the key poll (`screenshotListener`) belongs to `Minecraft.run`; the probe calls
  `ScreenShotHelper.saveScreenshot` directly.
- **Online-only render paths:** the `deadmau5` ears and the cape need a skin or cape downloaded
  over HTTP (`ThreadDownloadImage`, `ImageBufferDownload`), and the harness clears every skin and
  cape URL; the remote sleeping pose (`Packet17`) is not driven. `renderer:RenderPlayer` stays
  `PARTIAL` for these.
- **Camera motion:** Sequence scenes keep the camera fixed while world ticks and entities advance,
  except `anim-entity-hurt` (hurt roll), `anim-underwater-warp` (mouse deltas) and
  `anim-held-map-walk` (the joined camera player walks on the forward key).
