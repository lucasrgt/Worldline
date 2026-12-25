---
title: Client simulation in a real window
description: Cases that open the game window on a private display, with their evidence.
status: stable
since: 2.0
---

# Client simulation in a real window

Part of [Client simulation](../client-simulation.md).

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
| `basics` | `2e9b2ad1e89eea46de44c9acda12c02dd4c4e9cff22f259debfb8a8cc96be142` | `renders=`, `threads` |
| `feel-steps` | `fb7957050b83956aca913d4fdc01b6ed936dc18395433ae5b310046b4d33d4f4` | `renders=`, `snd music=`, `ach`, `threads` |
| `perc-music-items` | `4dd41f92f712f5db8df9bb0123deaab23884bc4f8db8f0f808d6883e52016dcb` | `renders=`, `snd music=`, `ach`, `threads` |
| `perc-mobs` | `9f9862f7483d1a1ff05e78accfb68a9ae555dc4e10a7baf096dfd1924c32f979` | `renders=`, `ach`, `threads` |
| `perc-world` | `59d827afa58308f5f40af042e49de035a3aa6b8e7a032cd4c093de63ade000b9` | `renders=`, `ach`, `threads` |
| `feel-hud-bed` | `9e59f0d735eb294c59e2724033dfcdf52cc311fcb651d16d76990a7940d034d1` | `renders=`, `ach`, `threads` |
| `feel-weather-portal` | `613e954e0adc67c9f44efcc5e4b9a540f4ef68737e191df98a7db27232160ac7` | `renders=`, `ach`, `threads` |
| `feel-hazards` | `fd7e612481d9c1cf277b02dd1e0ead333951b3a4b998a55afd1e808b2ae8b2db` | `renders=`, `ach`, `threads` |
| `cov-mobs-anim` | `5f3778a9da27dc3f2d41c5825dd827141f735d6eb9ca0f1f7086cbaa86ef2b2b` | `renders=`, `ach`, `threads` |
| `gui` | `6b3bbb92615281a5ba29a0c71e09613cf1870f077faf1a1059c3a02368167b86` | `renders=`, `threads` |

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
| `sound-variants` | window script, trace 4, 640 ticks: step variants, digging, door, menu click, fall, mob voices | `edeeda5dad9dae6a25db939e079c4b81a5c7a1d575592e400ac0bd05ae4c27a1` |
| `music-f3` | window script, trace 2, 400 ticks: music choice, playing stream, F3 text, turns | `942248680a6d562c96ec5c1f7bdc84167be32e9cf6380bab4b8cdd93f8486cc3` |
| `basics` | headless `basics` script | `2e9b2ad1e89eea46de44c9acda12c02dd4c4e9cff22f259debfb8a8cc96be142` |
| `feel-steps` | headless `feel-steps` (music starts on tick 4) | `fb7957050b83956aca913d4fdc01b6ed936dc18395433ae5b310046b4d33d4f4` |
| `perc-music-items` | headless `perc-music-items` (music on tick 31, records `none`) | `4dd41f92f712f5db8df9bb0123deaab23884bc4f8db8f0f808d6883e52016dcb` |
| `perc-mobs` | headless `perc-mobs` | `9f9862f7483d1a1ff05e78accfb68a9ae555dc4e10a7baf096dfd1924c32f979` |
| `perc-world` | headless `perc-world` | `59d827afa58308f5f40af042e49de035a3aa6b8e7a032cd4c093de63ade000b9` |
| `feel-hud-bed` | headless `feel-hud-bed` | `9e59f0d735eb294c59e2724033dfcdf52cc311fcb651d16d76990a7940d034d1` |
| `feel-weather-portal` | headless `feel-weather-portal` | `613e954e0adc67c9f44efcc5e4b9a540f4ef68737e191df98a7db27232160ac7` |
| `feel-hazards` | headless `feel-hazards` | `fd7e612481d9c1cf277b02dd1e0ead333951b3a4b998a55afd1e808b2ae8b2db` |
| `cov-mobs-anim` | headless `cov-mobs-anim` | `5f3778a9da27dc3f2d41c5825dd827141f735d6eb9ca0f1f7086cbaa86ef2b2b` |
| `gui` | headless `gui` (XTest slot clicks, 5675 ticks) | `6b3bbb92615281a5ba29a0c71e09613cf1870f077faf1a1059c3a02368167b86` |
| `startup-crash` | window script, trace 2, 3 ticks: `PanelCrashReport`, `CanvasMojangLogo`, `MinecraftImpl`/`MinecraftAppletImpl` crash & applet lifecycle | `aca874dc9c617de03242a72be5f66344b037f26624069cda0f6b63a4be01fe5f` |
| `resources` | sound manifest of the local resource set | `d785f86a66f8975b34413b49e01c0f57fbd30aaae09b002d8eb2034c5ad1f08c` |

`sound-variants` covers the step variants of nine materials walked twice, digging and breaking
stone, glass and sand, a door, the pause-menu click, fall damage and five mob voices.
`music-f3` covers the music choice (`calm1.ogg` of 3, `next=13948`), the stream holding the
countdown, and the F3 text through two F3 toggles and mouse turns of up to 900 pixels.

Limits of the mode: `render none`, `trace 5` and `rejoin` scripts are refused (the real loop always
draws; the stats files and the menu clicks of `rejoin` stay headless). The pool generators are
seeded by role as headless (`SoundPool` and `SoundManager` get 0), so the first music choice is
always the same track; a player's client seeds them from the time. One track per run is chosen,
since a playing track holds the countdown for minutes.
