---
title: Subsystem census
description: Bytecode-derived census of Minecraft Beta 1.7.3 client and server subsystems, evidence coverage, and prioritized gaps.
status: stable
since: 2.0
---

# Subsystem census

Worldline tracks every major client and server subsystem in official Minecraft Beta 1.7.3 through a
bytecode-derived ledger at `tools/harness/subsystems/census.tsv`. A pure-Java JVMS class-file
reader (`tools/harness/subsystems/SubsystemClassFile.java`) reads the untouched official client and
dedicated-server JARs directly, resolves obfuscated symbols to readable RetroMCP names through
`local/workspaces/b1.7.3/conf/mappings.tiny`, and checks 1-to-1 completeness against `census.tsv`
on every `java tools/harness/Gate.java` run.

## Methodology

1. **Official JAR bytecode is the source of truth.** Every item in `census.tsv` is extracted from
   class hierarchies, fields, methods, constant-pool string literals, and JVM instructions in
   `local/artifacts/minecraft-b1.7.3-client.jar` and `local/artifacts/minecraft-b1.7.3-server.jar`.
2. **<!-- worldline:value subsystems.kinds -->10<!-- /worldline:value --> subsystem kinds:**
   - `gui-screen`: every `GuiScreen` subclass in the client JAR (<!-- worldline:value subsystems.kind.gui-screen.total -->29<!-- /worldline:value -->).
   - `game-setting`: every `EnumOptions` constant, `KeyBinding` field, persisted `options.txt`
     string field, and `Minecraft.runTick` boolean toggle on `GameSettings` (<!-- worldline:value subsystems.kind.game-setting.total -->29<!-- /worldline:value -->).
   - `renderer`: every `Render*` and `*Renderer*` class in `net/minecraft/` plus every
     `RenderBlocks.renderBlockByRenderType` dispatch type `0..17` (<!-- worldline:value subsystems.kind.renderer.total -->65<!-- /worldline:value -->).
   - `particle`: every `EntityFX` subclass plus every particle name dispatched in
     `RenderGlobal.spawnParticle` or passed to `World.spawnParticle` across client and server (<!-- worldline:value subsystems.kind.particle.total -->31<!-- /worldline:value -->).
   - `sound`: every sound identifier passed to `playSoundEffect`, `playSoundAtEntity`, `playSound`,
     `playSoundFX`, `BlockNote.playBlock` instruments, `StepSound*`, `ItemRecord`, `EntityLiving`
     voice getters, and `SoundManager.playRandomMusicIfReady` across client and server (<!-- worldline:value subsystems.kind.sound.total -->72<!-- /worldline:value -->).
   - `texture-fx`: every `TextureFX` subclass in the client JAR (<!-- worldline:value subsystems.kind.texture-fx.total -->8<!-- /worldline:value -->).
   - `overlay`: every HUD, camera, fog, weather, block-highlight, and first-person overlay in
     `GuiIngame`, `ItemRenderer`, `EntityRenderer`, `GuiAchievement`, and `RenderGlobal` (<!-- worldline:value subsystems.kind.overlay.total -->24<!-- /worldline:value -->).
   - `achievement-stat`: every `Achievement` in `AchievementList` and every scalar `StatBase` and
     `StatBase[]` family in `StatList` (<!-- worldline:value subsystems.kind.achievement-stat.total -->43<!-- /worldline:value -->).
   - `client-file`: every file or directory constructed via `java.io.File`, stream, reader/writer,
     or `RandomAccessFile` in the client JAR (<!-- worldline:value subsystems.kind.client-file.total -->18<!-- /worldline:value -->).
   - `server-periodic`: core tick-loop stages called from `MinecraftServer.doTick`, `World.tick`,
     `World.doRandomUpdateTicks`, and `ServerConfigurationManager.sendPlayerToOtherDimension`, plus
     every server `Block*.updateTick`, `TileEntity*.updateEntity`, and `Entity*.onUpdate` /
     `onLivingUpdate` override (<!-- worldline:value subsystems.kind.server-periodic.total -->72<!-- /worldline:value -->).
3. **Evidence statuses:**
   - `COVERED`: frozen Worldline oracle evidence directly exercises and checks the item's behavior.
   - `PARTIAL`: frozen evidence covers only a static frame without interaction/animation, only a
     subset of branches/variants, or only server-side wire emission without client perception.
   - `UNCOVERED`: no frozen Worldline evidence exercises the item (`evidence=none`).
