# Render & GUI oracle (Milestone M6)

The render & GUI oracle executes the real Minecraft Beta 1.7.3 client renderer and GUI stack
strictly offscreen on software Mesa `llvmpipe` with no visible window, no X11 or Wayland display
connection, no wall clock, no background network or audio threads, and deterministically seeded
randomness. It freezes exact raw framebuffer SHA-256 digests and perceptual-tolerant image
statistics (`render-evidence 1`) across **19 canonical scenes** covering Overworld & Nether
terrain, every Beta 1.7.3 block render type, every mob and non-mob entity, the gameplay HUD, and
every core GUI screen.

## Commands

Pinned to JDK 21 (the entry point fails closed on any other feature release):

```text
java -Xmx1g tools/harness/render/RenderOracle.java verify [scene]   # 4 fresh JVMs x all scenes
java -Xmx1g tools/harness/render/RenderOracle.java freeze [scene]   # regenerate evidence/*.evidence
java -Xmx1g tools/harness/render/RenderOracle.java scenes           # list all render-scene 1 scripts
java -Xmx1g tools/harness/render/RenderOracle.java dump [scene]     # write local PNGs to .worldline/render/dump/
```

Every `verify` and `freeze` invocation executes the full scene suite across **4 separate fresh JVM
processes** run sequentially (`-Xmx1g` per child JVM):

1. **official #1** (`OfficialRenderMain`, compiled directly against the untouched official client
   JAR pinned by `artifacts/minecraft-b1.7.3-client.properties`, SHA-256 verified before every run);
2. **official #2** (second independent official JVM proving run-to-run determinism);
3. **mapped #1** (`MappedRenderMain`, compiled against the RetroMCP-recompiled client classes in
   `local/workspaces/b1.7.3/minecraft/bin` plus official non-class resources extracted from the
   verified official client JAR);
4. **mapped #2** (second independent mapped JVM).

Inside each JVM process, every scene executes in its own fresh `RenderLauncher` `URLClassLoader`
and fresh Mesa EGL surfaceless Pbuffer context, so zero static game state (`Entity.nextEntityID`,
`RenderManager.instance`, `ModelRenderer` display lists, `GLAllocation`, `Tessellator`) or OpenGL
state leaks between scenes. All 4 processes must exit `0`, pass the no-window check, produce
`non_black_pixels > 0`, and emit **byte-identical** `render-evidence 1` files matching the
committed frozen evidence under `tools/harness/render/evidence/`.

## Offscreen renderer pin & no-window guarantee

The oracle never loads LWJGL 2.9.4's legacy 2015 `liblwjgl64.so` (which links `libX11` and fails
on JDK 21 due to `libjawt.so` missing `SUNWprivate_1.1`). Instead, `tools/harness/render/gl/`
provides a minimal pure-offscreen `org.lwjgl.*` surface delegating OpenGL 1.1 calls through
`worldline.render.bridge.WorldlineGlBridge` to a small JNI C shim
(`tools/harness/render/native/worldline_render_gl.c`), compiled on demand into the gitignored
`.worldline/render/native/libworldline_render_gl.so` and linked strictly against `-lEGL -lOpenGL`
(zero `libGLX`, zero `libX11`, zero `libwayland` DT_NEEDED entries).

### Pinned environment (enforced in `RenderProcess`)

- `DISPLAY`, `WAYLAND_DISPLAY`, and `XAUTHORITY` are explicitly **removed** from every child JVM
  environment.
- `LIBGL_ALWAYS_SOFTWARE=1`
- `GALLIUM_DRIVER=llvmpipe`
- `LP_NUM_THREADS=1` (single-threaded rasterization for cross-run bit-level determinism)
- `EGL_LOG_LEVEL=fatal`
- `__EGL_VENDOR_LIBRARY_FILENAMES=/usr/share/glvnd/egl_vendor.d/50_mesa.json` (prevents GLVND from
  selecting a host NVIDIA EGL ICD when present)
- `-Djava.awt.headless=true`

### Recorded reference renderer

- **EGL platform:** `EGL_PLATFORM_SURFACELESS_MESA` (`EGL_OPENGL_API`, `EGL_PBUFFER_BIT`
  `854x480` RGBA8 + 24-bit depth, `EGL_CONTEXT_OPENGL_COMPATIBILITY_PROFILE_BIT`)
