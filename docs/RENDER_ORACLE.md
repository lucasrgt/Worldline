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
across **163 canonical scenes** and **822 frames**: **144 still scenes** (`render-scene 1` /
`render-evidence 1`; 19 baseline scenes, 49 coverage scenes and 76 probe scenes) covering Overworld
& Nether terrain, the Beta 1.7.3 video options matrix, entity angle and hurt-effect closeups,
first-person arm/item and F5 third-person views, block render-type closeups, every reachable
`GuiScreen` subclass, container hover tooltips, a first-party procedural texture pack, GUI flows
driven through real button, slot and key input, a frame per visible settings value, HUD and
first-person overlays, and client file paths, plus **19 multi-tick animation sequences**
(`render-scene 2` / `render-evidence 2`, 678 frames) covering Beta 1.7.3 mob, player, damage and
death animations, block cracks, the first-person swing and the portal texture, with per-frame
luminance delta grids. The `probe` scenes also write widget, field, slot and file dumps (see Scene
probes). A 4-process client
`options.txt` persistence round-trip runs beside the scenes.

## Commands

Pinned to JDK 21 (the entry point fails closed on any other feature release):

```text
java -Xmx1g tools/harness/render/RenderOracle.java verify [scene...]     # 4 fresh JVMs x scenes
java -Xmx1g tools/harness/render/RenderOracle.java freeze [scene...]     # regenerate evidence
java -Xmx1g tools/harness/render/RenderOracle.java scenes                # list still and sequence scripts
java -Xmx1g tools/harness/render/RenderOracle.java dump [scene...]       # local PNGs in .worldline/
java -Xmx1g tools/harness/render/RenderOracle.java options-verify        # 4-JVM options.txt roundtrip
java -Xmx1g tools/harness/render/RenderOracle.java options-freeze        # freeze options.txt evidence
java -Xmx1g tools/harness/render/RenderOracle.java calibrate             # Vulkan ablation deltas
java -Xmx1g tools/harness/render/RenderOracle.java coverage [scene...]   # JaCoCo 0.8.12 report
```

Cold-start verification command (rebuilds the native EGL shim, all twin classes, and extracted
resources from scratch with display variables unset):

```text
rm -rf .worldline/render && unset DISPLAY WAYLAND_DISPLAY XAUTHORITY && \
  java -Xmx1g tools/harness/render/RenderOracle.java verify
```

Every `verify` and `freeze` invocation executes the selected scenes across **4 separate fresh JVM
processes** run sequentially (`-Xmx1g` per child JVM):

1. **official #1** (`OfficialRenderMain`, compiled directly against the untouched official client
   JAR pinned by `artifacts/minecraft-b1.7.3-client.properties`, SHA-256 verified before every run);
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
frozen evidence under `tools/harness/render/evidence/`.

## Offscreen renderer pin & no-window guarantee

The oracle never loads LWJGL 2.9.4's legacy 2015 `liblwjgl64.so` (which links `libX11` and fails
on JDK 21 due to `libjawt.so` missing `SUNWprivate_1.1`). Instead, `tools/harness/render/gl/`
provides a minimal pure-offscreen `org.lwjgl.*` surface delegating OpenGL 1.1 and optional
`ARBOcclusionQuery` calls through `worldline.render.bridge.WorldlineGlBridge` to a small JNI C
shim (`tools/harness/render/native/worldline_render_gl.c`), compiled on demand into the gitignored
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
- **`GL_VERSION`:** `4.6 (Compatibility Profile) Mesa 26.3.1-arch3.1`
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
| `tools/harness/render/RenderOracle.java` | Standalone JDK 21 JEP 330 entry point |
| `tools/harness/render/native/worldline_render_gl.c` | Minimal Mesa EGL surfaceless + OpenGL + occlusion-query JNI shim |
| `tools/harness/render/bridge/` | Parent-classloader JNI bridge (`worldline.render.bridge.WorldlineGlBridge`) |
| `tools/harness/render/gl/` | Windowless `org.lwjgl.*` surface (`GL11`, `GLU`, `ARBOcclusionQuery`, `Display`, `Keyboard`, `Mouse`, `GLContext`) |
| `tools/harness/render/launcher/` | Per-scene isolated `RenderLauncher` (with `-Drender.dump` for JaCoCo) and ASM `RenderRewriter` |
| `tools/harness/render/common/` | Name-independent `RenderGame`, `RenderDriver`, `RenderProbe`, `RenderProbeState`, `RenderProbeSlots`, `RenderProbeFiles`, `RenderNames`, `RenderDeferred`, `RenderScene`, `RenderSceneParser`, `RenderSceneExtras`, `RenderStats`, `RenderSequenceStats`, `RenderPng`, `RenderNoWindow`, `RenderClock`, `RenderRandom`, `RenderReflect`, `ProceduralTexturePack` |
| `tools/harness/render/mapped/` | RetroMCP-mapped client twin (`MappedRenderGame`, `MappedRenderWorld`, `MappedRenderEntities`, `MappedRenderEvents`, `MappedRenderScreens`, `MappedRenderSupport`, `MappedRenderMain`, `MappedOptionsMain`) |
| `tools/harness/render/official/` | Untouched official-JAR client twin (`OfficialRenderGame`, `OfficialRenderWorld`, `OfficialRenderEntities`, `OfficialRenderEvents`, `OfficialRenderScreens`, `OfficialRenderSupport`, `OfficialRenderMain`, `OfficialOptionsMain`) |
| `tools/harness/render/runner/` | `RenderRunner`, `RenderBuilder`, `RenderProcess`, `RenderCoverage`, `RenderCoverageReport`, `RenderOptionsRunner`, `RenderCalibrate` |
| `tools/harness/render/scenes/` | Committed scene scripts: 144 `render-scene 1` stills + 19 `render-scene 2` animation sequences (163 files) |
| `tools/harness/render/evidence/` | Committed evidence: 144 `render-evidence 1` stills + 19 `render-evidence 2` sequences (163 files) plus `client-options.{txt,schema,evidence}` (no pixels or PNGs committed) |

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
| `time` / `weather` / `partial-ticks` / `ticks` | World time, `clear\|rain\|thunder`, frame partial tick, and visual warmup ticks |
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

