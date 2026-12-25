---
title: Client simulation seams
description: The sound and AWT boundaries that the client cases record.
status: stable
since: 2.0
---

# Client simulation seams

Part of [Client simulation](../client-simulation.md).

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
| `sound-steps-diagonal` | Diagonal steps over natural ground, then the world is left and joined again | `3dd46ed21717d0170dba67fce97afbc9427bb1af9107958e23e54917f2fa8a2a` |
| `sound-chased` | A zombie that hears and follows the walking player | `ec28501dc3afd8d5a44c5200530ac9bb9fc2c21f7971306c4a14b937712f4993` |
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