- **`GL_VENDOR`:** `Mesa`
- **`GL_RENDERER`:** `llvmpipe (LLVM 23.1.5, 256 bits)`
- **`GL_VERSION`:** `4.6 (Compatibility Profile) Mesa 26.3.1-arch3.1`
- **Fixed viewport / UI settings:** `854x480`, `guiScale=2` (`427x240` scaled), `FOV=70` (60 when
  submerged in water), `renderDistance=1` (Normal, 128m far plane with sky/sun/moon/stars/clouds),
  `viewBobbing=false`, `anaglyph=false`, `advancedOpengl=false`, `limitFramerate=0`,
  `showDebugInfo=false` (F3 off).

### Runtime no-window verification (`RenderNoWindow`)

Before and after rendering every scene, each twin process verifies and fails closed if any check
fails:

1. `System.getenv("DISPLAY") == null` and `System.getenv("WAYLAND_DISPLAY") == null`;
2. `java.awt.headless == true` and `GraphicsEnvironment.isHeadless() == true`;
3. `!Display.isCreated()` (and `Display.create()` throws unconditionally);
4. `GL_VENDOR` contains `Mesa` and `GL_RENDERER` contains `llvmpipe`;
5. Kernel socket audit of `/proc/self/fd` cross-referenced with `/proc/net/unix` proves
   `x11_wayland_sockets=0` (zero open UNIX sockets matching `X11` or `wayland`).

## Layout

| Path | Role |
| --- | --- |
| `tools/harness/render/RenderOracle.java` | Standalone JDK 21 JEP 330 entry point |
| `tools/harness/render/native/worldline_render_gl.c` | Minimal Mesa EGL surfaceless + OpenGL JNI shim (compiled on demand into `.worldline/render/native/`) |
| `tools/harness/render/bridge/` | Parent-classloader JNI bridge (`worldline.render.bridge.WorldlineGlBridge`) |
| `tools/harness/render/gl/` | Windowless `org.lwjgl.*` surface (`GL11`, `GLU`, `Display`, `Keyboard`, `Mouse`, `GLContext`, etc.) |
| `tools/harness/render/launcher/` | Per-scene isolated `RenderLauncher` and ASM `RenderRewriter` |
| `tools/harness/render/common/` | Name-independent `RenderGame`, `RenderDriver`, `RenderScene`, `RenderSceneParser`, `RenderStats`, `RenderPng`, `RenderNoWindow`, `RenderClock`, `RenderRandom`, `RenderReflect` |
| `tools/harness/render/mapped/` | RetroMCP-mapped client twin (`MappedRenderGame`, `MappedRenderWorld`, `MappedRenderEntities`, `MappedRenderSupport`, `MappedRenderMain`) |
| `tools/harness/render/official/` | Untouched official-JAR client twin (`OfficialRenderGame`, `OfficialRenderWorld`, `OfficialRenderEntities`, `OfficialRenderSupport`, `OfficialRenderMain`) |
| `tools/harness/render/runner/` | `RenderRunner`, `RenderBuilder`, `RenderProcess` |
| `tools/harness/render/scenes/` | Committed `render-scene 1` scene scripts (19 files) |
| `tools/harness/render/evidence/` | Committed `render-evidence 1` digests and statistics (19 files; zero pixels or PNGs committed) |

## Scene script format (`render-scene 1`)

UTF-8 text with LF endings (`#` starts a comment; blank lines ignored). First non-comment line must
be `render-scene 1`.

| Directive | Arguments / meaning |
| --- | --- |
| `name` | Scene identifier (matches `<name>.scene`) |
| `world` | `overworld` (dim 0), `nether` (dim -1), `flat` (dim 0 flattened showcase stage), or `none` |
| `seed` | Signed 64-bit world seed (default `17320110707`) |
| `preload` | Chunk preload radius around camera chunk (loaded in `(cx outer, cz inner)` order) |
| `camera` | `x y z yaw pitch` (`y` is feet altitude or `~offset` above surface `getHeightValue`) |
| `graphics` | `fancy` (`fancyGraphics=true, ambientOcclusion=true`) or `fast` (`false, false`) |
| `render-distance` | `0` (Far), `1` (Normal, default), `2` (Short), `3` (Tiny) |
| `gui-scale` | `1` (Small), `2` (Normal, default), `3` (Large) |
| `time` | World time-of-day ticks (e.g. `1500` day, `6000` noon, `14800` moonlit night) |
| `weather` | `clear`, `rain`, or `thunder` |
| `partial-ticks` | Explicit partial tick float passed to `updateCameraAndRender` (default `0.0`) |
| `ticks` | Visual warmup ticks (`updateDynamicTextures`, `updateRenderer`, `updateEffects`, `updateClouds`) |
| `screen` | `none`, `main-menu`, `options`, `pause`, `inventory`, `crafting`, `furnace`, `chest`, `death` |
| `hide-gui` | `0` (show HUD) or `1` (F1 hide HUD) |
| `health` / `air` | Player health (`0..20`) and air ticks (`0..300`) |
| `armor` | `helmetId chestId legsId bootsId` (`0` = empty) |
| `held` / `hotbar` / `inv` | Selected hotbar slot (`0..8`) and item stacks (`slot itemId count damage`) |
| `chest-item` / `furnace-item` / `craft-item` | Container slot contents for GUI scenes |
| `furnace-state` | `burnTime currentItemBurnTime cookTime` for `screen furnace` |
| `fill` / `block` | World block edits (`x1 y1 z1 x2 y2 z2 id meta` / `x y z id meta`) |
| `sign` | `x y z standing\|wall meta line1\|line2\|line3\|line4` |
| `spawner` | `x y z mobId` |
| `mob` | `type x y z yaw [k=v,...]` (`color=`, `size=`, `saddle=`, `tamed=`, `sitting=`) |
| `drop` | `itemId count damage x y z` |
| `minecart` / `boat` / `arrow` / `painting` | Non-mob entity showcase directives |