### Sequence extension directives (`render-scene 2` only)

| Directive | Arguments / meaning |
| --- | --- |
| `sequence` | `ticks=<N> [step=<S>] [partials=<p0,p1,...>]` — steps `N` consecutive deterministic game ticks (`tick 0..N-1`) with fixed camera and captures every `partial` on ticks where `tick % step == 0`. Each tick advances `RenderClock` by 50 ms and executes `updateDynamicTextures`, `updateRenderer`, `updateClouds`, `world.updateEntities`, camera hurt-timer decay, `world.tick` (with mob spawning off), `effectRenderer.updateEffects`, and deterministic dirty-chunk drainage before rendering `partials` (testing both tick-to-tick simulation and sub-tick interpolation). |
| `player-in-world` | `0` or `1` — registers the fixed camera `EntityPlayerSP` in `world.playerEntities` (without adding it to `loadedEntityList`) so mobs (`EntityCreeper`, `EntityGhast`, `EntitySlime`, `EntityWolf`) detect the player organically while the camera stays fixed. |
| `other-player` | `username x y z yaw [held=<itemId>]` — spawns a deterministic local-skin `EntityOtherPlayerMP` (`skinUrl=null`, `/mob/char.png`) tracked by index after `mob` directives. |
| `event` | `<tick> <action> [args...]` — triggers an authentic Beta 1.7.3 gameplay action at the start of `<tick>` before advancing that tick: `walk <idx> <tx> <ty> <tz>` (`world.getEntityPathToXYZ`), `walk-direct <idx> <tx> <ty> <tz>` (direct `PathEntity`), `target <idx> <camera\|idx\|none>`, `look-interest <idx> <camera\|idx> [ticks]`, `hold-slot <slot>`, `damage <idx> <amount> [attacker]`, `camera-hurt <yaw>`, `heal <idx> <amount>`, `shear <idx>` (`EntitySheep.interact` with shears), `move-player <idx> <x> <y> <z> <yaw> <steps>` (`setPositionAndRotation2`), `swing <idx>` (`EntityPlayer.swingItem`), `slime-hop <idx> [delay]`. |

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
| `vignette N` | `GuiIngame.renderVignette` `N` times with the player's brightness (each call moves `prevVignetteBrightness` 1%, as one frame does) |
| `chat-age N` | Every HUD chat line aged `N` ticks |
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
| `flow-texture-packs` / `-done` | Pack selection (`skin:` in `options.txt`), Open folder, Done |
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
| `flow-multiplayer-connect` | `3d7abaa274a1abd24c9c7ada00d5a315a0de53fdc2df38b78a4c7a390cb8dc47` |
| `flow-world-create-play` | `60ccdfc24862b0ad9d6c585913a1ced5f56a62dbfc53be408363edd09f0bd73f` |
| `opt-ao-night-on` / `-off` / `-fast` | `396d6785…` / `4130ea26…` / `d54448c1…` |
| `opt-fast-run-loop` | `5cc90ae375b9fe3e36a349041507ef1261fce40931d2a8b25e56555ed72f503c` |
| `hud-debug-f3` | `346bf5bf90c9f9072c1194cfe193f70dc7feed590a7ca6e45ddd5412ffd751e0` |
| `hud-achievement-in` / `-out` | `2d1de7fb…` / `94dbd733…` |
| `anim-block-break` (sequence) | `53da6233b798f5c7ce45944e8fc9bce2f96a5565459233c1b4b40288747e755e` |
| `anim-first-person-swing` (sequence) | `250eb5bcf4d0211fd6580c50ea73dead30699f9c1a05a4ec3fc840a53e9e650a` |
| `anim-portal-fx` (sequence) | `d31fec4045375b0f5484152efa129154ed7dac9bde54ecc6d58126734b93295f` |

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

`java -Xmx1g tools/harness/render/RenderOracle.java options-verify` drives the real Beta 1.7.3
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
3. Frozen plain-text evidence under `tools/harness/render/evidence/`:
   - `client-options.txt` (`sha256=18dd0e4b6f279e8edc458512c4a4cd00a2a4932b41964c869c69ebf22ed8063f`)
   - `client-options.schema` (`client-options-schema 1`, 25 keys in exact write order,
     `sha256=bb5cee5c53f2b7e50c69d58fa218d9831b74706bf808b92d5c75858fc1824fd3`)
   - `client-options.evidence` (reloaded state `sha256=cfe96d79052482c9570e4b791799d9bf6fd59e506adc25976f12a6664222566f`, `roundtrip_idempotent true`, 4/4 MATCH).

