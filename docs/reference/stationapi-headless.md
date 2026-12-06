---
title: StationAPI headless client and inline reload
description: How Worldline boots the StationAPI Beta 1.7.3 client without a window and runs resource and tag reloads inline.
status: stable
since: 2.0
---

# StationAPI headless client and inline reload

Worldline runs the Babric/Fabric (`0.19.3`) + StationAPI (`2.0.0-alpha.6.5`) client
with the first-party probe mod (`loaders/probes/stationapi`, id `worldline 1.0.0`)
without opening any GUI window and without spawning StationAPI background reload threads.

## Windowless Mesa EGL surfaceless boot

The StationAPI client reuses the rendering oracle's Mesa EGL surfaceless JNI bridge
(`oracles/rendering/native/worldline_render_gl.c` and
`worldline.render.bridge.WorldlineGlBridge`) and windowless `org.lwjgl.*` bridge
(`oracles/rendering/gl/`).

- Child processes always unset `DISPLAY`, `WAYLAND_DISPLAY`, and `XAUTHORITY`, set
  `-Djava.awt.headless=true`, and pin Mesa software rendering
  (`LIBGL_ALWAYS_SOFTWARE=1`, `GALLIUM_DRIVER=llvmpipe`, `LP_NUM_THREADS=1`).
- Gradle init scripts remove LWJGL JARs (`lwjgl-*`, `lwjgl_util-*`, `lwjgl-platform-*`)
  from `runClient`'s classpath and prepend the compiled windowless `gl-classes/`.
- `org.lwjgl.opengl.Display.isCreated()` always returns `false` and `Display.create()`
  always throws `LWJGLException`.
- `loaders/stationapi/headless/StationApiAgentBuilder.java` builds the native shim,
  bootstrap JAR (`WorldlineGlBridge` + `StationApiHeadlessHooks`), windowless LWJGL
  classes, and `-javaagent` JAR (`StationApiHeadlessAgent` + `StationApiTransformer`)
  under `.worldline/stationapi-headless/`.
- `StationApiHeadlessAgent` appends the bootstrap JAR to the bootstrap classloader so
  `WorldlineGlBridge` loads `libworldline_render_gl.so` once across both `AppClassLoader`
  and Fabric's `KnotClassLoader`.
- `StationApiTransformer` rewrites bytecode post-Mixin without touching StationAPI or
  Mojang sources:
  - `AppletMain.main`: sets `AppletLauncher.gameDir` and invokes `Minecraft.main`
    through `KnotClassLoader` on `main`, skipping AWT `EventQueue` and `AppletFrame`.
  - `Minecraft.startAndConnect`: instantiates `Minecraft$RunnableMinecraft` with `null`
    AWT `Frame`/`Canvas` and runs `mc.run()` directly on `main`.
  - `Minecraft.init`: replaces `Display.create()` with
    `StationApiHeadlessHooks.createOffscreenContext(Display.isCreated())`, creating the
    854x480 `EGL_PLATFORM_SURFACELESS_MESA` context on `main` and verifying zero window
    creation identically to `RenderNoWindow`.
  - `Minecraft$RunnableMinecraft.handleCrash`, `Mouse.unlockCursor`, and
    `Minecraft.startSessionCheck`: avoid AWT crash panels, null `Component` cursor calls,
    and stray HTTP session-check threads.
  - `Minecraft.stop`: destroys the EGL context cleanly before exit.

Each client process prints the no-window proof line during `Minecraft.init()`:

```text
WORLDLINE_STATIONAPI_NO_WINDOW display_created=0 env_display=unset env_wayland=unset awt_headless=1 x11_wayland_sockets=0 egl_platform=EGL_PLATFORM_SURFACELESS_MESA gl_vendor=Mesa gl_renderer=llvmpipe ...
```

## Inline deterministic resource and tag reload

ModScan identified StationAPI's background reload executors (`Util.createWorker`,
`TagManagerLoader`, `BakedModelManager`, `SpriteLoader`, and `ReloadScreenManager.openEarly`).
`StationApiTransformer` eliminates those background threads from the harness side:

1. `net.modificationstation.stationapi.api.util.Util#createWorker(String)` returns
   `StationApiHeadlessHooks.createInlineWorker(String)` (a direct `AbstractExecutorService`)
   instead of `ForkJoinPool`. Every `CompletableFuture.*Async(..., executor)` in
   `TagManagerLoader`, `BakedModelManager`, `SpriteLoader`, and resource reloaders executes
   synchronously on the calling thread (`main`, id `1`).
2. `net.modificationstation.stationapi.api.client.resource.ReloadScreenManager#openEarly()`
   initializes `ReloadScreenApplicationExecutor.INSTANCE` and `CompositeResourceReload`
   without calling `new SharedDrawable(Display.getDrawable())` or spawning the animated
   reload screen thread (`thread = Optional.empty()`).
3. `ReloadScreenManager#isReloadStarted()` and `#isReloadComplete()` let StationAPI's
   `MinecraftMixin.stationapi_applyReloadsAndWait()` trigger and drain both `data`
   (`TagManagerLoader`) and `assets` (`BakedModelManager`, `SpriteLoader`, `ModTextures`,
   `LanguageManager`) synchronously on `main`, propagating any reload exception via
   `throwException()` and calling `onFinish()`.
4. `TagManagerLoader#reload` entry/exit hooks and `Minecraft.init()` exit verification
   assert `off_thread_tasks=0`, `worker_threads=0`, `reload_screen_threads=0`, and
   `tag_reloads_inline == tag_reloads`, emitting:

```text
WORLDLINE_STATIONAPI_INLINE_RELOAD status=PASS init_thread=main init_thread_id=1 workers=Bootstrap,Main open_early=1 inline_tasks=334 off_thread_tasks=0 tag_reloads=1 tag_reloads_inline=1 reload_screen_threads=0 worker_threads=0
```

## Commands

Run the standalone headless client check:

```text
java -Xmx1g loaders/stationapi/headless/StationApiHeadlessClientCheck.java
```

The StationAPI TestKit adapter (`loaders/stationapi/adapter/`) uses this same headless agent and
first-party probe project (`loaders/probes/stationapi`) for both `m620-stationapi-testkit-driver`
and `b173-stationapi-world-controls-cycle`.