4. **Gate enforcement and shrink-only ratchet:**
   - `SubsystemCensusCheck` validates `census.tsv` schema, deterministic ordering, existence of every
     cited evidence path, 1-to-1 completeness against official JAR bytecode when local inputs are
     present, and exact agreement with `quality/subsystem-uncovered-baseline.properties`.
   - `uncovered.total` and every per-kind `uncovered.<kind>` count may only shrink. Adding new
     frozen evidence lowers the baseline in the same change; leaving a bytecode item unlisted or
     raising any uncovered count fails the gate.

### CLI commands

```text
java -Xmx1g -cp .worldline/gate/classes SubsystemCensus --summary
java -Xmx1g -cp .worldline/gate/classes SubsystemCensus --verify
java -Xmx1g -cp .worldline/gate/classes SubsystemCensus --generate
java -Xmx1g -cp .worldline/gate/classes SubsystemCensus --dump
```

## Coverage summary

Snapshot verified against official Beta 1.7.3 client and server JARs: **<!-- worldline:value subsystems.total -->391<!-- /worldline:value --> items total**
(**<!-- worldline:value subsystems.covered -->375<!-- /worldline:value --> COVERED**, **<!-- worldline:value subsystems.partial -->13<!-- /worldline:value --> PARTIAL**, **<!-- worldline:value subsystems.uncovered -->3<!-- /worldline:value --> UNCOVERED**).

| Kind | Total | COVERED | PARTIAL | UNCOVERED | Primary evidence today |
| --- | ---: | ---: | ---: | ---: | --- |
| `gui-screen` | <!-- worldline:value subsystems.kind.gui-screen.total -->29<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.gui-screen.covered -->27<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.gui-screen.partial -->1<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.gui-screen.uncovered -->1<!-- /worldline:value --> | `render/evidence/gui-*.evidence` frames, `render/evidence/flow-*.evidence` clicks and widget dumps, `clientstep/evidence/gui.script`, the connect-mode scripts in `clientstep/evidence/connect/` |
| `game-setting` | <!-- worldline:value subsystems.kind.game-setting.total -->29<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.game-setting.covered -->27<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.game-setting.partial -->2<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.game-setting.uncovered -->0<!-- /worldline:value --> | `flow-options-*` cycles and `options.txt`, `opt-*` frames, `client-options.evidence`, `clientstep/evidence/settings-keys.script` |
| `renderer` | <!-- worldline:value subsystems.kind.renderer.total -->65<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.renderer.covered -->63<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.renderer.partial -->1<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.renderer.uncovered -->1<!-- /worldline:value --> | `render/evidence/*.evidence`, the `render-scene 2` `anim-*` sequences, `b173-native-{entity,special-world,tile-entity}-render-cycle`, `m703` |
| `particle` | <!-- worldline:value subsystems.kind.particle.total -->31<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.particle.covered -->27<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.particle.partial -->4<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.particle.uncovered -->0<!-- /worldline:value --> | `client-trace 4` `x` lines in `clientstep/evidence/perc-*.script`; `footstep`/`snowshovel` only through the `particle` op |
| `sound` | <!-- worldline:value subsystems.kind.sound.total -->72<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.sound.covered -->72<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.sound.partial -->0<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.sound.uncovered -->0<!-- /worldline:value --> | `client-trace 4` `s` and `n` lines in `clientstep/evidence/perc-*.script`, plus the server wire smokes; `music.background` runs with the real sound system in `clientstep/evidence/window/music-f3` |
| `texture-fx` | <!-- worldline:value subsystems.kind.texture-fx.total -->8<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.texture-fx.covered -->8<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.texture-fx.partial -->0<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.texture-fx.uncovered -->0<!-- /worldline:value --> | `render/evidence/*.evidence` frames, `anim-portal-fx`, per-tick `tfx` hashes in `clientstep/evidence/feel-weather-portal.script` |
| `overlay` | <!-- worldline:value subsystems.kind.overlay.total -->24<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.overlay.covered -->24<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.overlay.partial -->0<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.overlay.uncovered -->0<!-- /worldline:value --> | `render/evidence/{hud-*,opt-*,view-*,anim-*}.evidence` |
| `achievement-stat` | <!-- worldline:value subsystems.kind.achievement-stat.total -->43<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.achievement-stat.covered -->43<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.achievement-stat.partial -->0<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.achievement-stat.uncovered -->0<!-- /worldline:value --> | `client-trace 5` `st`, `au` and `ar` lines in `clientstep/evidence/stat-*.script`; `stat.joinMultiplayer` in `clientstep/evidence/connect/mp-login.script` |
| `client-file` | <!-- worldline:value subsystems.kind.client-file.total -->18<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.client-file.covered -->16<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.client-file.partial -->1<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.client-file.uncovered -->1<!-- /worldline:value --> | `flow-world-*`, `flow-texture-packs`, `file-*` probe dumps; stats files in `clientstep/evidence/stat-*.script`; saves, maps, Nether, players, and region digests in `saves/evidence/` |
| `server-periodic` | <!-- worldline:value subsystems.kind.server-periodic.total -->72<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.server-periodic.covered -->68<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.server-periodic.partial -->4<!-- /worldline:value --> | <!-- worldline:value subsystems.kind.server-periodic.uncovered -->0<!-- /worldline:value --> | `lockstep/evidence/coverage.tsv`, `lockstep/evidence/mp-*.script`, `saves/evidence/`, `wire/evidence/`, frozen server smokes |
| **Total** | **<!-- worldline:value subsystems.total -->391<!-- /worldline:value -->** | **<!-- worldline:value subsystems.covered -->375<!-- /worldline:value -->** | **<!-- worldline:value subsystems.partial -->13<!-- /worldline:value -->** | **<!-- worldline:value subsystems.uncovered -->3<!-- /worldline:value -->** | |