## Evidence formats (`render-evidence 1` and `render-evidence 2`) and Vulkan tolerance calibration

Each `tools/harness/render/evidence/<scene>.evidence` stores metadata, exact raw framebuffer
`rgba_sha256`, `non_black_pixels`, `channel_mean` (R/G/B/A), 16-bin histograms (`hist_*_16`), and
a `32x18` BT.601 `luma_grid` (576 cells).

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

### Deliberate-removal ablation measurements (`RenderOracle.java calibrate`)

Controlled ablations on the official Beta 1.7.3 client measure the exact statistical shift caused
by removing a single rendering feature (with `-Dworldline.ablation=no-fog` suppressing `GL_FOG`
and `-Dworldline.ablation=no-vignette` suppressing the unique `GL_ZERO / GL_ONE_MINUS_SRC_COLOR`
vignette draw in `GuiIngame.renderVignette`):

| Ablation pair | `MeanMax` (0..255) | `HistL1` (0..1) | `HistEMD` (bins) | `LumaL1` (0..255) | `LumaL2` (0..255) | `LumaMax` (0..255) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `vignette-off (day)` | `42.275` | `0.4260` | `2.5556` | `32.161` | `45.182` | `150` |
| `vignette-off (cave)` | `8.762` | `0.2497` | `0.5487` | `8.693` | `11.388` | `36` |
| `ao-off (cave+slabs)` | `2.115` | `0.0446` | `0.1496` | `3.021` | `4.733` | `28` |
| `fog-off (day)` | `41.930` | `0.3633` | `2.6224` | `38.795` | `58.410` | `144` |
| `fog-off (nether)` | `10.056` | `0.1799` | `0.8121` | `5.043` | `9.823` | `49` |
| `fog-off (underwater)` | `5.054` | `0.5743` | `0.7766` | `5.142` | `10.358` | `43` |
| `fog-off (lava)` | `53.110` | `0.4924` | `3.3289` | `18.684` | `24.882` | `105` |
| `fancy-vs-fast (day)` | `42.700` | `0.4502` | `2.5682` | `32.361` | `46.416` | `174` |
| `fancy-vs-fast (sky)` | `1.094` | `0.0519` | `0.1443` | `2.608` | `7.937` | `88` |
| `fancy-vs-fast (cave)` | `11.263` | `0.2866` | `0.6979` | `11.330` | `13.603` | `41` |
| `anaglyph-on (day)` | `15.331` | `0.1553` | `0.9923` | `2.163` | `5.122` | `41` |
| `texpack-swap (day)` | `5.406` | `0.0845` | `0.3421` | `5.835` | `15.311` | `103` |
| `texpack-swap (blocks)` | `13.406` | `0.2536` | `0.8354` | `18.470` | `23.225` | `71` |
| `rd-normal-vs-tiny` | `35.999` | `0.2917` | `2.2692` | `34.396` | `49.369` | `135` |

The `fancy-vs-fast` rows were measured before the twins applied `RenderBlocks.fancyGrass` per frame
(see Limitations), with the grass side overlay still drawn in fast graphics; a new `calibrate`
run against the corrected frames would give different values for them.

### Calibrated Lazuli (Vulkan) acceptance thresholds

To tolerate sub-LSB GPU rasterization and triangle-edge rounding while catching every ablated
defect above (smallest defect: `ao-off` and `fancy-vs-fast (sky)`), compare a Vulkan frame against
frozen `render-evidence 1` using **all six** gates concurrently:

| Profile | `MeanMax` | `HistL1` | `HistEMD` | `LumaL1` | `LumaL2` | `LumaMax` |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 3D world / entity / block scenes | `<= 0.50` | `<= 0.025` | `<= 0.06` | `<= 1.25` | `<= 2.50` | `<= 12` |
| 2D menu / GUI screens (`world none`) | `<= 0.25` | `<= 0.015` | `<= 0.03` | `<= 0.50` | `<= 1.00` | `<= 4` |

Every single one of the 14 deliberate-removal ablations fails all six 3D thresholds simultaneously
with a `1.7x` to `100x` margin (missing vignette fails by `8.6x–84x`, missing fog by `4.1x–106x`,
missing AO by `1.8x–4.2x`, fast vs fancy clouds by `2.1x–7.3x`).

## JaCoCo 0.8.12 render & GUI coverage (before vs after)

Measured on the mapped client twin via `java -Xmx1g tools/harness/render/RenderOracle.java coverage`
across all **143 Beta 1.7.3 client render, entity-renderer, tile-renderer, model, texture, GUI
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

### Key class breakdown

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

All 19 original baseline hashes remain unchanged; all 48 added scenes match 4/4 across twins.

