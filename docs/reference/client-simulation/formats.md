---
title: Client simulation formats
description: The client-script format and versions 1 to 5 of client-trace.
status: stable
since: 2.0
---

# Client simulation formats

Part of [Client simulation](../client-simulation.md).

## Script format (`client-script 1`)

The first line is `client-script 1`. Header lines are `key value`; `#` starts a comment. Required
keys: `seed` (world seed), `world` (`flat` or `generated`), `render` (`frames` or `none`, see
render modes), `rand-seed`, `dist-seed`,
`math-seed`, `entity-seed`, `container-seed`, `display-seed`, `difficulty` (0..3),
`ticks` (1..20000), `digest-every`, `entity-radius` (blocks around the player whose entities are
traced). Optional key `occlusion on` makes the GL stand-in offer occlusion queries: nothing is drawn, so
every query is ready at once and says that the part can be seen. Optional key: `trace` (`1` to `5`, default `1`; `trace 2` opts into `client-trace 2`
feel observations, `trace 3` adds per-entity animation state, `trace 4` adds perception events,
`trace 5` adds statistics, achievements and the stats files). Inputs are `@ TICK OP ARGS...`; tick 0 inputs are applied after the world has
loaded and before tick 1. Block coordinates `x y z` are integers relative to the world spawn point
(`World.getSpawnPoint()`, printed as `origin`).

