---
title: Screenshots and renders
description: Render game frames headlessly on the official client, check them against the frozen evidence, compare two frames pixel by pixel, and accept a new frame.
status: stable
since: 2.0
order: 1
---

# Screenshots and renders

Worldline renders frames with the real Beta 1.7.3 client, offscreen, on the software Mesa
`llvmpipe` driver: no window, no display connection, no wall clock. A frame is evidence like a
trace: the official and mapped clients render it twice each and all four must be byte-identical.
This page runs a render through Playtest, captures frames as images, compares two frames and
accepts a new one.

```text
scene file ──▶ 4 fresh JVMs ──▶ framebuffer ──▶ render-evidence ──▶ compare ──▶ freeze
render-scene    official x2,      offscreen       hashes, histograms,    exact hash,      evidence/
                mapped x2         Mesa llvmpipe   luma grid, regions     or criteria      reviewed
```

## 1. Pick a scene

A scene is a `render-scene 1` file under `tools/harness/render/scenes/`: world, camera, time,
weather, graphics options, an open screen and the items or mobs to show.

```bash
java -Xmx1g tools/harness/render/RenderOracle.java scenes
```

```text
Render oracle scenes (244):
  anim-achievements-drag   world=flat      graphics=fancy time=3000  sequence=(ticks=24 step=1 partials=0.0,0.5)
  anim-block-break         world=flat      graphics=fancy time=3000  sequence=(ticks=10 step=1 partials=0.0)
  ...
```

```text title="tools/harness/render/scenes/gui-main-menu.scene"
render-scene 1
name gui-main-menu
world none
graphics fancy
gui-scale 2
partial-ticks 0.0
ticks 1
screen main-menu
```