| Scene | Category | Non-black px | Frozen `rgba_sha256` |
| --- | --- | ---: | --- |
| `terrain-day-fancy` | Terrain (baseline) | `407688` | `4b1b16a666878698ee06a3e88b718ac751d3bfaccc9f205c673c9e47b85461ed` |
| `terrain-day-fast` | Terrain (baseline) | `407688` | `5cc90ae375b9fe3e36a349041507ef1261fce40931d2a8b25e56555ed72f503c` |
| `terrain-night` | Terrain (baseline) | `407688` | `9e5e5e3a0419353d9bc76cfa8ac7de453967368537fa8d38eb6ca3ad836e63db` |
| `terrain-rain` | Terrain (baseline) | `407688` | `f7f11497137a6ea5a72d453379f6aeb7761c37bce86ebf485898c1d61be7b899` |
| `terrain-underwater` | Terrain (baseline) | `407200` | `3039d592b72c38cabd402bff4600544228dca3a218103e6e86f7a2d0e67d3c37` |
| `terrain-nether` | Terrain (baseline) | `407688` | `a57b3a8a629b3be5e8738a4abf5940eb8a0720abf2aa8dc5725c65bbf235564c` |
| `blocks-showcase` | Blocks (baseline) | `409379` | `a3f6644af9e26f0c094b3eadbd5e5ee70757e4e05fe2c21b9c0e4126b725e60b` |
| `entities-passive` | Entities (baseline) | `409825` | `422824c3ab2cbf0090540e1f183f12e730d6c2d60f7d8f922e46e4961c436daf` |
| `entities-hostile` | Entities (baseline) | `409783` | `5e567c91c8e418926b562335cc9d9677886700c0dad238c98db7f084b3426f91` |
| `entities-objects` | Entities (baseline) | `409880` | `65cf3be1197f4d7fe3ddb9215c425d44d16704844e1d80f18241864817b08ce4` |
| `hud-gameplay` | HUD (baseline) | `406136` | `0f67cec234caa19c25f908868122412f93ea68061b9e6167dcaeb1f2be99ab2c` |
| `gui-main-menu` | GUI (baseline) | `402832` | `ea818198a1cfc1fc5e5e128ce6cd46dbaec6e8b36fb05fa84deaf34b552b19fe` |
| `gui-options` | GUI (baseline) | `397704` | `40d19901aa835d0d669807e076985528423a19b8eac017a788dc190285c4005a` |
| `gui-pause` | GUI (baseline) | `402832` | `160af3d95ef7d43cefbd79a918a32c1782e24e8d4094459924c881935e796e0d` |
| `gui-inventory` | GUI (baseline) | `398780` | `c911618d27a42959ef18f482aee0cd4ec2f94c4f81e729121781da3e0b16fc69` |
| `gui-crafting` | GUI (baseline) | `407240` | `0776b3e3955f5c9dccbb49ca5fe8ee2e9a1a41b947c0e7ab8ca5e14a4ba58b95` |
| `gui-furnace` | GUI (baseline) | `407240` | `f2ad4a5317fa679ca019da3bd7a3bdfb529c899d057c4ca7a099d45155455a5c` |
| `gui-chest` | GUI (baseline) | `407004` | `2557acea0416ed01a4711cd9a2c1936ab2c2ba255ea09240b2dc665129fa7605` |
| `gui-death` | GUI (baseline) | `406432` | `52db77a1aa0590e24604529808ff7f5e6f7c2f1fc24324770f3e2448216f97a0` |
| `opt-rd-far` | Options (`renderDistance=0`) | `407688` | `43fbbc1958a02636e206f32c8dcea46ab8aee3a116ace4dc78956ab55ec52de7` |
| `opt-rd-short` | Options (`renderDistance=2`) | `407688` | `08a6e6c2ad6b5cb6c45c8e2dc11a64a33c6895421525c8db920a74e4fc53a878` |
| `opt-rd-tiny` | Options (`renderDistance=3`) | `407688` | `7294bc4c5a0fa61d54f52bc0c270637e4f4de1740b5ec438a773a799d4688a3e` |
| `opt-anaglyph` | Options (`anaglyph=true`) | `407688` | `5e25b0b8b472b22a1d2f1c5956dcbe7ed28ef8c5e5b5b734d1e43a4503599bfc` |
| `opt-advanced-opengl` | Options (`advancedOpengl=true`, lossless occlusion) | `407688` | `4b1b16a666878698ee06a3e88b718ac751d3bfaccc9f205c673c9e47b85461ed` |
| `opt-view-bobbing` | Options (`viewBobbing=true`) | `407688` | `f83bd53ea3fa3173d80428d27b9e407f63ad0f6156163722c36196b190bf3424` |
| `opt-sky-clouds-fancy` | Options (sky dome + 3D clouds) | `409920` | `043d0f86e481d06456025b6cfecf7b509a2b4ce1cc2279730d1d373a9a40e556` |
| `opt-sky-clouds-fast` | Options (sky dome + 2D clouds) | `409920` | `b3b98a1b44fffe1ad6406178f4f410c7b0e401a6576bb8840b3bd51717a3e31e` |
| `opt-cave-ao-on` | Options (cave + slabs + low health, fancy + AO on) | `407616` | `b7b94d9f0c7ff7ca5fa549949cd6fd4652a7b9ceaff2c4723a6ad648a9976d53` |
| `opt-cave-ao-off` | Options (cave + slabs, fancy + AO off) | `407616` | `c16aa3ad26e5747cc6a38e1ec4b9c73060a74393271d9e7179628b42b8603112` |
| `opt-cave-fast` | Options (cave + slabs, fast, no vignette/AO) | `407616` | `9870f7de2d0d05f4d72ed1acb226cea3eed80d15df12c8548217e0894f1eaff1` |
| `opt-lava-fog` | Options (submerged lava fog + fire overlay) | `407688` | `583e850847d45d3cf35fec8b7e4356461fd6f46d31042f6b9f9be390ea7c9164` |
| `view-first-person-arm` | View (first-person Steve arm) | `407688` | `d1c6bccb45c3683d319abaf3e7fc11ff1d9ad4306e331955ea5e0c596cfc5441` |
| `view-first-person-item` | View (first-person 3D held block) | `407688` | `aabb6c8c6cffd06d4ebdb8d0f574d1b2f1ca4f1b9e82263e75cc080e9436eb0d` |
| `view-third-person-f5` | View (F5 third-person armored player) | `406756` | `88e622083f9a17ad39b1e3de4ca997005a2cebf70783c852948b6a4352103dca` |
| `entity-closeup-angles` | Entities (front/side/back angles, chicken wings, spider pose) | `409848` | `df7fb1f3ce44c333a10d3bd1e693ccc486b8e3fcf5147eccf439e5c7447a79eb` |
| `entity-hurt-effects` | Entities (hurt tilt, `GL_EQUAL` flash, creeper, TNT, lightning, giant) | `409655` | `511389911ece87a87c7cab2ab3f644437ed32f23edb24605beb230b61080e337` |
| `block-closeup-slabs-stairs` | Blocks (single/double slabs, stairs, wall torches, fences) | `409920` | `e8bf7ef3a6669f71d558ada50f8b87157c25e8f38b6249d49afb75bb6aa48da2` |
| `block-closeup-doors-beds-rails` | Blocks (wood/iron doors, beds, curved/sloped/powered rails) | `409920` | `fe19fe2fb4fec2a6ca4667688bbdfd1cd5f40053d53768c7637508ebd4c3b88a` |
| `block-closeup-fluids-fire-portal` | Blocks (flowing water & lava, fire, Nether portal) | `409920` | `6b146ed7147ce3a326573dca1b408dfd91201addce57cbcf01320c5823c08d2d` |
| `hud-overlays` | HUD (pumpkin blur, portal overlay, low health, chat, record) | `406716` | `7b366c63eb76d3a9f5fc3370e80ba8e22c4c3b7433937dd71d2b0f7fb203a4d2` |
| `hud-achievement-toast` | HUD (`GuiAchievement` toast, `flyPig`, fully shown) | `406160` | `7a5b9a141821555bdbff69c2792ca0c13cd7a962241e079adfdd34d5f223c82a` |
| `gui-video-settings` | GUI (`GuiVideoSettings`) | `397424` | `97b8962239aac3fae29255dc1651ffced474829fcf02f8c93fe944feca2819e4` |
| `gui-controls` | GUI (`GuiControls`) | `401136` | `3ca9147c6f62054fcb636d934eaffeef4ac285dcb28bd11d1542049adad9b41b` |
| `gui-texture-packs` | GUI (`GuiTexturePacks` + procedural pack) | `387828` | `6ffb519d9d0a8e840c6bc9106e8c257b66d7d4d830d08fcaac49d12e9834f0f5` |
| `gui-select-world` | GUI (`GuiSelectWorld`) | `404480` | `96fe5f6c1bd0c744e8f51c20043b7f0ca3ac2ee6d7385781e5e94cba6b1cdb50` |
| `gui-create-world` | GUI (`GuiCreateWorld`) | `375248` | `f221ef5eb14bc09eed254cf5ff78c769a79f2ea1bd205698445fdd7d278ca9aa` |
| `gui-rename-world` | GUI (`GuiRenameWorld`) | `391704` | `c45159088287da19be4f61ecc607a0a9af4eb9b92507de5cf83d225157a839ad` |
| `gui-delete-world` | GUI (`GuiYesNo`) | `407232` | `297691c6218490b1916dfd891181b45581cb93ca6831be259976da75dacfff6c` |
| `gui-multiplayer` | GUI (`GuiMultiplayer`) | `392640` | `a453e165cc0442a41fae0fd37b8b3135799cb5ea90463ad3fc2826c439b5cd1d` |
| `gui-connecting` | GUI (`GuiConnecting`) | `408176` | `5b52da74fdee4f55c74ab80bea8b31ac90f1c6a4d7bcc3274e5cff8c59e87141` |
| `gui-connect-failed` | GUI (`GuiConnectFailed`) | `408176` | `57b16e0aa4c81d8d21f2f2f142881d49f0275c343d88c80be203c41914b19ba1` |
| `gui-download-terrain` | GUI (`GuiDownloadTerrain`) | `409920` | `6a64226efcb338a76233f2e1dea441cb58ac887738f47c39196c8d800493d877` |
| `gui-conflict-warning` | GUI (`GuiConflictWarning`) | `408176` | `a079fe0316eb8f2f45003553ffdb094bb8b62e61408059a0a84efa5a697b318d` |
| `gui-error-oom` | GUI (`GuiErrorScreen`) | `409920` | `1e998e9ee46ff3a233722209874da446ec8cac9b70e84f2f3266338773feb9ee` |
| `gui-chat` | GUI (`GuiChat`) | `407688` | `58022c1e136844242954b82feb4751cfa7aa14cfc2d2d0b4852db7a258d38a69` |
| `gui-sleep` | GUI (`GuiSleepMP`) | `408176` | `74d93c46184bffabcb6d5112d779c7a195c080075bbab5d80bfb29d912b10e92` |
| `gui-dispenser` | GUI (`GuiDispenser`) | `407184` | `2b31779e87c177ff6e990c59292174b22b1df837797ffc8ed932b7d37375eee2` |
| `gui-edit-sign` | GUI (`GuiEditSign`) | `406339` | `2f559ece2990f511c6f88750713fa94211729cc5b8e646d2df2427489b42a077` |
| `gui-achievements` | GUI (`GuiAchievements` + tooltip) | `403368` | `00d836f2f4d754a177f54a3bed7001ce3c0bcc463b124d75d95cec30695d2847` |
| `gui-stats-general` | GUI (`GuiStats`, General tab) | `404448` | `4610ff2d2cb463d5141848abdbca3a2705082d927bbdf892fcefb096aeb151ba` |
| `gui-stats-blocks` | GUI (`GuiStats`, Blocks tab) | `405744` | `ebac39d4efa7d18f505119b73322d93a4664a2aa51e5344a96ecff8c705c3740` |
| `gui-stats-items` | GUI (`GuiStats`, Items tab) | `405744` | `3a078cd3aa7aa6d35e58984ccbf58cec57de05f37ca421b3e48be1514bf048b2` |
| `gui-tooltip-inventory` | Tooltip (`GuiInventory` hovering Wooden Planks x64) | `398912` | `25f0bcd6597f37e7e89649143150f4c713cbf85e0f8b9326f9448040b8915605` |
| `gui-tooltip-chest` | Tooltip (`GuiChest` hovering Cobblestone x64) | `407116` | `dcc6c14f0323a5f4eaa5a914f06148d32fbe54bb1c3da21b7a5a1f602a958d95` |
| `gui-tooltip-crafting` | Tooltip (`GuiCrafting` hovering Diamond Pickaxe output) | `407256` | `d03914f281a2c06c8bdcb81f7463241d088e2c9c7f426330e9d79a4a69eb56d2` |
| `pack-terrain-day` | Texture pack (procedural Overworld day) | `407688` | `f8fd173fd0db9563956aa99a7cf30a9151747790af825858778bc7c7c757a5c3` |
| `pack-blocks-closeup` | Texture pack (procedural slabs/stairs/fences) | `409920` | `4aea2e1ac95823eeb086fd8467b465b8d6565822efb3a49e71bc7f5ae06dd68a` |
| `pack-cave-ao` | Texture pack (procedural cave + AO + vignette) | `407616` | `563f6746f68722e4b216e4a443d481d858325fdb26f0cb8b9856ff70efb9693c` |