## Evidence format (`render-evidence 1`) and tolerance statistics

Each committed `tools/harness/render/evidence/<scene>.evidence` file stores metadata, exact raw
framebuffer digest, and perceptual-tolerant statistics (never raw pixels or PNGs):

- `rgba_sha256`: exact SHA-256 of the `854 * 480 * 4 = 1,639,680` raw RGBA bytes returned by
  `glReadPixels(0, 0, 854, 480, GL_RGBA, GL_UNSIGNED_BYTE, buf)` with `GL_PACK_ALIGNMENT=1`.
- `non_black_pixels`: count of pixels with `(R | G | B) != 0` (must be `> 0`).
- `channel_mean`: arithmetic mean of R, G, B, A across all `409,920` pixels (`%.4f`).
- `hist_r_16`, `hist_g_16`, `hist_b_16`, `hist_a_16`: 16-bin histograms (`value >> 4`, bins
  `0..15`, each summing to `409,920`) for distribution/EMD comparison across differing GPUs or
  reimplementations.
- `luma_grid 32 18`: downsampled `32x18` (16:9) visual top-to-bottom grid of rounded BT.601 cell
  luminances `(77 * R + 150 * G + 29 * B) >> 8` (`0..255`), enabling spatial structural comparison
  with per-cell tolerance in Lazuli.

Note: Beta 1.7.3 clears color alpha to `0.0F` (`EntityRenderer.updateFogColor`). `rgba_sha256` and
`hist_a_16` record the authentic GL alpha channel verbatim, while local-only `dump` PNGs under
`.worldline/render/dump/` are written as opaque `TYPE_INT_RGB` images matching desktop swapchain
presentation.

## Scene suite and frozen digests (19 scenes)