| Op | Effect |
| --- | --- |
| `key NAME down\|up` | keyboard event (with its US-layout character); NAME is `forward back left right jump sneak inventory drop escape`, `h1`..`h9` (hotbar keys) or an LWJGL key code |
| `mouse B down\|up` | mouse button event (0 attack/dig, 1 use/place/eat/ride/sleep, 2 pick) |
| `wheel N` | mouse wheel event |
| `turn DX DY` | mouse motion of DX, DY window pixels (LWJGL axes, DY up), integers; the next `Display.update` poll hands it to the mouse look of `updateCameraAndRender` (sensitivity, invert, F8 smoothing, in-game focus), so the camera turns in this tick's frame, after its `runTick`; at the default sensitivity the factor is exactly 1: yaw += DX * 0.15, pitch -= DY * 0.15 clamped |
| `look YAW PITCH` | sets rotation and previous rotation directly |
| `slot I B` | moves the pointer to the centre of container slot I of the open `GuiContainer` and queues press and release of button B (shift-click = `key sneak down` on an earlier tick); GUI coordinates become window pixels by inverting `GuiScreen.handleMouseInput` (the smallest pixel that maps back) |
| `outside B` | press and release at GUI (0, 0), outside every window: drops the held stack |
| `button ID` | press and release on the open screen's `GuiButton` ID |
| `respawn` | the death screen's Respawn button, or Escape when another screen is open |
| `set x y z ID META` | `setBlockAndMetadataWithNotify` |
| `fill x1 y1 z1 x2 y2 z2 ID META` | `set` over the box, top layer first; corners in either order |
| `give SLOT ID COUNT DAMAGE` | inventory slot (0..35 main, 36..39 armour); ID 0 empties it |
| `clear` | empties main, armour and the cursor stack |
| `tp x y z` | feet position (doubles, relative), motion and fall distance zeroed |
| `time T` | `World.setWorldTime` |
| `health N` | player health |
| `spawn NAME x y z [COUNT]` | `EntityList.createEntityInWorld` at the cell centre, `entityJoinedWorld`; `COUNT` puts more of them at the same point, and `Fireball`, which `EntityList` has no name for, is made directly |
| `frame PARTIAL` | `render frames` only: one more frame at this partial tick (0 to below 1) before the next tick, as a faster display draws it |
| `item x y z ID COUNT DAMAGE` | `EntityItem` at the cell centre, pickup delay 10 |
| `kill R` | `setEntityDead` on every other entity within R blocks of the player |
| `chat TEXT...` | `GuiIngame.addChatMessage` with the joined text |
| `weather clear\|rain\|thunder [TICKS]` | sets `WorldInfo` rain/thunder flags and durations (default 12000 ticks) |
| `lightning x y z` | spawns `EntityLightningBolt` via `World.addWeatherEffect` |
| `ambient N` | sets `World.soundCounter` (cave ambient countdown) directly |
| `music N` | sets `SoundManager.ticksBeforeMusic` directly |
| `egg N` | sets `EntityChicken.timeUntilNextEgg` on loaded chickens directly (the first egg takes 6000..11999 ticks) |
| `particle NAME x y z dx dy dz` | `World.spawnParticle` at doubles relative to the spawn point (for `footstep` and `snowshovel`, which no vanilla code spawns) |
| `rejoin` | with the pause menu open and `render frames`: the clicks a player makes, one screen per tick, all through the mouse event queue: this tick the pause menu's "Save and quit to title" (click sound, `leaveGameStat`, `changeWorld1(null)`, `GuiMainMenu`); the next tick the title screen's Singleplayer; the next a held press on the first world of `GuiSelectWorld`'s list, which that tick's frame selects (`GuiSlot.drawScreen` reads the polled button); the next the release and "Play Selected World", whose `selectWorld` loads the world inside `runTick` (`Minecraft.startWorld`). Each later click is written as an `i rejoin title\|select\|play X,Y` line; the world must be loaded on the fifth tick. Ticks without a world write `t` with `-` for the world fields and only the `s`, `f`, `x`, `fx`, perception and statistics lines |
| `statfile` | `trace 5` only: the canonical text of every stats file after this tick |
| `settings` | writes, in its `i` line, the `GameSettings` values `runTick` keys change: `hideGUI` (F1), `showDebugInfo` (F3), `thirdPersonView` (F5), `smoothCamera` (F8), `renderDistance` and the chat and fog key codes |
| `gui move\|down\|up\|click X Y [B]` | moves or clicks the pointer at GUI coordinates `(X, Y)` on the open `GuiScreen` (button `B`, default `0`), used for sliders, scrollbars, hover tooltips and list rows |
| `type TEXT...` | queues US-layout key press/release events (with Shift for capitals/symbols) for the joined text into the active text field or sign editor |
| `fault options missing\|malformed\|readonly\|unreadable\|restore\|reload\|save` | harness-boundary `options.txt` fault injection and `GameSettings.loadOptions`/`saveOptions` probes |
| `fault save ...` | harness-boundary save-directory faults: `corrupt-leveldat`, `corrupt-both`, `missing-leveldat`, `empty-name`, `alpha-world`, `corrupt-region`, `lock-tamper`, `lock-block`, `levelnew-block`, `map-corrupt`, `map-block`, `readonly-dir`, `restore`, `probe-errors`, `probe-alpha-loader`, `delete-world`, `clear-worlds` (permissions are always restored before run-directory cleanup) |
| `fault stats ...` | harness-boundary `stats/` faults (`bad-checksum`, `unknown-stat`, `malformed-json`, `fallback-old`, `fallback-tmp`, `bad-number`, `unreadable-dir`, `legacy-relocate`, `block-unsent`, `block-sent`, `restore`, `probe`) exercising `StatFileWriter` and `StatsSyncher` recovery |
| `fault texpack ...` | harness-boundary `texturepacks/` faults (`truncated`, `garbage`, `no-meta`, `bad-png`, `valid`, `remove`, `clear`, `refresh`, `probe`) exercising `TexturePackCustom` and `TexturePackList` |
| `fault screen-info` | logs the canonical open screen tag and `GuiConnectFailed` message/detail with local ports and server hashes normalized |
| `fault auth-proxy ok\|deny\|error\|off` | loopback HTTP `checkserver` responder for online-mode `NetClientHandler.handleHandshake` |
| `fault connect cancel\|refused\|unknown-host\|bad-port\|timeout\|overflow` | client-side connect/disconnect probes (`GuiConnecting` Cancel, `ThreadConnectToServer` catches, `NetworkManager` read timeout and send-queue overflow) |
| `tail stats-json\|paid-check\|isom-loadscreen\|os-dirs` / `tail isom-run SEED SIZE` | tail probes of vanilla code no input reaches in a headless run: the stats JSON codec and syncher, the offline paid check, the isometric preview canvas and `loadScreen`, `Minecraft.getAppDir` under each operating-system name `getOs` tells apart (`os.name` restored afterwards), and the preview's own render worker (`CanvasIsomPreview.run`, `TerrainTextureManager`) over a fresh save with that seed on a SIZE x SIZE canvas; the worker runs on the main thread and a watcher thread ends it when the canvas queue is empty |
| `tail stats-received` / `tail second-start` / `tail textures-again NAME...` | state that an earlier step left behind: a stats folder that holds only what the service last sent, a save loader built over a saves folder that is there already, and a texture engine that loads the named textures and then loads them all once more, as the 3D-glasses switch asks |