## Animation sequence suite and frozen digests (16 scenes, 640 frames)

Every sequence advances `ticks=40` consecutive Beta 1.7.3 game ticks and samples every 2 ticks at
`partials=0.00,0.50` (**40 frames per scene**, 39 consecutive frame-delta pairs, 640 sequence frames
total).

| Scene | Frames | Active pairs | Max cell delta | Beta 1.7.3 behavior exercised | Frozen `sequence_sha256` |
| --- | --- | --- | --- | --- | --- |
| `anim-chicken-flap` | `40` | `39/39` | `48` | Airborne `EntityChicken` feather-fall glide (`motionY *= 0.6`), rapid wing flap (`destPos -> 1.0`, `field_752_b`), and landing | `d5350f9b50dd3fc2b12bb32f1d1d72ae5f72a9f0025d9f1f4ca68e8a010276c4` |
| `anim-pig-walk` | `40` | `39/39` | `38` | `EntityPig` quadruped walk cycle (`ModelQuadruped` alternating leg swing via `field_703_S` / `field_704_R`) | `64e494d476cc26e01cf6cfdfabc2c11eb86c4dc1d42fc05c11ef0a697fb1983c` |
| `anim-cow-walk` | `40` | `39/39` | `122` | `EntityCow` quadruped walk cycle (`ModelCow` / `ModelQuadruped` leg swing in 3/4 profile) | `645548cec2ea7c8067931ee48958d715aabc3ee314dc5df82d389439720e0992` |
| `anim-sheep-walk-shear` | `40` | `39/39` | `71` | Red-fleeced `EntitySheep` walking (`ModelSheep1` wool overlay + `ModelSheep2` body), sheared via `EntitySheep.interact` at tick 18 into bare body + bouncing wool item drops (see Beta 1.7.3 note below) | `493c674f5a680bad34660f8c09a93b5feb58015567378f5cbc8e04a8fe34e79e` |
| `anim-wolf-tamed` | `40` | `39/39` | `22` | Tamed sitting `EntityWolf` (`/mob/wolf_tame.png`, red collar): smooth head tilt (`looksWithInterest` -> `getInterestedAngle`) toward raw porkchop and return on slot switch, plus health-driven tail elevation (`health` 6 -> 13 -> 20 via `setTailRotation`) | `99f0065173586bed966907dafd19329a2d257097dc328130ab237a2c400c407d` |
| `anim-wolf-angry` | `40` | `39/39` | `53` | Angry `EntityWolf` (`/mob/wolf_angry.png`, red eyes, stiff horizontal tail `0.49 * PI`, `wolfTail.rotateAngleY = 0`) chasing and lunging at a target player | `f3828aa9b3b1da7c8cba8b995c7c3da20875ef893a172ddb1f14becfb24cd8f1` |
| `anim-creeper-fuse` | `40` | `39/39` | `207` | `EntityCreeper` inside 3-block ignition radius (`creeperState = 1`, `timeSinceIgnited` 0..29): body swell (`RenderCreeper.updateCreeperScale`), alternating white `GL_EQUAL` fuse flash (`updateCreeperColorMultiplier`), and tick-30 explosion crater + smoke cloud | `1ebfa3bc6df3e6efa79ecd0ac0602e4d013645c4264b49c04f377ffa787fd654` |
| `anim-spider-climb` | `40` | `39/39` | `44` | Nighttime `EntitySpider` running into and climbing a vertical sandstone wall (`isOnLadder() == isCollidedHorizontally`, `motionY = 0.2`) with leg skittering and glowing eye pass | `4a9b221bb0df2e7b43aa0488110cabf33e0742f2ed064cb64850910298b0a78e` |
| `anim-skeleton-walk` | `40` | `39/39` | `19` | `EntitySkeleton` holding its bow walking under a shaded colonnade (prevents daylight burning): `ModelSkeleton` / `ModelZombie` outstretched arms bobbing + alternating leg stride | `0b95cf7e57cc05238b271287fbcf3ca74f72a915cd5b0c48e4577a684601be32` |
| `anim-zombie-walk` | `40` | `39/39` | `28` | `EntityZombie` walking under a shaded colonnade: `ModelZombie` raised-arm idle wave + alternating leg walk cycle | `e4de5dbf15285b72da286faadeaf163e0f0651943f054097b869ab415b99e460` |
| `anim-ghast-attack` | `40` | `39/39` | `134` | `EntityGhast` waving all 9 tentacles (`ModelGhast`), switching to open red attack face (`dataWatcher 16 == 1` when `attackCounter > 10`, `/mob/ghast_fire.png`) with `RenderGhast` inflation stretch, firing a live `EntityFireball` at tick 20, and returning to neutral face | `78340e580a571d59c1d34dce2e67f29f455c02e93f51a93c4912496ea4c64993` |
| `anim-slime-hop` | `40` | `39/39` | `68` | Size-3 `EntitySlime` hopping (`RenderSlime.scaleSlime`), stretching on takeoff (`field_768_a = 1.0`), squishing flat on landing (`field_768_a = -0.5`), and spawning slime landing particles | `c10a1663b3e7a104c18d4778f7a656ad4f87500b41ed4b019c853cfc5befdebe` |
| `anim-squid-swim` | `40` | `39/39` | `41` | Submerged `EntitySquid` swimming inside a lit underwater basin: full tentacle splay/close cycle (`field_21085_g` / `field_21083_i`) plus body pitch and yaw rotation (`RenderSquid`) | `fe961df2e6cd821b3b91b4497cbdba3bdc3bd4e25ee670c905471c5e96dcafdb` |
| `anim-player-walk-swing` | `40` | `39/39` | `99` | Third-person `EntityOtherPlayerMP` (local `/mob/char.png` holding Diamond Sword) walking via `setPositionAndRotation2` while triggering three 8-tick right-arm sword swings (`swingItem`, `ModelBiped` body twist + arm arc + leg stride) | `5fa814bad377b8519abd83b1ebaf746bf848684f30ba6322eb5a087ac98258b0` |
| `anim-entity-hurt` | `40` | `39/39` | `121` | `EntityCow` taking non-lethal damage (ticks 4 and 24: `RenderLiving` red `GL_EQUAL` hurt overlay + knockback hop + limb jolt) combined with first-person `EntityRenderer.hurtCameraEffect` tilt (`hurtTime = 10`, `attackedAtYaw = 45.0` at tick 18) | `1e4af54ca1a54d0f83683f223893a1c16b47eb7a85f76c1360c4ffc55121730a` |
| `anim-entity-death` | `40` | `39/39` | `98` | `EntityPig` taking lethal damage at tick 4: `RenderLiving` red `GL_EQUAL` overlay + 90-degree death roll-over (`deathTime` 1..20 via `rotateCorpse`), followed at tick 25 by 20 rising `"explode"` death-puff particles and bobbing raw porkchop drops | `814e860dbc270b76ee673f1b7d3047b1020a3ff766cacd9244e0c91860eeb637` |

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
| Wall-clock chunk-mesh build cutoff (`EntityRenderer.renderWorld`) | `updateRenderers` stops when `System.nanoTime()` crosses a frame deadline, leaving partial chunks unbuilt depending on CPU speed. | Drain every dirty `WorldRenderer` explicitly (`updateRenderers(entity, true)` then loop `updateRenderers(entity, false)`) before rendering and after every sequence tick, with `limitFramerate=0`. |
| `RenderGlobal.renderEntitiesStartupCounter = 2` | `loadRenderers()` skips all entity and tile-entity rendering for the first two frames. | Run 2 warmup `renderWorld(partialTicks, 0L)` passes before capturing frames. |
| Cold `EntityRenderer.fogColor1/2` & `TextureFX` state | Fog brightness starts at `0.0F` (black fog) and procedural `TextureWaterFX`/`TextureLavaFX`/`TextureFlamesFX` start flat on tick 0; held item starts lowered (`equippedProgress=0.0F`). | Run deterministic visual warmup ticks (`updateDynamicTextures`, `updateRenderer`, `updateEffects`, `updateClouds`) before still capture or sequence tick 0. |
| Wall-clock animations & holiday splashes | `GuiMainMenu` pulses splash scale from `System.currentTimeMillis() % 1000L` and checks `new Date()`/`Calendar` for holiday overrides; `RenderGlobal` animates overlays via `System.currentTimeMillis()`. | `RenderRewriter` rewrites `System.currentTimeMillis()`, `System.nanoTime()`, and no-arg `new Date()` to `RenderClock` pinned at `2011-07-07T12:00:00Z` (advancing 50 ms per sequence tick) with `Locale.US` and `UTC`. |
| Unseeded `new Random()` & `Math.random()` | `World`, `Entity`, `GuiMainMenu`, `TextureWaterFX`/`LavaFX`/`FlamesFX`, `EntityItem`, etc. draw from unseeded RNGs. | `RenderRewriter` rewrites every no-arg `new Random()` and `Math.random()` in game classes to role-seeded `RenderRandom` (matching `TerrainOracle`/`SavesOracle`). |
| Background HTTP/sync threads (`EntityPlayerSP`, `EntityOtherPlayerMP`, `StatFileWriter`) | Player constructors set `skinUrl` / `playerCloakUrl` triggering `ThreadDownloadImage`; `StatFileWriter` starts `StatsSyncher` threads; `MouseHelper` dereferences `mcCanvas`. | Clear `skinUrl`/`playerCloakUrl`/`cloakUrl`, allocate no-op `StatFileWriter` and `MouseHelper` subclasses without constructors, and never start `SoundManager` or `ThreadDownloadResources`. |
| Vanilla `GLAllocation.deleteTexturesAndDisplayLists()` bug | Beta 1.7.3 flips an empty `IntBuffer` (`limit=0`) before calling `put()`, throwing `BufferOverflowException`. | Reclaim GL objects cleanly by destroying the per-scene EGL context (`eglDestroyContext` / `eglTerminate`) instead of calling `GLAllocation.deleteTexturesAndDisplayLists()`. |
| Cross-scene static game state | `Entity.nextEntityID`, `RenderManager.instance`, `ModelRenderer.compiled` display lists, and `Tessellator.instance` persist across calls in one classloader. | `RenderLauncher` loads each scene inside a fresh `URLClassLoader` with a fresh EGL context, stopping `"Timer hack thread"` and invoking GC between scenes. |