| Scene | Category | Coverage | Non-black px | Frozen `rgba_sha256` |
| --- | --- | --- | --- | --- |
| `terrain-day-fancy` | Terrain | Overworld Forest + lake, day, fancy leaves, 3D clouds, AO, vignette | `407688` | `4b1b16a666878698ee06a3e88b718ac751d3bfaccc9f205c673c9e47b85461ed` |
| `terrain-day-fast` | Terrain | Exact same view as fancy with opaque leaves, 2D clouds, AO off, no vignette | `407688` | `a8cef685d2e6ccfa3f0a307bc909a850b8a5883e3dc8adf91300f88703582f66` |
| `terrain-night` | Terrain | Night sky (`time=14800`), full Moon (North in Beta 1.7.3), stars, night clouds | `407688` | `9e5e5e3a0419353d9bc76cfa8ac7de453967368537fa8d38eb6ca3ad836e63db` |
| `terrain-rain` | Terrain | Forest rainstorm (`weather=rain`), rain curtains, splash particles, darkened sky | `407688` | `f7f11497137a6ea5a72d453379f6aeb7761c37bce86ebf485898c1d61be7b899` |
| `terrain-underwater` | Terrain | Submerged lakebed (sand, clay, gravel, glowstone, mossy cobble), blue fog, FOV 60 | `407200` | `3039d592b72c38cabd402bff4600544228dca3a218103e6e86f7a2d0e67d3c37` |
| `terrain-nether` | Terrain | Nether (`dim=-1`), lava sea, lava falls, netherrack, soul sand, glowstone, fire, red fog | `407688` | `a57b3a8a629b3be5e8738a4abf5940eb8a0720abf2aa8dc5725c65bbf235564c` |
| `blocks-showcase` | Blocks | All Beta 1.7.3 render types 0..17 (cubes, crosses, torches, fire, fluids, redstone, crops, doors, ladder, rails, stairs, fences, lever, cactus, bed, repeaters, retracted/extended pistons) + standing/wall signs with text & mob spawner | `409379` | `a3f6644af9e26f0c094b3eadbd5e5ee70757e4e05fe2c21b9c0e4126b725e60b` |
| `entities-passive` | Entities | Pig (plain + saddled), Sheep (white + red), Cow, Chicken, Squid (in open water pool), Wolf (tamed) | `409825` | `422824c3ab2cbf0090540e1f183f12e730d6c2d60f7d8f922e46e4961c436daf` |
| `entities-hostile` | Entities | Zombie, Skeleton (with bow), Spider, Creeper, Slime (size 2), PigZombie (with golden sword), Ghast | `409783` | `5e567c91c8e418926b562335cc9d9677886700c0dad238c98db7f084b3426f91` |
| `entities-objects` | Entities | Dropped items (3D block, sword, golden apple, wool), Minecarts (rideable/chest/furnace), Boat, Arrow, Paintings (`Kebab`, `Creebet`, `SkullAndRoses`) | `409880` | `65cf3be1197f4d7fe3ddb9215c425d44d16704844e1d80f18241864817b08ce4` |
| `hud-gameplay` | HUD | Hearts (`13/20`, full+half+empty), armor bar, air bubbles (`180/300`), 9-slot hotbar with counts & durability bar, held Diamond Sword (F3 off) | `406136` | `0f67cec234caa19c25f908868122412f93ea68061b9e6167dcaeb1f2be99ab2c` |
| `gui-main-menu` | GUI | `GuiMainMenu` with logo, buttons, deterministic splash (`Jag känner en bot!`) | `402832` | `ea818198a1cfc1fc5e5e128ce6cd46dbaec6e8b36fb05fa84deaf34b552b19fe` |
| `gui-options` | GUI | `GuiOptions` sliders, toggles, Video Settings, Controls, Done | `397704` | `40d19901aa835d0d669807e076985528423a19b8eac017a788dc190285c4005a` |
| `gui-pause` | GUI | `GuiIngameMenu` over live world ("Game menu", Back to game, Achievements, Statistics, Options, Save and quit) | `402832` | `160af3d95ef7d43cefbd79a918a32c1782e24e8d4094459924c881935e796e0d` |
| `gui-inventory` | GUI | `GuiInventory` with 3D diamond-armored player model, armor slots, animated compass/clock, durability bars | `398780` | `c911618d27a42959ef18f482aee0cd4ec2f94c4f81e729121781da3e0b16fc69` |
| `gui-crafting` | GUI | `GuiCrafting` with active 3x3 Diamond Pickaxe recipe and computed output slot | `407240` | `0776b3e3955f5c9dccbb49ca5fe8ee2e9a1a41b947c0e7ab8ca5e14a4ba58b95` |
| `gui-furnace` | GUI | `GuiFurnace` with active burn flame (`1200/1600`), cook progress arrow (`135`), iron ore/coal/ingots | `407240` | `f2ad4a5317fa679ca019da3bd7a3bdfb529c899d057c4ca7a099d45155455a5c` |
| `gui-chest` | GUI | `GuiChest` with 27-slot chest contents (blocks, damaged tools, dyes, wool, disc, golden apple, TNT) | `407004` | `2557acea0416ed01a4711cd9a2c1936ab2c2ba255ea09240b2dc665129fa7605` |
| `gui-death` | GUI | `GuiGameOver` over tilted death camera with red gradient, `"Game over!"`, `"Score: &e0"` | `406432` | `52db77a1aa0590e24604529808ff7f5e6f7c2f1fc24324770f3e2448216f97a0` |

## Determinism hazards encountered and fixed