### Beta 1.7.3 server audio and particle boundary

In the official dedicated server (`WorldManager`), `playSound`, `spawnParticle`, and `playRecord`
are empty no-ops. Crossplay-observable sound and particle triggers cross the wire strictly through
Protocol 14 world/entity packets: `0x3D DoorChange` (`1000..1005`, `2000`, `2001`),
`0x36 PlayNoteBlock`, `0x3C Explosion`, `0x47 Weather`, `0x26 EntityStatus`, and `0x16 Collect`.
Every other sound and particle is triggered locally on the client from replicated block and entity
state.

## Prioritized gap list

Gaps are ordered into two tiers: **Priority 1** covers anything a second player, a remote server,
or shared world state can observe (crossplay); **Priority 2** covers local player perception,
controls, audio, and client-only persistence.

### Priority 1: Crossplay and world-observable gaps (Top 1-20)

| Rank | Subsystem(s) | Status | Why it matters for crossplay |
| --- | --- | --- | --- |
| 1 | `gui:GuiChat` | `COVERED` | Client chat input buffer, 100-char cap, and `0x03 Chat` emission from real GUI typing (`connect/mp-chat`). |
| 2 | `gui:GuiEditSign` | `COVERED` | Sign editing screen, 4x15 char limits, and `0x82 UpdateSign` transmission (`connect/mp-sign`). |
| 3 | `gui:GuiSleepMP` | `COVERED` | Multiplayer bed sleep screen and `0x13 EntityAction(3)` leave-bed packet flow (`connect/mp-bed`). |
| 4 | `gui:GuiDispenser` | `COVERED` | Dispenser container screen (`0x64` type 3), 3x3 slot layout, and `0x66`/`0x6A` window clicks. |
| 5 | `gui:GuiMultiplayer`, `GuiConnecting`, `GuiDownloadTerrain`, `GuiConnectFailed` | `COVERED`/`PARTIAL` | Multiplayer connect dialog, `host:port` parsing, handshake/login flow, and kick screen; `GuiDownloadTerrain` opens and closes in one tick in every connect script, so its `updateScreen` never runs. |
| 6 | `renderer:RenderPlayer` | `PARTIAL` | Remote player (`0x14 NamedEntitySpawn`) world rendering: armor, held item, crouch, swing, hurt tint and nameplate are frozen in `anim-remote-player-gear`; the cape and the `deadmau5` ears need a skin or cape downloaded over HTTP, and the sleeping pose (`Packet17`) is not driven. |
| 7 | `renderer:RenderFireball` | `COVERED` | Ghast fireball (`0x17` type 63) rendering in Nether multiplayer. |
| 8 | `renderer:RenderFish` | `COVERED` | Fishing bobber and line (`0x17` type 90) visible to nearby players. |
| 9 | `renderer:RenderLightningBolt` | `COVERED` | Lightning bolt (`0x47 Weather`) visual strike visible across 512m radius. |
| 10 | `sound:random.door_open`, `random.door_close` | `COVERED` | `0x3D DoorChange(1003)` client audio dispatch; singleplayer aux 1003 is frozen in `perc-world`. |
| 11 | `sound:note.harp`, `bd`, `snare`, `hat`, `bassattack` | `COVERED` | `0x36 PlayNoteBlock` client instrument/pitch playback and `particle:name.note` emission. |
| 12 | `sound:record.13`, `record.cat`, `overlay:record-banner` | `COVERED` | `0x3D DoorChange(1005)` streaming jukebox playback and `"Now playing"` HUD banner. |
| 13 | `sound:tile.piston.in`, `tile.piston.out`, `renderer:TileEntityRendererPiston` | `COVERED` | `0x36 PlayNoteBlock` piston sound dispatch and non-zero moving-piston interpolation. |
| 14 | `sound:random.explode`, `ambient.weather.thunder`, `random.fizz`, `random.bow`, `random.click` | `COVERED` | Client audio dispatch for `0x3C Explosion`, `0x47 Weather`, and `0x3D DoorChange(1000..1004)`. |
| 15 | `achievement:*` (all 16) + 22 scalar `stat:*` + `stat-array:field_25170_B` | `COVERED` | Client achievement prerequisite tree and stat counters in singleplayer (`client-trace 5`); `0xC8 Statistic` emission on the server side stays with the wire evidence. |
| 16 | `periodic:entity.EntityArrow` | `PARTIAL` | 1200-tick ground despawn timer and stuck-arrow shake lifecycle on dedicated server. |
| 17 | `periodic:entity.EntityFish` | `PARTIAL` | Fishing bobber bite window, hooked-entity pull vector, and line snap distance. |
| 18 | `periodic:loop.thunder-lightning-strike` | `COVERED` | Natural `1/100000` per-chunk thunderbolt selection and biome sky check in `doRandomUpdateTicks` (frozen in `mp-thunder-lightning.script`). |
| 19 | `periodic:entity.EntityChicken` | `PARTIAL` | Periodic `6000..12000`-tick natural egg-laying timer in `onLivingUpdate`. |
| 20 | `renderer:MapItemRenderer`, `file:map-data-dat` | `COVERED` | Held map rendering from `0x83 MapData` updates, player cursors, and `idcounts.dat` / `map_*.dat` persistence (`maps-worldsaveddata*`). |

