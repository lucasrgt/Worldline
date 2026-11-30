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
2. **Ten subsystem kinds:**
   - `gui-screen`: every `GuiScreen` subclass in the client JAR (29).
   - `game-setting`: every `EnumOptions` constant, `KeyBinding` field, persisted `options.txt`
     string field, and `Minecraft.runTick` boolean toggle on `GameSettings` (29).
   - `renderer`: every `Render*` and `*Renderer*` class in `net/minecraft/` plus every
     `RenderBlocks.renderBlockByRenderType` dispatch type `0..17` (65).
   - `particle`: every `EntityFX` subclass plus every particle name dispatched in
     `RenderGlobal.spawnParticle` or passed to `World.spawnParticle` across client and server (31).
   - `sound`: every sound identifier passed to `playSoundEffect`, `playSoundAtEntity`, `playSound`,
     `playSoundFX`, `BlockNote.playBlock` instruments, `StepSound*`, `ItemRecord`, `EntityLiving`
     voice getters, and `SoundManager.playRandomMusicIfReady` across client and server (72).
   - `texture-fx`: every `TextureFX` subclass in the client JAR (8).
   - `overlay`: every HUD, camera, fog, weather, block-highlight, and first-person overlay in
     `GuiIngame`, `ItemRenderer`, `EntityRenderer`, `GuiAchievement`, and `RenderGlobal` (24).
   - `achievement-stat`: every `Achievement` in `AchievementList` and every scalar `StatBase` and
     `StatBase[]` family in `StatList` (43).
   - `client-file`: every file or directory constructed via `java.io.File`, stream, reader/writer,
     or `RandomAccessFile` in the client JAR (18).
   - `server-periodic`: core tick-loop stages called from `MinecraftServer.doTick`, `World.tick`,
     `World.doRandomUpdateTicks`, and `ServerConfigurationManager.sendPlayerToOtherDimension`, plus
     every server `Block*.updateTick`, `TileEntity*.updateEntity`, and `Entity*.onUpdate` /
     `onLivingUpdate` override (72).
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

Snapshot verified against official Beta 1.7.3 client and server JARs: **391 items total**
(**271 COVERED**, **50 PARTIAL**, **70 UNCOVERED**).