## Limitations & open scope

- **Exact `rgba_sha256` portability:** Raw framebuffer hashes are bit-exact for the pinned software
  stack (`Mesa 26.3.1-arch3.1` / `llvmpipe LLVM 23.1.5` / `LP_NUM_THREADS=1`). Cross-GPU or Vulkan
  reimplementations (Lazuli) should compare against the calibrated `channel_mean`, `hist_*_16`, and
  `luma_grid` thresholds above.
- **Interactive GUI events:** `flow-*` scenes drive button clicks, slot clicks, typing and
  `GuiSlot` selection through the screens' own input methods (see Scene probes). Not driven:
  `GuiSlot` and `GuiAchievements` mouse dragging and the scroll bar, `GuiStats` Blocks and Items
  tabs with counters, the multiplayer-only actions (Leave Bed and Escape in `GuiSleepMP` send a
  `Packet19` through `EntityClientPlayerMP`; `GuiDownloadTerrain.updateScreen` needs a
  `NetClientHandler`; chat and sign packets are only sent in multiplayer), and `GuiUnused`
  (unreachable, above).
- **Per-frame run-loop state:** the twins do not run `Minecraft.run`, so they apply what it does
  before and after each frame that a scene can see: `RenderBlocks.fancyGrass =
  gameSettings.fancyGraphics` and `glEnable(GL_TEXTURE_2D)` before every frame (prepare, still and
  sequence frames), and `Minecraft.displayDebugInfo` (the F3 frame-time chart, tick time 0 on the
  virtual clock) after the frame while `showDebugInfo` is on. Its other per-frame steps either
  already happen in the twins (`World.updatingLighting` is drained after every edit), do nothing
  with these settings (`setPartialTime` with no block damage, the `thirdPersonView` reset inside an
  opaque block, `updateAchievementWindow` with no toast), or have no visible effect (bounding-box
  pools, the sound listener, `Display.update`, `screenshotListener`). Before this,
  `terrain-day-fast` and `opt-sky-clouds-fast` drew the biome-tinted grass side overlay that
  vanilla fast graphics never draws; they were refrozen and `terrain-day-fast` now equals
  `opt-fast-run-loop`. `opt-cave-fast` shows no grass and kept its hash.
- **Audio and network boundaries:** Volume sliders run against a never-constructed `SoundSystem`
  (`sound-boundary`), so the values and labels are evidence but not the sound. `resources/` is
  only walked locally; the HTTP download in `ThreadDownloadResources.run` is not started. The
  connect flow only reaches a refused loopback port.
- **F2:** the key poll (`screenshotListener`) belongs to `Minecraft.run`; the probe calls
  `ScreenShotHelper.saveScreenshot` directly.
- **Multiplayer / online-only render paths:** `RenderPlayer` remote nameplates, `deadmau5` ears,
  downloaded skin/cape HTTP textures (`ImageBufferDownload`), `RenderFish` bobber casting, and
  `MapItemRenderer` live map updates remain outside the offline single-frame scope.
- **Camera motion:** Sequence scenes keep the camera fixed while world ticks and entities advance
  (except for `EntityRenderer.hurtCameraEffect` roll in `anim-entity-hurt`); first-person
  interactive input replay is outside this harness.