| Hazard | Root cause in Beta 1.7.3 / host stack | Resolution |
| --- | --- | --- |
| LWJGL 2.9.4 native binary incompatible with JDK 21 | Prebuilt 2015 `liblwjgl64.so` requires `libjawt.so@SUNWprivate_1.1` (removed after JDK 8) and links `libX11`. | Replaced with minimal offscreen `org.lwjgl.*` bridge + JNI shim (`worldline_render_gl.c`) linked strictly to `-lEGL -lOpenGL`. |
| GLVND NVIDIA ICD auto-selection | Hosts with both NVIDIA and Mesa EGL ICDs can select `libEGL_nvidia.so.0` under default GLVND discovery. | Pin `__EGL_VENDOR_LIBRARY_FILENAMES=/usr/share/glvnd/egl_vendor.d/50_mesa.json` alongside `LIBGL_ALWAYS_SOFTWARE=1`, `GALLIUM_DRIVER=llvmpipe`, `LP_NUM_THREADS=1`. |
| Multi-threaded llvmpipe floating-point non-determinism | Parallel llvmpipe rasterizer threads can vary accumulation order across runs. | Pin `LP_NUM_THREADS=1` in every child JVM. |
| Wall-clock chunk-mesh build cutoff (`EntityRenderer.renderWorld`) | `updateRenderers` stops when `System.nanoTime()` crosses a frame deadline, leaving partial chunks unbuilt depending on CPU speed. | Drain every dirty `WorldRenderer` explicitly (`updateRenderers(entity, true)` then loop `updateRenderers(entity, false)`) before rendering, with `limitFramerate=0`. |
| `RenderGlobal.renderEntitiesStartupCounter = 2` | `loadRenderers()` skips all entity and tile-entity rendering for the first two frames. | Run 2 warmup `renderWorld(partialTicks, 0L)` passes before the single captured `updateCameraAndRender(partialTicks)` frame. |
| Cold `EntityRenderer.fogColor1/2` & `TextureFX` state | Fog brightness starts at `0.0F` (black fog) and procedural `TextureWaterFX`/`TextureLavaFX`/`TextureFlamesFX` start flat on tick 0; held item starts lowered (`equippedProgress=0.0F`). | Run deterministic visual warmup ticks (`updateDynamicTextures`, `updateRenderer`, `updateEffects`, `updateClouds`) with zero world simulation ticks. |
| Wall-clock animations & holiday splashes | `GuiMainMenu` pulses splash scale from `System.currentTimeMillis() % 1000L` and checks `new Date()`/`Calendar` for holiday overrides; `RenderGlobal` animates overlays via `System.currentTimeMillis()`. | `RenderRewriter` rewrites `System.currentTimeMillis()`, `System.nanoTime()`, and no-arg `new Date()` to `RenderClock` pinned at `2011-07-07T12:00:00Z` with `Locale.US` and `UTC`. |
| Unseeded `new Random()` & `Math.random()` | `World`, `Entity`, `GuiMainMenu`, `TextureWaterFX`/`LavaFX`/`FlamesFX`, `EntityItem`, etc. draw from unseeded RNGs. | `RenderRewriter` rewrites every no-arg `new Random()` and `Math.random()` in game classes to role-seeded `RenderRandom` (matching `TerrainOracle`/`SavesOracle`). |
| Background HTTP/sync threads (`EntityPlayerSP`, `StatFileWriter`) | `EntityPlayerSP` sets `skinUrl` triggering `ThreadDownloadImage`; `StatFileWriter` starts `StatsSyncher` threads; `MouseHelper` dereferences `mcCanvas`. | Clear `skinUrl`/`playerCloakUrl`, allocate no-op `StatFileWriter` and `MouseHelper` subclasses without constructors, and never start `SoundManager` or `ThreadDownloadResources`. |
| Vanilla `GLAllocation.deleteTexturesAndDisplayLists()` bug | Beta 1.7.3 flips an empty `IntBuffer` (`limit=0`) before calling `put()`, throwing `BufferOverflowException`. | Reclaim GL objects cleanly by destroying the per-scene EGL context (`eglDestroyContext` / `eglTerminate`) instead of calling `GLAllocation.deleteTexturesAndDisplayLists()`. |
| Cross-scene static game state | `Entity.nextEntityID`, `RenderManager.instance`, `ModelRenderer.compiled` display lists, and `Tessellator.instance` persist across calls in one classloader. | `RenderLauncher` loads each scene inside a fresh `URLClassLoader` with a fresh EGL context, stopping `"Timer hack thread"` and invoking GC between scenes. |

## Limitations & scope

- **Exact `rgba_sha256` portability:** Raw framebuffer SHA-256 hashes are bit-exact for the pinned
  software stack (`Mesa 26.3.1-arch3.1` / `llvmpipe LLVM 23.1.5` / `LP_NUM_THREADS=1`). Upgrading
  Mesa or LLVM may shift sub-LSB rasterization or transcendental rounding; in that case re-freeze
  on the new Mesa pin or compare cross-implementation outputs (such as Lazuli) using the
  perceptual-tolerant `hist_*_16`, `channel_mean`, and `32x18` `luma_grid` statistics.
- **Audio & networking:** `SoundManager` is left uninitialized (`loaded=false`) and no multiplayer
  socket or resource downloader is started.
- **Static scene snapshots:** Each scene captures a deterministic single frame at an explicit
  `partial-ticks` value after deterministic visual warmup, rather than real-time interactive input
  recording.