| Kind | Total | COVERED | PARTIAL | UNCOVERED | Primary evidence today |
| --- | ---: | ---: | ---: | ---: | --- |
| `gui-screen` | 29 | 2 | 7 | 20 | `render/evidence/gui-*.evidence`, `smokes/gui-tree`, `smokes/gui-actions` |
| `game-setting` | 29 | 3 | 5 | 21 | `render/evidence/terrain-day-{fancy,fast}.evidence`, `hud-gameplay.evidence`, `controlled-client-tick` |
| `renderer` | 65 | 50 | 9 | 6 | `render/evidence/*.evidence`, `b173-native-{entity,special-world,tile-entity}-render-cycle`, `m703` |
| `particle` | 31 | 27 | 4 | 0 | `client-trace 4` `x` lines in `clientstep/evidence/perc-*.script`; `footstep`/`snowshovel` only through the `particle` op |
| `sound` | 72 | 71 | 1 | 0 | `client-trace 4` `s` and `n` lines in `clientstep/evidence/perc-*.script`, plus the server wire smokes; `music.background` is the mirrored timer |
| `texture-fx` | 8 | 0 | 7 | 1 | Single warmed-up frame in `render/evidence/*.evidence`; `TexturePortalFX` never rendered |
| `overlay` | 24 | 6 | 6 | 12 | `render/evidence/{hud-gameplay,hud-achievement-toast,terrain-*,gui-death}.evidence` |
| `achievement-stat` | 43 | 42 | 0 | 1 | `client-trace 5` `st`, `au` and `ar` lines in `clientstep/evidence/stat-*.script`; `stat.joinMultiplayer` needs a server |
| `client-file` | 18 | 2 | 7 | 9 | `client-trace 5` `sf`/`sfl` stats files in `clientstep/evidence/stat-*.script`; server-side save schemas in `saves/evidence/` |
| `server-periodic` | 72 | 68 | 4 | 0 | `lockstep/evidence/coverage.tsv`, `lockstep/evidence/mp-*.script`, `saves/evidence/`, `wire/evidence/`, frozen server smokes |
| **Total** | **391** | **271** | **50** | **70** | |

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
| 1 | `gui:GuiChat` | `UNCOVERED` | Client chat input buffer, 100-char cap, and `0x03 Chat` emission from real GUI typing. |
| 2 | `gui:GuiEditSign` | `UNCOVERED` | Sign editing screen, 4x15 char limits, and `0x82 UpdateSign` transmission. |
| 3 | `gui:GuiSleepMP` | `UNCOVERED` | Multiplayer bed sleep screen and `0x13 EntityAction(3)` leave-bed packet flow. |
| 4 | `gui:GuiDispenser` | `UNCOVERED` | Dispenser container screen (`0x64` type 3), 3x3 slot layout, and `0x66`/`0x6A` window clicks. |
| 5 | `gui:GuiMultiplayer`, `GuiConnecting`, `GuiDownloadTerrain`, `GuiConnectFailed` | `UNCOVERED` | Multiplayer connect dialog, `host:port` parsing, handshake/login flow, and kick screen. |
| 6 | `renderer:RenderPlayer` | `PARTIAL` | Remote player (`0x14 NamedEntitySpawn`) world rendering: armor, held item, crouch, swing, nameplate. |
| 7 | `renderer:RenderFireball` | `UNCOVERED` | Ghast fireball (`0x17` type 63) rendering in Nether multiplayer. |
| 8 | `renderer:RenderFish` | `UNCOVERED` | Fishing bobber and line (`0x17` type 90) visible to nearby players. |
| 9 | `renderer:RenderLightningBolt` | `UNCOVERED` | Lightning bolt (`0x47 Weather`) visual strike visible across 512m radius. |
| 10 | `sound:random.door_open`, `random.door_close` | `COVERED` | `0x3D DoorChange(1003)` client audio dispatch; singleplayer aux 1003 is frozen in `perc-world`. |
| 11 | `sound:note.harp`, `bd`, `snare`, `hat`, `bassattack` | `COVERED` | `0x36 PlayNoteBlock` client instrument/pitch playback and `particle:name.note` emission. |
| 12 | `sound:record.13`, `record.cat`, `overlay:record-banner` | `COVERED`/`UNCOVERED` | `0x3D DoorChange(1005)` streaming jukebox playback and `"Now playing"` HUD banner. |
| 13 | `sound:tile.piston.in`, `tile.piston.out`, `renderer:TileEntityRendererPiston` | `COVERED`/`PARTIAL` | `0x36 PlayNoteBlock` piston sound dispatch and non-zero moving-piston interpolation. |
| 14 | `sound:random.explode`, `ambient.weather.thunder`, `random.fizz`, `random.bow`, `random.click` | `COVERED` | Client audio dispatch for `0x3C Explosion`, `0x47 Weather`, and `0x3D DoorChange(1000..1004)`. |
| 15 | `achievement:*` (all 16) + 22 scalar `stat:*` + `stat-array:field_25170_B` | `COVERED` | Client achievement prerequisite tree and stat counters in singleplayer (`client-trace 5`); `0xC8 Statistic` emission on the server side stays with the wire evidence. |
| 16 | `periodic:entity.EntityArrow` | `PARTIAL` | 1200-tick ground despawn timer and stuck-arrow shake lifecycle on dedicated server. |
| 17 | `periodic:entity.EntityFish` | `PARTIAL` | Fishing bobber bite window, hooked-entity pull vector, and line snap distance. |
| 18 | `periodic:loop.thunder-lightning-strike` | `COVERED` | Natural `1/100000` per-chunk thunderbolt selection and biome sky check in `doRandomUpdateTicks` (frozen in `mp-thunder-lightning.script`). |
| 19 | `periodic:entity.EntityChicken` | `PARTIAL` | Periodic `6000..12000`-tick natural egg-laying timer in `onLivingUpdate`. |
| 20 | `renderer:MapItemRenderer`, `file:map-data-dat` | `UNCOVERED`/`PARTIAL` | Held map rendering from `0x83 MapData` updates, player cursors, and `idcounts.dat` persistence. |

### Priority 2: Local player perception and client persistence gaps (Top 21-30)