Attack and use target whatever `EntityRenderer.getMouseOver` finds along the player's look, so
aiming is done with `look`/`turn` and the trace records the ray result. Riding a minecart or
boat, sleeping in a bed and entering a portal are all ordinary use clicks and movement.

## Trace format (`client-trace 1`)

Doubles and floats are raw IEEE-754 bits in lowercase hex; Random states are the 48-bit seed of a
`java.util.Random` in hex.

```text
client-trace 1
script <sha256 of the script bytes>
seeds world=.. rand=.. dist=.. math=.. entity=.. container=.. display=..
config world=.. render=.. difficulty=.. ticks=.. digest-every=.. entity-radius=..
origin <spawn x> <y> <z> player=<entity id>
i ...                                  (tick-0 setup inputs with results)
setup <summary>                        (state before tick 1, then its observation lines)
t <tick> <summary>
...observation lines...
i <op> <args...> [result]              (inputs applied before this tick's runTick)
threads <names>
end <line count>
```

`<summary>` is `time=<world time> rng=<World.rand> math=<Math.random() generator>
display=<randomDisplayUpdates calls> next-id=<Entity.nextEntityID> entities=<loadedEntityList size>
screen=<open screen or -> focus=<inGameHasFocus> dim=<player dimension>`, plus
`renders=<WorldRenderer.chunksUpdated>` with `render frames`.

Observation lines, in order:

- `p posX posY posZ motionX motionY motionZ yaw pitch g=<onGround> fall=<fallDistance> hp=<health>
  air=<air> fire=<fire> hurt=<hurtTime> sneak=<isSneaking> ride=<vehicle id or -> sleep=<sleeping>:<sleepTimer>
  portal=<timeInPortal> dead=<isDead>` (posY is the eye position, as `Entity.posY` is for the player);
- `inv slot=<currentItem> hash=<first 16 hex of SHA-256 of the I text>`, and `I <text>` whenever it
  changes: 36 main stacks, `|`, 4 armour stacks, `| cursor <stack>`, `| window <id>` and every slot of
  the open container (`id:count:damage` or `-`);
- `r -` / `r b x y z side hitX hitY hitZ` / `r e id hitX hitY hitZ`: `Minecraft.objectMouseOver`
  as `runTick` left it (the frame recomputes it afterwards; the next `runTick` recomputes it again
  before any click);
- `m x y z damage=<curBlockDamage> step=<dig sound counter> wait=<blockHitWait>` from
  `PlayerControllerSP`, when it changes;
- `e id name posX posY posZ motionX motionY motionZ [hp=..|item=.. age=..] [rider=id]` for every
  other entity within `entity-radius`, in `loadedEntityList` order (`name` is the `EntityList` id,
  or `PlayerSP`, `LightningBolt`, `FishHook`);
- `w <dimension>` when the world object changes (portal travel); the chunk view restarts;
- `c+ cx cz <hash>` / `c- cx cz`: chunks loaded or unloaded since the previous observation
  (`hash` is the first 16 hex of SHA-256 of the block then metadata arrays);
- `b x y z id meta`: every changed cell of a chunk that stayed loaded, sorted by x, z, y;
- `s NAME COUNT`: sounds the client asked `SoundManager` to play this tick (`fx:` for
  `playSoundFX`, `stream:` for records), in first-request order;
- `f NAME COUNT`: particles requested through `IWorldAccess.spawnParticle`;
- `x ID COUNT`: aux world events (`func_28136_a`: 1000-1005 sounds, 2000 smoke, 2001 block break);
- `fx a b c d`: live particles in the four `EffectRenderer` layers;
- `d <tick> blocks=.. meta=.. light=..` every `digest-every` ticks and at the last tick: SHA-256
  over all loaded chunks in (cx, cz) order, each an 8-byte big-endian `cx, cz` header and the raw
  array (light = sky-light then block-light nibbles).

The trace hash is the SHA-256 of the whole file.

### Feel observations (`client-trace 2`)

Scripts with `trace 2` in their header emit `client-trace 2` (and append `trace=2` to `config`).
Existing `client-trace 1` scripts and their frozen hashes are unchanged.