### Priority 2: Local player perception and client persistence gaps (Top 21-30)

| Rank | Subsystem(s) | Status | Why it matters for local feel |
| --- | --- | --- | --- |
| 21 | `overlay:f3-debug-hud`, `setting:toggle.showDebugInfo` | `COVERED` | F3 debug HUD text, memory counters, chunk/entity stats, and `x/y/z/f` readout. |
| 22 | `overlay:pumpkin-blur`, `portal-nausea`, `first-person-fire`, `suffocation-in-wall` | `COVERED` | First-person status and hazard screen overlays (pumpkin helmet, portal wobble, fire, in-wall). |
| 23 | `overlay:sleep-fade`, `chat-hud`, `achievement-toast` | `COVERED` | Bed sleep dim ramp, 200-tick fading chat overlay, and sliding achievement toast (one fully shown frame in `hud-achievement-toast`; the slide is only in the `client-trace 2` `ach` timer). |
| 24 | `overlay:block-break-cracks`, `block-selection-outline` | `COVERED` | Mining progress crack stages on blocks and targeted block wireframe outline. |
| 25 | `particle:name.*` (all 15) + 16 `particle:fx.Entity*FX` | `COVERED`/`PARTIAL` | `RenderGlobal.spawnParticle` 16m distance cull, dispatch table, and block-break/portal/explosion FX. |
| 26 | Local audio (`music.background`, `ambient.cave.cave`, `ambient.weather.rain`, 36 `mob.*`, 6 `step.*`, `random.glass`, etc.) | `COVERED` | `SoundManager` sound pools, OpenAL attenuation, random music timer, and cave mood checks. |
| 27 | `texture-fx:TexturePortalFX` + multi-frame `Texture*FX` | `COVERED` | Portal block animated atlas plus tick-by-tick texel/compass/watch progression. |
| 28 | `file:options.txt`, `setting:key.*`, `setting:option.*`/`toggle.*`, `gui:GuiControls`, `gui:GuiVideoSettings` | `COVERED` (music and sound volume `PARTIAL`) | Options file roundtrip, key rebinding, F5 third-person, F8 smooth camera, sensitivity, anaglyph, bobbing. |
| 29 | `file:stats-user-dat`, `file:stats-dir`, `gui:GuiStats`, `gui:GuiAchievements` | `COVERED` | Client stats file JSON + MD5 checksum atomic swap (`_unsent.dat`/`.old`/`.tmp`, `client-trace 5`) and stats/achievement screens. |
| 30 | `file:saves-dir`, `level.dat_new`/`level.dat_old`, `texturepacks-dir`, `screenshots-dir`, `resources-dir`, world/pack GUIs | `COVERED` (`resources-dir` `PARTIAL`) | Singleplayer world list/create/rename/delete, atomic `level.dat` swap & recovery, `.zip` packs, F2 PNGs, `resources/`. |