| Rank | Subsystem(s) | Status | Why it matters for local feel |
| --- | --- | --- | --- |
| 21 | `overlay:f3-debug-hud`, `setting:toggle.showDebugInfo` | `UNCOVERED` | F3 debug HUD text, memory counters, chunk/entity stats, and `x/y/z/f` readout. |
| 22 | `overlay:pumpkin-blur`, `portal-nausea`, `first-person-fire`, `suffocation-in-wall` | `UNCOVERED` | First-person status and hazard screen overlays (pumpkin helmet, portal wobble, fire, in-wall). |
| 23 | `overlay:sleep-fade`, `chat-hud`, `achievement-toast` | `UNCOVERED`/`PARTIAL` | Bed sleep dim ramp, 200-tick fading chat overlay, and sliding achievement toast (one fully shown frame in `hud-achievement-toast`; the slide is only in the `client-trace 2` `ach` timer). |
| 24 | `overlay:block-break-cracks`, `block-selection-outline` | `UNCOVERED` | Mining progress crack stages on blocks and targeted block wireframe outline. |
| 25 | `particle:name.*` (all 15) + 16 `particle:fx.Entity*FX` | `COVERED`/`PARTIAL` | `RenderGlobal.spawnParticle` 16m distance cull, dispatch table, and block-break/portal/explosion FX. |
| 26 | Local audio (`music.background`, `ambient.cave.cave`, `ambient.weather.rain`, 36 `mob.*`, 6 `step.*`, `random.glass`, etc.) | `COVERED`/`PARTIAL` | `SoundManager` sound pools, OpenAL attenuation, random music timer, and cave mood checks. |
| 27 | `texture-fx:TexturePortalFX` + multi-frame `Texture*FX` (7 `PARTIAL`) | `UNCOVERED`/`PARTIAL` | Portal block animated atlas plus tick-by-tick texel/compass/watch progression. |
| 28 | `file:options.txt`, 8 uncovered `setting:key.*`, 11 uncovered `setting:option.*`/`toggle.*`, `gui:GuiControls`, `gui:GuiVideoSettings` | `UNCOVERED` | Options file roundtrip, key rebinding, F5 third-person, F8 smooth camera, sensitivity, anaglyph, bobbing. |
| 29 | `file:stats-user-dat`, `file:stats-dir`, `gui:GuiStats`, `gui:GuiAchievements` | `COVERED`/`UNCOVERED` | Client stats file JSON + MD5 checksum atomic swap (`_unsent.dat`/`.old`/`.tmp`, `client-trace 5`) and stats/achievement screens. |
| 30 | `file:saves-dir`, `level.dat_new`/`level.dat_old`, `texturepacks-dir`, `screenshots-dir`, `resources-dir`, world/pack GUIs | `UNCOVERED` | Singleplayer world list/create/rename/delete, atomic `level.dat` recovery, `.zip` packs, F2 PNGs, `resources/`. |

## Open limitations

- **Static bytecode census vs runtime reachability:** Bytecode extraction proves a subsystem exists
  in the official JARs and flags newly discovered items, but cannot by itself prove behavioral
  equivalence; closing a row requires frozen twin or protocol oracle evidence.
- **Frozen 1.x server smokes:** Several `server-periodic` rows cite frozen 1.x server smokes
  alongside `tools/harness/lockstep/evidence/coverage.tsv`. As noted in [Status](../STATUS.md),
  protocol re-qualification repairs for older 1.x smoke sources are tracked separately.
- **Audio verification boundary:** `client-trace 4` records every call that reaches the client
  `SoundManager` (name, position, volume, pitch, and whether it came from an entity, the world,
  the UI or the music timer) and every particle the client spawns, in both twins. It does not
  record what the call would sound like: headless runs install no sound files, so the file
  variant a sound pool would pick, the music track, OpenAL attenuation and stream overlap are not
  observed. `sound:music.background` stays `PARTIAL` because the driver mirrors the
  `ticksBeforeMusic` countdown that vanilla only runs with a loaded sound system. The `footstep`
  and `snowshovel` particle rows stay `PARTIAL` because no Beta 1.7.3 code spawns them; the
  `perc-music-items` script reaches them through the `particle` input op and vanilla
  `World.spawnParticle`. See [Client simulation evidence](../CLIENT_LOCKSTEP.md).
- **Statistics boundary:** `client-trace 5` records every counter change, achievement unlock and
  refused achievement trigger of a singleplayer client, and the stats files the vanilla
  `StatsSyncher` writes. `stat:joinMultiplayerStat` stays `UNCOVERED`: only `NetClientHandler`
  moves it, and the client lockstep never connects to a server. The stats files are recorded with
  their entries in stat id order, rewritten by the vanilla writer, because vanilla lists them in
  `StatBase` identity-hash order, which differs between JVMs; the `.dat` copy a stats server would
  send back is never written in singleplayer.