With `render frames` the HUD, overlay, particle, weather and hand calls run in every frame at
every trace level, inside the vanilla `updateCameraAndRender`; in `trace 2` mode
`render none` still ticks `updateAchievementWindow` so toasts expire after 3000 virtual ms.
`SoundManager.playRandomMusicIfReady` runs its deterministic `ticksBeforeMusic` countdown and
reset without opening OpenAL.

Each tick (and `setup`) adds six client-feel observation groups after `fx`:

- **Particles:**
  - `pf NAME posX posY posZ motionX motionY motionZ` (IEEE-754 double hex bits) for every
    `EntityFX` added to `EffectRenderer` that tick (preserving `RenderGlobal.spawnParticle` names
    such as `bubble`, `splash`, `portal`, `largesmoke`, `snowballpoof`, `heart` and canonical
    `EntityFX` names `rain`, `digging`, `pickup`, `smoke` for direct `addEffect` calls);
  - `fxt TYPE=COUNT ...` (or `fxt -`): live particle counts across `EffectRenderer.fxLayers[0..3]`
    keyed by canonical `EntityFX` type in sorted order.
- **Sounds, music and cave ambient:**
  - `se NAME x y z volume pitch` (IEEE-754 float hex bits) for every sound call that tick in
    call order (`fx:` for `playSoundFX`, `stream:` for records, `music:random` when
    `ticksBeforeMusic` reaches 0);
  - `snd music=<ticksBeforeMusic> cave=<World.soundCounter> rain=<rainingStrength>
    thunder=<thunderingStrength> flash=<field_27172_i> bolts=<weatherEffects size>`.
- **Camera and overlays:**
  - `cam dist=<distanceWalkedModified> pdist=<prevDistanceWalkedModified> pcyaw=<field_775_e>
    cyaw=<field_774_f> pcpitch=<cameraPitch> cpitch=<field_9328_R>
    hurt=<hurtTime>/<maxHurtTime>@<attackedAtYaw>`;
  - `ovl water=<0|1> fire=<0|1> pumpkin=<0|1> portal=<0|1>:<prevTimeInPortal>:<timeInPortal>
    wall=<0|1> sleep=<sleeping>:<sleepTimer>`.
- **HUD state:**
  - `hud shake=<health<=4> anim=<slot0..8 animationsToGo> chat=<chatMessageList size>`;
  - `chat INDEX age=<ChatLine.updateCounter> <message>` for each entry in `GuiIngame.chatMessageList`;
  - `ach active=<0|1> info=<0|1> id=<statId or -> timer=<elapsed ms> | <title> | <text>` from
    `GuiAchievement`.
- **Held and dropped items:**
  - `hand equip=<equippedProgress> pequip=<prevEquippedProgress> swing=<swingProgress>
    pswing=<prevSwingProgress> swinging=<isSwinging>:<swingProgressInt>`;
  - dropped `EntityItem` lines (`e ...`) append `hover=<field_804_d>` (float bits) beside `age=`.
- **TextureFX state hashes:**
  - `tfx NAME <sha256>` (64-hex SHA-256 of `TextureFX.imageData`) for each registered `TextureFX`
    instance (`lava`, `water`, `portal`, `compass`, `clock`, `water-flow`, `lava-flow`, `fire-0`,
    `fire-1`; `other-<iconIndex>` for a `TextureFX` class outside that list).

### Entity animation state (`client-trace 3`)

Scripts with `trace 3` in their header emit `client-trace 3` (and append `trace=3` to `config`).
`client-trace 3` keeps all `client-trace 2` feel observations and adds one `a` line per
`EntityLiving` within `entity-radius` (including the player), in `World.loadedEntityList` order,
after `tfx`. Existing `client-trace 1` and `client-trace 2` scripts and frozen hashes are unchanged.

All floating-point fields are raw IEEE-754 float bits in lowercase hex; integer and boolean fields
are decimal ints and `0`/`1`:

- **Base `EntityLiving` fields:**
  - `a ID NAME swing=<field_703_S> limb=<field_704_R> plimb=<field_705_Q> body=<renderYawOffset>
    yaw=<rotationYaw> pitch=<rotationPitch> hurt=<hurtTime> death=<deathTime>`
  - (`field_703_S` = limb swing phase, `field_704_R` = limb swing speed/yaw, `field_705_Q` =
    previous limb yaw, verified in `EntityLiving` and `RenderLiving` bytecode).