The directives are in [rendering](../../../reference/rendering.md#scene-script-formats-render-scene-1-and-render-scene-2).

## 2. Run it as a scenario

```text title="cases/main-menu.wlscenario"
worldline-scenario 2
# Renders the committed main-menu scene on the official and mapped clients, offscreen.
name main-menu
domain rendering
scene gui-main-menu
observe line-prefix resolution 854 480
observe contains no_window display_created=0
observe line-prefix rgba_sha256 ea818198a1cfc1fc5e5e128ce6cd46dbaec6e8b36fb05fa84deaf34b552b19fe
```

```bash
worldline testkit run cases/main-menu.wlscenario --root=/path/to/Worldline \
  --out=build/main-menu.evidence
```

```text
WORLDLINE_TESTKIT_RUN=PASS
scenario=main-menu
game=b1.7.3
variant=vanilla
domain=rendering
mode=twins
compiled.format=render-scene 1
compiled.sha256=81cdfeefbb95631d46fd1512fe3f5dc321410d1df865cbc17f04ba909897c492
baseline.sha256=4b898360015e1fe90485e07ac954dbc18bc84ca3fd5986fc5fe0d7031c8d53a1
actual.sha256=4b898360015e1fe90485e07ac954dbc18bc84ca3fd5986fc5fe0d7031c8d53a1
duration.ms=440820
summary=official-twins agreed
worldline-diff 2
domain=rendering
status=MATCH
expected.label=official-twins
actual.label=official-twins
```

The render recorder ran the scene in four fresh JVMs, twice on the untouched official client
and twice on the mapped client, and all four frames were byte-identical. The three observations
then held on the evidence.

The run renders the committed scene named by `scene`. A rendering scenario's own options and
`step` lines go into the compiled `render-scene 1` text (see `worldline testkit compile`) but the
official run does not read them: to render a new scene, add its file under
`tools/harness/render/scenes/` first.

## 3. Read the evidence

```text title="build/main-menu.evidence (excerpt)"
render-evidence 1
scene gui-main-menu
resolution 854 480
egl_platform EGL_PLATFORM_SURFACELESS_MESA
gl_renderer llvmpipe (LLVM 23.1.5, 256 bits)
client_jar_sha256 af1fa04b8006d3ef78c7e24f8de4aa56f439a74d7f314827529062d5bab6db4c
no_window display_created=0 env_display=unset env_wayland=unset awt_headless=1 x11_wayland_sockets=0
rgba_sha256 ea818198a1cfc1fc5e5e128ce6cd46dbaec6e8b36fb05fa84deaf34b552b19fe
non_black_pixels 402832
channel_mean r=53.1442 g=45.5959 b=39.3982 a=255.0000
hist_r_16 19180 167768 136259 4927 284 8226 31112 10400 898 0 22542 1282 0 0 3908 3134
luma_grid 32 18
```

| Line | Meaning |
| --- | --- |
| `rgba_sha256` | Hash of the raw framebuffer; equal hashes mean identical frames |
| `non_black_pixels` | Must be above 0, or the run fails |
| `channel_mean`, `hist_*_16` | Per-channel mean and 16-bucket histograms |
| `luma_grid W H` | Mean luminance of each cell of a W by H grid, one row per line |
| `no_window ...` | Proof that no window or display was used |
| `roi`, `blobs` | Region statistics for the scene's `roi` and `blobs` directives |

## 4. Capture images

```bash
java -Xmx1g tools/harness/render/RenderOracle.java dump gui-main-menu
```

```text
Dumped 1 scene(s) under /path/to/Worldline/.worldline/render/dump
  gui-main-menu rgba=ea818198a1cfc1fc5e5e128ce6cd46dbaec6e8b36fb05fa84deaf34b552b19fe non_black=402832 png=/path/to/Worldline/.worldline/render/dump/gui-main-menu.png
```

`dump` renders the scene once on the official client and writes an 854 by 480 PNG. The `rgba`
hash is the frozen one: the image is the evidence frame. It holds game textures, so keep it out
of Git and out of public bug reports.

## 5. Compare two frames

Compare two evidence files field by field:

```bash
worldline testkit diff rendering expected.evidence actual.evidence
```

The first divergence names the frame and the field (`rgba_sha256`, `luma_grid[row]`, a histogram
bucket). To see where two images differ, put both in a Playtest report. It embeds the expected
frame, the observed frame and a heat map of every changed pixel:

```bash
python3 -B tools/replay/playtest_report.py --out build/frames \
  --frame b1.7.3 vanilla renderMainMenu expected.png observed.png
```

With an observed image whose top-left 80 by 40 pixels differ by 15 in each color channel, the
report fails (exit `3`) and records:

```json title="build/frames/report.json (check)"
{"case": "renderMainMenu", "status": "failed", "source": "render comparison",
 "detail": "3200 pixels differ",
 "frame": {"expectedSize": [854, 480], "observedSize": [854, 480],
           "changedPixels": 3200, "maxChannelDifference": 15}}
```

The frame label must look like a method name (`renderMainMenu`, `RenderGlobal.renderSky`).

## 6. Know the criteria

A renderer that is not the official one (Lazuli on Vulkan, for example) never matches
`rgba_sha256`. Worldline accepts its frame when it passes all six whole-frame gates (mean,
histogram L1 and EMD, luma L1, L2 and max) and every region criterion of the scene. The
thresholds, the measured noise floor and the defects each criterion catches are in
[visual acceptance criteria](../../../reference/rendering.md#visual-acceptance-criteria).

## 7. Accept a new frame

```bash
java -Xmx1g tools/harness/render/RenderOracle.java freeze gui-main-menu
```

`freeze` renders the scene on all four JVMs again and rewrites its evidence under
`tools/harness/render/evidence/`. Commit it with an `Evidence-Change: <why>` trailer; the gate
checks the evidence hash.

## Screenshots in Java specs

`context.screenshot(name)` captures the current UI as a `GameUiImage`, attaches `<name>.ppm`, and
returns the image, which compares with `image.difference(expected).within(pixels, delta)`. It
needs a runtime whose UI declares the `SCREENSHOT` capability. The built-in runtimes do not, so
on them the call fails with `E2302 UI capability unavailable: SCREENSHOT`; use the render recorder
for frames.