## Open limitations

- **Static bytecode census vs runtime reachability:** Bytecode extraction proves a subsystem exists
  in the official JARs and flags newly discovered items, but cannot by itself prove behavioral
  equivalence; closing a row requires frozen twin or protocol oracle evidence.
- **Frozen 1.x server smokes:** Several `server-periodic` rows cite frozen 1.x server smokes
  alongside `tools/harness/lockstep/evidence/coverage.tsv`. As noted in [Status](../STATUS.md),
  protocol re-qualification repairs for older 1.x smoke sources are tracked separately.
- **Audio verification boundary:** `client-trace 4` records every call that reaches the client
  `SoundManager` (name, position, volume, pitch, and whether it came from an entity, the world,
  the UI or the music timer) and every particle the client spawns, in both twins. Headless runs
  install no sound files; the real-window driver (Client simulation evidence, Real window) runs
  the vanilla sound system on OpenAL with the user's sound files and records the file variant
  each pool picks, the music track and the playing states, so `sound:music.background` is
  `COVERED` by `clientstep/evidence/window/music-f3`. OpenAL attenuation and stream overlap are
  mixed on wall time and are summarised, not frozen. The `footstep`
  and `snowshovel` particle rows stay `PARTIAL` because no Beta 1.7.3 code spawns them; the
  `perc-music-items` script reaches them through the `particle` input op and vanilla
  `World.spawnParticle`. See [Client simulation evidence](client-simulation.md).
- **Statistics boundary:** `client-trace 5` records every counter change, achievement unlock and
  refused achievement trigger of the client, and the stats files the vanilla `StatsSyncher` writes.
  `stat:joinMultiplayerStat` is counted by `NetClientHandler.handleLogin` in the connect-mode
  scripts (`clientstep/evidence/connect/`), where the client joins the official server. The stats files are recorded with
  their entries in stat id order, rewritten by the vanilla writer, because vanilla lists them in
  `StatBase` identity-hash order, which differs between JVMs; the `.dat` copy a stats server would
  send back is never written in singleplayer.
- **Client perception screens and settings:** the `flow-*` render scenes click, type and select
  through every reachable screen and write widget and field dumps; the `opt-*`, `hud-*` and
  `view-*` scenes freeze a frame per visible setting value and overlay; `file-*` scenes record
  client paths; the `anim-*` sequences drive remote players, thrown and falling entities, pistons,
  spawners, particles, weather, the held map, statistics sorting and achievement map dragging
  through vanilla calls. `PARTIAL` rows say what is not driven: `GuiDownloadTerrain.updateScreen`
  (the connect-mode client gets the first `Packet13` with its login, so the screen closes in its
  first tick), the volume values without a sound system, the `RenderPlayer` cape and `deadmau5`
  ears (both need a texture downloaded over HTTP) and its sleeping pose, and the network half of
  `resources/`. `level.dat_new` is observed synchronously mid-swap between renames in
  `saves/evidence/level-dat-atomic-swap.digest`. See [Rendering and GUI oracle](rendering.md).
- **Unreachable rows (3 `UNCOVERED`):** `gui:GuiUnused` has no constructor and no construction
  site in the client JAR. `renderer:RenderEntity` is the `Entity.class` fallback of
  `RenderManager`; every entity class that enters a world has a more specific renderer (only
  `EntityFX` subclasses, which `EffectRenderer` draws itself, would fall back to it).
  `file:legacy-alpha-chunk` (`tmp_chunk.dat`) is written only by `ChunkLoader`, which only the
  base `SaveHandler` creates; the client always uses `SaveConverterMcRegion` and `SaveOldDir`,
  and the base handler is constructed only by the `CanvasIsomPreview` developer window.