- **Species-specific suffixes:**
  - **`EntityChicken`:** `wing=<field_752_b> pwing=<field_756_e> dest=<destPos>
    pdest=<field_757_d> wspd=<field_755_h> egg=<timeUntilNextEgg>`.
  - **`EntityWolf`:** `tail=<setTailRotation()> whp=<dataWatcher[18]> sit=<isWolfSitting()>
    tame=<isWolfTamed()> angry=<isWolfAngry()> tilt=<field_25048_b>:<field_25054_c>
    shake=<getWolfShaking()>:<field_25052_g>:<timeWolfIsShaking>:<prevTimeWolfIsShaking>`.
  - **`EntityCreeper`:** `fuse=<timeSinceIgnited>:<lastActiveTime> state=<dataWatcher[16]>
    power=<getPowered()> flash=<setCreeperFlashTime(0F)>`.
  - **`EntitySheep`:** `sheared=<getSheared()> color=<getFleeceColor()>`. Verified against Beta
    1.7.3 bytecode (`EntitySheep`, `ModelSheep1`, `ModelSheep2`): Beta 1.7.3 has **no** sheep
    grass-eating timer or grazing animation (added in Release 1.1); sheep only track sheared bit
    and fleece colour in `DataWatcher` byte 16.
  - **`EntityGhast`:** `atk=<attackCounter>:<prevAttackCounter> face=<dataWatcher[16]>`.
  - **`EntitySpider`:** `climb=<isOnLadder()>:<isCollidedHorizontally>`.
  - **`EntitySlime`:** `size=<getSlimeSize()> squish=<field_768_a>:<field_767_b>`.
  - **`EntitySquid`:** `spitch=<field_21089_a>:<field_21088_b> syaw=<field_21087_c>
    tent=<field_21083_i>:<field_21082_j>`.
  - **`EntityPig`:** `saddle=<getSaddled()>`.

### Perception events (`client-trace 4`)

Scripts with `trace 4` in their header emit `client-trace 4` (and append `trace=4` to `config`).
`client-trace 4` keeps every `client-trace 3` line except two and adds perception events. Existing
`client-trace 1`, `2` and `3` scripts and their frozen hashes are unchanged.

- The per-tick counts that `client-trace 1` writes as `s NAME COUNT` and `x ID COUNT` are written
  as `sc NAME COUNT` (sound requests) and `ax ID COUNT` (aux world events), so `s` and `x` have one
  meaning per file. `f NAME COUNT` stays.
- The `client-trace 2` `se` and `pf` lines are not written; `s` and `x` carry the same fields plus
  the tick and the source or type.

Perception lines come after the `a` lines, in the order the client made the calls. Floats and
doubles are raw IEEE-754 bits in lowercase hex; `TICK` is `0` for setup.

- **Sounds:** `s TICK SOURCE NAME x y z volume pitch` for every call that reaches `SoundManager`
  (float bits; `-` for x y z of listener-relative sounds). Sources:
  - `entity`: `World.playSoundAtEntity` is on the call stack (mob voices, steps, arrows, fuse);
  - `world`: any other positional call (`World.playSoundEffect`, aux events, the dig and break
    sounds `PlayerControllerSP` and `RenderGlobal` send directly, records);
  - `ui`: `SoundManager.playSoundFX` (GUI button clicks, the portal trigger and travel sounds);
  - `music`: a music selection by `playRandomMusicIfReady` (below).
  Records are `stream:NAME` (`stream:13`, `stream:cat`) and a stopped stream is `stream:-`.
  `RenderGlobal.playSound` drops sounds farther than 16 blocks (times the volume when the volume
  is above 1) before they reach `SoundManager`; those calls are not written.
- **Particles:** `x TICK NAME TYPE posX posY posZ motionX motionY motionZ`, one line per
  `EntityFX` added to `EffectRenderer`, with the position and motion the constructor left (double
  bits). `NAME` is the `RenderGlobal.spawnParticle` name, or `-` for a direct `addEffect` (rain,
  digging, pickup). `TYPE` is the `EntityFX` class (`bubble`, `digging`, `explode`, `flame`,
  `footstep`, `heart`, `lava`, `note`, `pickup`, `portal`, `rain`, `reddust`, `slime`, `smoke`,
  `snowshovel`, `splash`). A `spawnParticle` request that created nothing (more than 16 blocks from
  the camera, or an unknown name) is written with `TYPE` `-` and the requested position and motion.
- **Note blocks:** `n TICK x y z INSTRUMENT PITCH` for every `BlockNote.playBlock` (absolute block
  coordinates; `INSTRUMENT` is `harp`, `bd`, `snare`, `hat` or `bassattack`, or `?` when the last
  world sound before the particle was not a `note.` sound; `PITCH` is 0..24).
  Both values come from the two calls vanilla makes there: the `note.INSTRUMENT` sound and the
  `note` particle whose motionX is `PITCH / 24`.

The source and the note-block test read the call stack through `StackWalker`. The markers they
compare are `@m:` constants, so the official twin compares obfuscated names and descriptors and
both twins write the same line. Nothing in this path changes game state or draws a random number.

Music: as in `client-trace 2`, the driver runs the countdown of `ticksBeforeMusic` with the
vanilla `SoundManager.rand` (seeded 0 by the rewriter); when it reaches 0 the driver writes
`s TICK music music:random - - - <musicVolume> 1.0` and the `snd music=` field shows the new delay
(`12000 + rand.nextInt(12000)`). Which track would play is not observed. Why this restatement is
the vanilla countdown is in the next section.

#### Music countdown (CANONICAL)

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

#### Perception scripts

| Script | What it plays |
| --- | --- |
| `perc-music-items` | note blocks on stone, sand, glass, planks and dirt plus a held-use harp sweep over all 25 pitches, pistons and sticky pistons, jukebox records 13 and cat with ejects, TNT lit by redstone (fuse, explosion), the pause-menu button click, the music timer, bow and arrow (shot, hit, pickup), snowball and egg throws, item pickup, eating, `footstep` and `snowshovel` through the `particle` op |
| `perc-mobs` | pig, cow, chicken, sheep, zombie, skeleton, creeper, PigZombie, spider, wolves and a ghast idle in closed cells and then suffocate (idle, hurt, death, explode particles); chicken egg, wet wolf shake, wolf taming hearts, a tamed wolf below half health, a provoked PigZombie, an angry wolf, a ghast attack, slimes attacking the player |
| `perc-world` | steps on ten floor materials, breaking ten materials with the right tools, a door, lever, button, pressure plate and chest, fire on netherrack, torches, redstone, a lava pool, flowing water, water meeting lava, an item in lava, a splash into deep water, rain, thunder and lightning, a Nether portal lit and travelled |

Beta 1.7.3 plays no sound for opening or closing a chest and none for eating; both are in the
scripts and their trace shows no `s` line for them.

### Statistics and achievements (`client-trace 5`)

Scripts with `trace 5` in their header emit `client-trace 5` (and append `trace=5` to `config`).
`client-trace 5` keeps every `client-trace 4` line and adds statistics lines after the perception
lines. Existing `client-trace 1` to `4` scripts and their frozen hashes are unchanged.

- **Counters:** `st TICK ID OLD NEW NAME` for every `StatFileWriter.readStat`, in call order: the
  stat id, the total before and after, and the translated stat name (which may contain spaces).
  Every scalar `StatList` counter, the four item families (`stat.mineBlock`, `stat.craftItem`,
  `stat.useItem`, `stat.breakItem`) and achievements go through it. `stat.playOneMinute` moves
  every unpaused tick.
- **Unlocks:** `au TICK ID NAME` after the `st` line of an achievement whose total was 0.
- **Refused triggers:** `ar TICK ID PARENT SITE`. `EntityPlayerSP.addStat` ignores an achievement
  whose parent is locked; nothing changes, so the line is read from the calls vanilla makes: a
  locked answer from `hasAchievementUnlocked` inside `addStat` that is not followed by `readStat`
  of the same achievement is the parent check. `PARENT` is the achievement asked about. `SITE` is
  the vanilla method that triggered it, from the call stack: `pickup`
  (`EntityItem.onCollideWithPlayer`), `craft` (`SlotCrafting.onPickupFromSlot`), `smelt`
  (`SlotFurnace.onPickupFromSlot`), `kill` (`EntityPlayer.onKillEntity`), `pig` (`EntityPig.fall`)
  or `rail` (`EntityPlayer.addMountedMovementStat`), and `?` for a caller outside that list. `ID`
  is the child of `PARENT` triggered from
  that site; for `craft` and `smelt` the one whose item has the `stat.craftItem` stat of the
  crafted item `ItemStack.onCrafting` has just counted; `?` if no single child fits. A trigger
  that keeps firing (`onARail` on every tick of a ride past 1000 blocks) writes a line each time.
- **Stats files:** `sf TICK PATH SIZE SHA256` whenever a file in `RUN_DIR/stats/` changed (`-`
  once it is gone), and `sfl PATH LINE` lines with its text after a `statfile` op and at
  shutdown. After the last tick the driver calls `func_27175_b` and `syncStats`, as
  `Minecraft.shutdownMinecraftApplet` does, and writes `shutdown` before those lines.

The stats file. `StatFileWriter` keeps the stats in `DATA_DIR/stats/` (`Minecraft.getMinecraftDir()`,
`~/.minecraft` for a real client, the run directory here). `StatsSyncher` names its files after
the lowercased session name: `stats_<name>_unsent.dat` (this client's counts), `.dat` (the copy a
stats server would send back, never written in singleplayer) and `.old` and `.tmp` for each.
`syncStats` writes the whole in-memory map to `_unsent.tmp`, deletes `_unsent.old`, renames
`_unsent.dat` to `_unsent.old` and `_unsent.tmp` to `_unsent.dat`. It is called from
`displayGuiScreen` (every screen that opens or closes), `changeWorld` and shutdown. Besides,
`func_27178_d` (every `runTick`) writes the same file whenever a stat has changed since boot and
100 ticks have passed since its own last write, or since the syncher was built. The format is
CRLF-separated text:

```text
{
  "user":{
    "name":"Worldline",
    "sessionid":"local"
  },
  "stats-change":[
    {"1000":1},
    {"5242880":1}
  ],
  "checksum":"<MD5 hex>"
}
```

The checksum is `BigInteger(1, MD5("local" + guid,value,guid,value,...)).toString(16)` (no leading
zeros) over the entries in file order, where `guid` is the `AchievementMap` GUID of the stat id.
Vanilla lists the entries in `HashMap` order of `StatBase` identity hashes. No two JVMs agree on
that order, and the two twins do not either, so the trace never holds the raw bytes: each file is
read back with the vanilla reader `StatFileWriter.func_27177_a` (which fails the run on a checksum
mismatch) and written again with the vanilla writer `func_27185_a` with the entries in stat id
order. `SIZE`, `SHA256` and the `sfl` text are of that canonical file. A reimplementation that
sorts its entries by stat id must produce those bytes exactly.

The two `StatsSyncher` threads never start: the receive thread the constructor starts (which
finds no server copy) and the send thread of `func_27178_d` run on the main thread at the point
vanilla starts them, so the periodic write lands on the tick vanilla schedules it.

#### Statistics scripts

| Script | What it plays |
| --- | --- |
| `stat-achievements` | the 15 achievements other than `onARail` in prerequisite order; first refused triggers for `mineWood`, `killCow`, `buildWorkBench`, `buildBetterPickaxe`, `makeBread`, `buildFurnace`, `killEnemy`, `flyPig`, `acquireIron` and `cookFish`; `openInventory` counted twice; crafting in the 2x2 and 3x3 grids, smelting, zombie kills, a pig fall; a `statfile` checkpoint |
| `stat-rail` | the prerequisites of `onARail`, then a 1010-block minecart ride: refused on every tick past 1000 blocks, then, still seated at the far end, iron is smelted (`acquireIron`) and the cart relaunched (`onARail`) |
| `stat-counters` | jumps, drops, a placed block, dirt dug by hand, stone dug with a pickaxe that breaks, ladder climbing, a fall, diving, swimming, a boat, a pig killed with a sword, a fish caught, `rejoin` (`leaveGame`, `loadWorld`, `startGame`), a `statfile` checkpoint, death by the player's own arrow (`playerKills`, `deaths`), respawn |

`onARail` needs its own script: `EntityPlayer.addMountedMovementStat` compares the straight-line
distance from where the ride started (`ChunkCoordinates.getSqDistanceTo` returns the square root)
with 1000, so the ride is 1000 blocks long.
