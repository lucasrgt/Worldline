---
title: Minecraft 1.2.5 mod-scoped Protocol 29 suite
description: Frozen Protocol 29 wire suite scoped to the 1.2.5 mod surface, verified twice sequentially against the untouched official 1.2.5 server JAR on canonical Temurin 8 and cross-verified on JDK 21.
status: stable
since: 2.0
---

# Minecraft 1.2.5 mod-scoped Protocol 29 suite

Worldline pins a dedicated Protocol 29 (`1.2.5/vanilla/protocol`) wire suite under
[`evidence/1.2.5/vanilla/protocol/`](../../evidence/1.2.5/vanilla/protocol/suite.tsv) executed by
[`oracles/protocol/protocol125/Protocol29Oracle.java`](../../oracles/protocol/protocol125/Protocol29Oracle.java).
Unlike Beta 1.7.3's <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value -->-row general server suite (kept unchanged under
`evidence/b1.7.3/vanilla/protocol/`), this <!-- worldline:value protocol.125.total -->33<!-- /worldline:value -->-scenario suite targets every Protocol 29 packet,
container, tile-entity, entity-metadata, world-event, explosion, weather, creative/abilities,
kick, and dimension-respawn surface exercised by Minecraft 1.2.5 mods and mapped in
[`tools/harness/subsystems/mod-surface-1.2.5.tsv`](../../tools/harness/subsystems/mod-surface-1.2.5.tsv).

Every scenario launches the **untouched** official `minecraft-1.2.5-server.jar` (`-Xmx1g`,
`-XX:+UnlockExperimentalVMOptions -XX:hashCode=2`, default `JvmThroughput` one-core flags,
host-wide `GameSlots` slot acquisition, `nogui`, fixed `level-seed=125290040`, isolated temporary
directory, ephemeral `127.0.0.1` port) **twice sequentially** (strictly one game JVM at a time),
drives real TCP loopback sockets with polling-based bounded deadlines (no fixed sleeps), and fails
if Run 1 and Run 2 diverge by a single byte. Full `verify` and `freeze` write receipts beside the
PIN via `VerifyReceipt`. All <!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> scenarios are frozen on canonical Temurin 8
(`temurin-1.8.0_514-b01`) and cross-verified byte-for-byte on secondary JDK 21 (`21.0.13+9`).

## Usage

```text
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java verify [--variant vanilla|forge-1.2.5] [--fast] [--scenario <id>]
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java dry-run [--variant vanilla|forge-1.2.5] [--scenario <id>]
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java freeze [--variant vanilla|forge-1.2.5]
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java coverage [--variant vanilla|forge-1.2.5] [--scenario <id>]
java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java selftest
```

Fast mode (`--fast` or `WORLDLINE_VERIFY=fast`) runs one official server pass per scenario against
the frozen hashes without writing receipts; `freeze`, `dry-run`, `coverage`, and `selftest` refuse
fast mode.

## Mod-surface scope (`mod-surface-1.2.5.tsv`)

The 1.2.5 mod-surface census identifies 27 network/packet/container/tile-entity vanilla surfaces
(across `Packet`, `Packet250CustomPayload`, `Packet3Chat`, `NetServerHandler`, `NetClientHandler`,
`DataWatcher`, `Container`, `EntityPlayerMP`, `TileEntity#getDescriptionPacket`, and
`ServerConfigurationManager#sendPacketToPlayersAroundPoint`), plus 14 client-side multiplayer
packet receiver hooks. With `Packet250CustomPayload` (5 rows) reclassified from `uncovered-other`
to `covered-wire`, the census records <!-- worldline:value modsurface.125.local.status.covered_wire -->20<!-- /worldline:value --> `covered-wire` rows and `0` `uncovered-other` rows.
The <!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> scenarios map all 68 Protocol 29 server `Packet*` classes across <!-- worldline:value protocol.125.pillars -->11<!-- /worldline:value --> mod-surface pillars:

| Pillar | Scenarios | Packet IDs exercised | `mod-surface-1.2.5.tsv` & server surfaces covered |
| --- | ---: | --- | --- |
| `login-handshake` | <!-- worldline:value protocol.125.pillar.login-handshake -->4<!-- /worldline:value --> | `0xFE`, `0xFF`, `0x02`, `0x01`, `0x06`, `0xCA`, `0xC9`, `0x32`, `0x33`, `0x0D`, `0x04`, `0x68`, `0x08`, `0x2B`, `0xFA` | Protocol 29 login/handshake, Anvil chunk stream, Forge `Packet1Login` `serverMode` flag and `REGISTER` handshake compatibility |
| `custom-payload` | <!-- worldline:value protocol.125.pillar.custom-payload -->4<!-- /worldline:value --> | `0xFA`, `0x03`, `0x0C`, `0x0F`, `0x35` | `Packet250CustomPayload` (`class`, `<init>`, `channel`, `data`, `length`), `Packet`, `NetServerHandler#sendPacket`, fragmentation, bounds, pre/post-login interleaved multi-client traffic |
| `tile-entities` | <!-- worldline:value protocol.125.pillar.tile-entities -->3<!-- /worldline:value --> | `0x84`, `0x82`, `0x35`, `0x36`, `0x3D`, `0x32`, `0x33` | `TileEntity#getDescriptionPacket` (`TileEntityMobSpawner` -> `0x84`, `TileEntitySign` -> `0x82`), post-reload sign edit lock, plus chest/furnace/dispenser/brewing/enchanting/note/jukebox/piston tile entities |
| `windows` | <!-- worldline:value protocol.125.pillar.windows -->5<!-- /worldline:value --> | `0x64`, `0x65`, `0x66`, `0x67`, `0x68`, `0x69`, `0x6A`, `0x6B`, `0x6C`, `0x36` | `Container` (`Workbench`, `Chest` & `InventoryLargeChest`, `Furnace`, `BrewingStand`, `Enchantment`, `Dispenser`, `Player`), `ICrafting#updateCraftingInventoryInfo`, shift-click, outside drop (`-999`), reject/resync, S2C forced close |
| `items-nbt` | <!-- worldline:value protocol.125.pillar.items-nbt -->1<!-- /worldline:value --> | `0x67`, `0x68`, `0x66`, `0x6B`, `0x05`, `0x15`, `0x83` | Conditional GZIP `NBTTagCompound` (`CompressedStreamTools`), equipment broadcast (`0x05`), damaged tools/armor, dyed wool, potions, stack split/merge, filled map updates (`0x83`) |
| `entities` | <!-- worldline:value protocol.125.pillar.entities -->8<!-- /worldline:value --> | `0x14`, `0x15`, `0x16`, `0x17`, `0x18`, `0x19`, `0x1A`, `0x1C`, `0x1D`, `0x1F..0x23`, `0x26..0x2A`, `0x12`, `0x07`, `0x09` | `DataWatcher` types `0/1/2/4`, all 25 spawnable 1.2.5 mobs (passive, golems, hostiles, EnderDragon + EnderCrystal), all 16 vehicle/projectile/falling types, `EntityPainting`, `AttachEntity` (3 mounts), potion add/remove, motion/headYaw/collect/animations |
| `block-events` | <!-- worldline:value protocol.125.pillar.block-events -->1<!-- /worldline:value --> | `0x36`, `0x35`, `0x34`, `0x3D`, `0x0E`, `0x0F` | Note block 5 instruments/pitch, normal & sticky piston extend/retract, chest viewer count, `MultiBlockChange`, `DoorChange` (`1001/1002/1003/2000/2001`), block dig `0/2/3` |
| `explosions` | <!-- worldline:value protocol.125.pillar.explosions -->1<!-- /worldline:value --> | `0x3C`, `0x1C`, `0x08`, `0x17`, `0x18`, `0x28` | TNT (`r=4.0`) and Creeper (`r=3.0`) `Packet60Explosion` affected-block offset records, player `0x1C` velocity knockback, survival `0x08` damage |
| `weather-time` | <!-- worldline:value protocol.125.pillar.weather-time -->2<!-- /worldline:value --> | `0x04`, `0x46`, `0x47`, `0x11`, `0x12`, `0x13`, `0x09` | `UpdateTime`, `GameState` (`0` invalid bed, `1` rain start, `2` rain stop, `3` gamemode), live thunder `Packet71Weather` lightning bolt (`type=1`), bed sleep & wake |
| `abilities-creative` | <!-- worldline:value protocol.125.pillar.abilities-creative -->1<!-- /worldline:value --> | `0xCA`, `0x6B`, `0x2B`, `0x08`, `0x12`, `0x26`, `0xC8` | Creative/Survival `PlayerAbilities` flags & C2S toggle, `CreativeSetSlot` create/NBT/clear/drop-1 + survival rejection, XP bar/level/total, food/saturation drain & restore, `Statistic` `0xC8` |
| `login-kicks` | <!-- worldline:value protocol.125.pillar.login-kicks -->3<!-- /worldline:value --> | `0xFE`, `0xFF`, `0x01..0x03`, `0x09..0x10`, `0x0D`, `0x33`, `0xC9` | Duplicate login, server full, admin kick + `0xC9` offline, ban/IP-ban, whitelist, chat long/illegal/spam, illegal stance/position/speed/flying, unexpected post-login packet, death & Overworld/Nether portal `Packet9Respawn` |

## Frozen scenarios (<!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> scenarios, 2/2 official-JAR runs each)

The first 13 rows are the original baseline scenarios; their frozen SHA-256 digests and trace
files remain byte-for-byte unchanged. Rows 14–33 are the new mod-surface scenarios frozen on
canonical Temurin 8 (`temurin-1.8.0_514-b01`) and cross-verified on JDK 21 (`21.0.13+9`).

| # | Scenario | Pillar | Packets | Frozen SHA-256 |
| ---: | --- | --- | --- | --- |
| 1 | `p29-server-list-ping` | `login-handshake` | `0xFE -> 0xFF` | `8020a40dc17a9b8fd57d4626f7db103dcf823249a9040d41b78006e1bf14bf08` |
| 2 | `p29-login-protocol-rejection` | `login-handshake` | `0x02`, `0x01`, `0x03 -> 0xFF` | `50fb716173ac3f064a29b355aecc4ac5aa43e3fa7de4f01aa63959b1a3e4e5fb` |
| 3 | `p29-login-handshake-sequence` | `login-handshake` | `0x02`, `0x01`, `0x06`, `0xCA`, `0xC9`, `0x32`, `0x33`, `0x0D`, `0x04`, `0x68`, `0x08`, `0x2B` | `eec8747218dae1523cf8cff9135a7771b66f46808e84b99d6c88715b6a71df6f` |
| 4 | `p29-login-forge-handshake` | `login-handshake` | `0x02`, `0x01` (`serverMode=68066119`), pre/post-login `0xFA`, `0x33` | `060c1aa96ddb4172069a4595232f92511a06b8d928f452c534e0478572ee942f` |
| 5 | `p29-custom-payload-channels` | `custom-payload` | `0xFA` (`REGISTER`, `UNREGISTER`, 16-char channel, lengths `0/-1/1/256/32766`) | `d50fe91731783275b394a5ed668f09f34487002fd9f7cd32fe9e1ed461653e3f` |
| 6 | `p29-custom-payload-fragmented` | `custom-payload` | `0xFA` (8-segment 512B frame + 5-frame coalesced split burst) | `fa8f842cbb1dcd85d1e3213c22422f572ea353bdec19017f18910f4bbc41e3cd` |
| 7 | `p29-custom-payload-bounds` | `custom-payload` | `0xFA` (channel len `17`, len `-1`, vanilla `length=32767` desync) | `b9d13a8d479e37953555ded711298f7c7bb6c2644310135cad815dc47309b63f` |
| 8 | `p29-entity-mob-spawn-metadata` | `entities` | `0x18` (Wolf + Pig, `headYaw`, DW `0/1/2/4`), `0x28`, `0x26`, `0x1A`, `0x1D` | `76df812e9330e77be16388208cd58cc11bd4a935388caa3911ef2b5eb50f59b9` |
| 9 | `p29-entity-vehicle-pickup-named` | `entities` | `0x14`, `0x28`, `0x15`, `0x17` (cart + arrow+vel), `0x1D` | `40baebd6ec1158449aceb372eeb47c1ee06b3f0468cdae6abeb0a0a76f7f06b8` |
| 10 | `p29-window-chest-click-nbt` | `windows` | `0x64`, `0x65`, `0x66`, `0x67` (+GZIP NBT), `0x68`, `0x6A` | `65d9cf2fd3d7d1cdce818c4c031206e203bef4b78d4dbdbb91a0ac0eb2e002e7` |
| 11 | `p29-window-furnace-progressbar` | `windows` | `0x64`, `0x65`, `0x66`, `0x68`, `0x69` (init + ignited), `0x6A` | `36363c809b03ebfb1e6054e690016f15501a3c12494c5503a813c3f59f1b2675` |
| 12 | `p29-tile-entity-mob-spawner` | `tile-entities` | `0x84` (`action=1, c1=90` on place + chunk sync) | `5791cbcdceb00c3a7580902808c1a80f939e138bb2fc761fbf1a7140799f732d` |
| 13 | `p29-tile-entity-update-sign` | `tile-entities` | `0x82` (15-char, `U+00A7` -> `!?`, broadcast + chunk sync, 16-char reject) | `50cc26537b588c8287d6ea6bb0a73955b3ec8b7548e835eb8789c16eb23efb94` |
| 14 | `p29-custom-payload-interleaved` | `custom-payload` | Pre-login custom `0xFA`, 2-client interleaved `0xFA`/`0x03`/`0x0C`/`0x0F`/`0x35` | `7bc27643fe485b20c3df279cc8cc8d366ffd159bac79dcd53f9934ed06cd6a51` |
| 15 | `p29-tile-entity-all-and-sign-lock` | `tile-entities` | All 10 vanilla tile entities, `0x36` note, `0x3D` jukebox, `0x84`/`0x82` chunk sync, post-reload sign edit lock | `121f959637761eb80ca8b0677b759d92fb82409b54dff572bd88bfb12d3b9fae` |
| 16 | `p29-window-workbench-doublechest-dispenser` | `windows` | 2x2 & 3x3 workbench (`0x64` type 1), double chest (`54` slots, `0x36` lid, split, `-999` drop), dispenser (`type 3`, S2C `0x65`) | `02ef343c722c238e7ca96f7f006449ec8a82b4913cb7bf354c4b43d6494e9ca4` |
| 17 | `p29-window-brewing-stand` | `windows` | Brewing stand (`0x64` type 5, `0x68` 40 slots, `0x69` brew time `400 -> 0`, `0x67` Awkward Potion `373:1:16`) | `bfc6e1a970216dd731b61d6f40d190dff33ae861d6c1558524e884ce77e668f9` |
| 18 | `p29-window-enchanting-table` | `windows` | Enchanting table (`0x64` type 4, 0 vs 30 bookshelves `0x69` levels, C2S `0x6C`, enchanted NBT `0x67`, XP deduction `0x2B`) | `e02353a60f3c28908b464a3a05c33702122c5c3cdf55f4b267b8e7dcae135421` |
| 19 | `p29-items-damage-nbt-equipment-map` | `items-nbt` | Enchanted/damaged tool/armor/weapon NBT, `0x05` hand+armor broadcast, dyed wool & potion drops, split/merge, `0x83` MapData | `aa96b1acfc611b1cd56f399354c1887efbc018df9be8707de8260932ff64de5f` |
| 20 | `p29-entity-mobs-passive-and-golems` | `entities` | All 11 passive/utility mobs + Sheep dye/shear, Wolf tame/sit/angry, Ocelot tame/skin/sit, Snowman (`97`) & IronGolem (`99`) | `f8d48f7d964b5a73a6da2d425159a978cba5dc0aab3857e39a87df56207c8ac5` |
| 21 | `p29-entity-mobs-hostile-metadata` | `entities` | All 12 Overworld/Nether hostiles + Creeper swell, Spider climb, Blaze fire, Ghast attack + `0x17` Fireball (`63`) | `0ed3aadee70381a6ffc8ea636d516e0ea1a4c5b812847a15b1e364af45afadf8` |
| 22 | `p29-entity-end-dragon-and-crystal` | `entities` | End Portal -> `0x09` `dim=1`, `EnderDragon` (`0x18` type `63` + boss HP `16:2`), `EnderCrystal` (`0x17` type `51`) | `ab7fd75e9a305e34ddfb9924c854ffb96ffcd54662f1e9e943a039c11647f568` |
| 23 | `p29-entity-vehicles-projectiles-painting` | `entities` | `0x17` (`1,10,11,12,50,61,62,64,65,70,71,73,74,75,90`), `0x19` Painting, `0x27` AttachEntity (3 mounts), `0x29`/`0x2A` effects | `499aea70049ec86a51c6dfa951705f6c54148828779a543fe87c8fb1e4d19ce7` |
| 24 | `p29-entity-eye-of-ender-signal` | `entities` | Stronghold-enabled world -> `EyeOfEnderSignal` (`0x17` type `72`) | `04200c243d429716b7c597ba24043e8b2019ec17b83ab01444068f1f9edc1851` |
| 25 | `p29-entity-motion-collect-animation` | `entities` | `0x1F`, `0x20`, `0x21`, `0x22`, `0x23` headYaw, `0x12` (`1` swing + `7` magic crit), `0x16` Collect, `0x1C` Velocity | `82ebc075a55742f3ed70ce456df6572c2322e4fca42be2974b542d5535fa33b5` |
| 26 | `p29-block-events-and-effects` | `block-events` | `0x36` (5 note instruments + normal/sticky piston), `0x34` MultiBlockChange, `0x3D` (`1001/1002/1003/2000/2001`), `0x0E` dig `0/2/3` | `b8738f7b99d7882d5c94c1f85063429b5a8057012c60d8662a336586ead61223` |
| 27 | `p29-explosions-tnt-and-creeper` | `explosions` | TNT (`0x3C` `r=4.0`) & Creeper (`0x3C` `r=3.0`) block offsets + `0x1C` knockback + `0x08` survival damage | `99b9bad944a7252475cda7bec23686fde37bcaedf49a341ad8764410f3ca5b90` |
| 28 | `p29-weather-time-and-lightning` | `weather-time` | `0x47` live lightning bolt (`type=1, y=128`), `0x46` rain `1 -> 2 -> 1`, `0x04` time set & add | `84ffa6fb653b823fe11ba0222fa21231ccbb1ff55a6669a9beae1bee58a0a5ac` |
| 29 | `p29-bed-sleep-wake-and-invalid` | `weather-time` | `0x11` Bed sleep (self + observer), `0x13(3)` wake -> `0x12(3)`, broken bed respawn -> `0x46(0)` + `0x09` | `53fe120010cf0c9d550f668e0b0273ea15d80b7e8bf1030fc0d109acbbffbb2b` |
| 30 | `p29-abilities-creative-xp-health` | `abilities-creative` | `0xCA` creative/survival + C2S toggle, `0x6B` CRUD + survival reject, `0x2B` XP, `0x08` hunger/beef, `0xC8` Statistic | `c83eb561cd2fd8520305231a7b332124100b81f035ec63a07859cfc54a72edf0` |
| 31 | `p29-kicks-access-and-policy` | `login-kicks` | Online `0xFE` ping (`1/2`), duplicate login, server full, admin kick + `0xC9` offline, ban, IP-ban, whitelist kick/allow | `315d36db0c1e038af86a89c23ca216db671d5b767f7a9964c93c3ce3f57944d8` |
| 32 | `p29-kicks-chat-move-and-protocol` | `login-kicks` | 8 gameplay kicks (chat long/illegal/spam, stance/pos/speed/fly, unexpected `0x02`) + `/me`, `/tell`, height-256, bad hotbar | `2b8fce5cfe58ca10a8e6437ed8d14c9ea31dee85790d45206e3828c45fbc8969` |
| 33 | `p29-respawn-death-and-nether` | `login-kicks` | Survival death `0x09` (`dim=0`), Nether portal `0x09` (`dim=-1`) + `0x33`, Overworld return `0x09` (`dim=0`) | `1511eed75973165f04acaa01fe64f500a03dc29f931795e4d801948fb4c62b4a` |

## Official-JAR JaCoCo 0.8.12 protocol coverage (before vs after)

Measured by running `Protocol29Oracle.java coverage` with the JaCoCo 0.8.12 Java agent attached to
the untouched official `minecraft-1.2.5-server.jar` on canonical Temurin 8 (`1.8.0_514-b01`),
comparing the 13 baseline scenarios against the expanded 33-scenario suite.

### Summary totals

| Scope | Metric | Before (13 scenarios) | After (33 scenarios) | Delta |
| --- | --- | ---: | ---: | ---: |
| Protocol classes (`86` classes) | Instructions | `9,094 / 15,264` (`59.6%`) | `12,094 / 15,264` (`79.2%`) | `+19.6 pp` |
| Protocol classes (`86` classes) | Branches | `607 / 1,156` (`52.5%`) | `875 / 1,156` (`75.7%`) | `+23.2 pp` |
| Protocol classes (`86` classes) | Lines | `2,025 / 3,479` (`58.2%`) | `2,621 / 3,479` (`75.3%`) | `+17.1 pp` |
| Protocol classes (`86` classes) | Methods | `355 / 662` (`53.6%`) | `444 / 662` (`67.1%`) | `+13.5 pp` |
| Concrete `Packet*` subclasses (`68`) | Covered classes | `50 / 68` (`73.5%`) | `68 / 68` (`100.0%`) | `+18 classes` |
| Full official server JAR (`721` classes) | Instructions | `75,855 / 212,407` (`35.7%`) | `131,619 / 212,407` (`62.0%`) | `+26.3 pp` |
| Full official server JAR (`721` classes) | Branches | `5,298 / 21,067` (`25.1%`) | `10,203 / 21,067` (`48.4%`) | `+23.3 pp` |
| Full official server JAR (`721` classes) | Lines | `13,167 / 34,741` (`37.9%`) | `22,138 / 34,741` (`63.7%`) | `+25.8 pp` |
| Full official server JAR (`721` classes) | Methods | `2,297 / 5,587` (`41.1%`) | `3,639 / 5,587` (`65.1%`) | `+24.0 pp` |

All 18 previously uncovered `Packet*` classes (`Packet9Respawn`, `Packet11PlayerPosition`,
`Packet12PlayerLook`, `Packet17Sleep`, `Packet18Animation`, `Packet22Collect`,
`Packet25EntityPainting`, `Packet32EntityLook`, `Packet34EntityTeleport`, `Packet39AttachEntity`,
`Packet41EntityEffect`, `Packet42RemoveEntityEffect`, `Packet52MultiBlockChange`,
`Packet60Explosion`, `Packet61DoorChange`, `Packet71Weather`, `Packet108EnchantItem`, and
`Packet131MapData`) moved from `0%` to covered (`68/68`).

### Protocol class group breakdown (`86` classes)

| Group | Classes | Instructions (before -> after) | Branches (before -> after) | Lines (before -> after) |
| --- | ---: | ---: | ---: | ---: |
| `Packet*` (base + 68 subclasses + `PacketCount`) | 70 | `56.1% -> 71.4%` (`3,293 -> 4,190 / 5,866`) | `56.0% -> 69.2%` (`131 -> 162 / 234`) | `53.4% -> 69.4%` (`895 -> 1,163 / 1,675`) |
| `Net*` / `Network*` handlers & transport | 9 | `63.0% -> 80.2%` (`2,641 -> 3,362 / 4,191`) | `46.5% -> 69.2%` (`198 -> 295 / 426`) | `60.7% -> 74.0%` (`529 -> 645 / 872`) |
| `EntityTracker*` / `PlayerManager` / `PlayerInstance` / `ServerConfigurationManager` | 5 | `60.9% -> 90.5%` (`2,815 -> 4,179 / 4,619`) | `56.6% -> 87.6%` (`256 -> 396 / 452`) | `65.2% -> 91.2%` (`524 -> 733 / 804`) |
| `DataWatcher` / `CompressedStreamTools` | 2 | `58.7% -> 61.7%` (`345 -> 363 / 588`) | `50.0% -> 50.0%` (`22 -> 22 / 44`) | `60.2% -> 62.5%` (`77 -> 80 / 128`) |

### Selected server handler & container deltas

| Class | Instructions (before -> after) | Branches (before -> after) | Methods (before -> after) |
| --- | ---: | ---: | ---: |
| `NetServerHandler` | `1,408 -> 2,124 / 2,504` (`84.8%`) | `131 -> 225 / 326` (`69.0%`) | `22 -> 29 / 31` (`93.5%`) |
| `ServerConfigurationManager` | `868 -> 1,493 / 1,798` (`83.0%`) | `41 -> 80 / 108` (`74.1%`) | `35 -> 45 / 55` (`81.8%`) |
| `EntityTracker` | `333 -> 463 / 468` (`98.9%`) | `51 -> 71 / 76` (`93.4%`) | `8 -> 9 / 9` (`100.0%`) |
| `EntityTrackerEntry` | `854 -> 1,191 / 1,279` (`93.1%`) | `111 -> 155 / 168` (`92.3%`) | `10 -> 11 / 12` (`91.7%`) |
| `PlayerManager` | `432 -> 564 / 574` (`98.3%`) | `28 -> 51 / 54` (`94.4%`) | `9 -> 10 / 10` (`100.0%`) |
| `PlayerInstance` | `328 -> 468 / 500` (`93.6%`) | `25 -> 39 / 46` (`84.8%`) | `7 -> 7 / 7` (`100.0%`) |
| `EntityPlayerMP` | `686 -> 1,319 / 1,463` (`90.2%`) | `52 -> 95 / 134` (`70.9%`) | `24 -> 50 / 54` (`92.6%`) |
| `ItemInWorldManager` | `188 -> 534 / 560` (`95.4%`) | `17 -> 48 / 70` (`68.6%`) | `9 -> 13 / 13` (`100.0%`) |
| `ContainerEnchantment` | `0 -> 486 / 585` (`83.1%`) | `0 -> 54 / 82` (`65.9%`) | `0 -> 6 / 8` (`75.0%`) |
| `ContainerWorkbench` | `0 -> 225 / 309` (`72.8%`) | `0 -> 21 / 46` (`45.7%`) | `0 -> 4 / 5` (`80.0%`) |
| `ContainerDispenser` | `0 -> 103 / 165` (`62.4%`) | `0 -> 10 / 24` (`41.7%`) | `0 -> 2 / 3` (`66.7%`) |
| `ContainerBrewingStand` | `0 -> 159 / 266` (`59.8%`) | `0 -> 10 / 40` (`25.0%`) | `0 -> 3 / 5` (`60.0%`) |
| `TileEntitySign` | `92 -> 129 / 140` (`92.1%`) | `2 -> 5 / 6` (`83.3%`) | `4 -> 5 / 5` (`100.0%`) |

## Official 1.2.5 bytecode findings verified live

- **`Packet250CustomPayload (0xFA)` (`gl.class`)**: reads channel with `Packet.readString(in, 16)`
  (max 16 UTF-16 code units; `17` throws `Received string length longer than maximum allowed`,
  `-1` throws `Received string length is less than zero!`), reads a signed 16-bit `length`, and
  reads payload bytes only when `length > 0 && length < 32767`. Consequently, `length == 0` and
  `length == -1` consume zero bytes cleanly, `32766` is the maximum valid payload size, and
  `length == 32767` (`Short.MAX_VALUE`) leaves any trailing bytes unconsumed so the first payload
  byte is parsed as the next packet ID (`Bad packet id`). Both `NetLoginHandler` (`hu`) and
  `NetServerHandler` (`mm`) inherit `NetHandler.a(gl)` as a silent no-op (pre-login `0xFA` does
  not trigger `Protocol error`).
- **Login and Forge handshake (`hu.class`, `pk.class`)**: `NetLoginHandler.a(pk)` rejects protocol
  `< 29` with `"Outdated client!"` and `> 29` with `"Outdated server!"`. Vanilla `NetLoginHandler`
  ignores C2S `Packet1Login.serverMode` (where Forge 3.3.8.152 sends magic value `68066119` /
  `0x040EA547`), truncates `worldHeight` `256` via `i2b` to byte `0`, broadcasts the join chat
  message *before* adding the player to `playerEntities` (so a joining player does not receive
  their own join chat), and streams `0x33` Anvil chunks plus `0x08`/`0x2B` only once the client
  acknowledges `0x0D` and drives `0x0A` flying ticks (`EntityPlayerMP.onUpdateEntity(true)`
  dequeues one chunk from `loadedChunks` per flying packet).
- **DataWatcher types (`vh.class`)**: All seven type tags (`0..6`) are registered in `vh.<clinit>`,
  but vanilla 1.2.5 entities only instantiate types `0` (Byte), `1` (Short), `2` (Int), and `4`
  (String, `EntityTameable` owner name on Wolf/Ocelot). `EntityWolf` spawns with initial `18:2=0`
  and updates `18:2=8` via `0x28` on its first AI tick.
- **Container clicks, enchanting, double chests, and GZIP ItemStack NBT (`mm.class`, `gi.class`,
  `lx.class`, `aaq.class`, `afv.class`)**: Conditional GZIP-compressed NBT is serialized only for
  the 49 vanilla damageable item IDs (`Item.isDamageable() || func_46003_i()`). `NBTTagCompound`
  serializes map entries in Java `HashMap` bucket order (`"lvl"` before `"id"` inside enchantment
  entries). `InventoryLargeChest.getInvName()` sends `"Large chest"` (`0x64` type `0`, `54` slots).
  `ContainerEnchantment` uses an unseeded `Random`, capping bookshelves at 30 (0 shelves guarantees
  slot 2 level in `1..5`; 30 shelves guarantees `16..50`), so the trace validates structural
  enchantment NBT (`tag/ench` entries `>= 1`) and XP deduction deterministically.
- **Tile entities and sign edit lock (`dx.class`, `aav.class`, `vp.class`, `vq.class`)**: Only
  `TileEntityMobSpawner` (`0x84`, `action=1`, `c1=EntityList.getEntityID(mobID)`, `c2=0`, `c3=0`)
  and `TileEntitySign` (`0x82`, 4 lines) override `TileEntity.getDescriptionPacket()` in vanilla
  1.2.5. `TileEntitySign.isEditable` transitions to `false` only inside `readFromNBT()`, and
  `ChunkProviderServer.dropChunk` protects chunks within 128 blocks of spawn; unloading and
  reloading a sign outside that 128-block radius locks subsequent `0x82` edits.
- **Portals, explosions, stats, and access control (`mm.class`, `eq.class`, `fv.class`, `fy.class`,
  `ga.class`, `qx.class`)**:
  - `EntityPlayer.timeUntilPortal` initializes to `20` on spawn/respawn; entering a Nether portal
    before draining `timeUntilPortal` to `0` causes `setInPortal()` to reset it to `10` every tick.
  - `BlockEndPortal.onEntityCollidedWithBlock` runs inside `NetServerHandler.handleFlying`'s
    `moveEntity`, after which line 218 overwrites the End arrival coordinates with the Overworld
    portal coordinates; placing the Overworld End Portal at `(100, 49, 0)` avoids the resulting
    `> 10`-block movement kick.
  - `Packet60Explosion (0x3C)` carries only `(x, y, z, radius, count, byte[count*3])`; player
    explosion knockback arrives separately via `Packet28EntityVelocity (0x1C)`.
  - `EntityPlayerMP.addStat` emits `Packet200Statistic (0xC8)` only for stats with
    `isIndependent == false` (such as `StatList.objectUseStats` on block placement), skipping
    `distanceWalkedStat`, `jumpStat`, and `dropStat`.
  - `ServerConfigurationManager.whiteListEnforced` is read from `server.properties` at boot; the
    console `whitelist on` command writes the file without toggling the live field.
  - `ItemEnderPearl` refuses Creative mode (`capabilities.isCreativeMode`), and `EntityPlayerMP`
    grants `ticksOfInvuln = 60` (3s) post-login invulnerability blocking `/kill`.
  - `BlockDoor` (`1003`) and `ItemInWorldManager` (`2001`) call `playAuxSFXAtEntity(player, ...)`,
    excluding the acting player and broadcasting `0x3D` to observers only.

## Honest gaps

- **Forge runtime responses on `0xFA`:** The vanilla PIN exercises the untouched 1.2.5 dedicated
  server (`variant=vanilla`), where `NetHandler.a(gl)` is a no-op. Server-side `REGISTER`/
  `UNREGISTER` tracking, S2C `0xFA` `"REGISTER"` / `"Forge"` mod-list negotiation, missing-mod kicks,
  Forge `PacketEntitySpawn`, and mod-dispatched custom payloads run in the dedicated
  [`1.2.5/forge-1.2.5/protocol`](#forge-125-protocol-suite-125forge-125protocol) variant below.
- **Client-side multiplayer hooks (`14` rows in `mod-surface-1.2.5.tsv`):** While this suite drives
  the server-side wire producers (`0x69`, `0x12`, `0x1F..0x22`, `0x1C`, `0x17`, `0x26`, `0x2A`,
  `0x08`, `0x67+NBT`) on the official server JAR, the 14 client-only receiver methods
  (`NetClientHandler` dispatch targets such as `Container#updateProgressBar`,
  `Entity#setVelocity`, `EntityLiving#handleHealthUpdate`, `EntityLiving#removePotionEffect`,
  `FoodStats#setFoodLevel`) live only in `minecraft-1.2.5-client.jar` and remain `uncovered-client`
  until a 1.2.5 multiplayer client lockstep runner executes them.
- **Abstract base `Packet30Entity (0x1E)`:** Never instantiated directly on the wire by the 1.2.5
  server; it is exercised through its concrete subclasses `Packet31RelEntityMove (0x1F)`,
  `Packet32EntityLook (0x20)`, and `Packet33RelEntityMoveLook (0x21)`.
- **`EntityGiantZombie` (type `53`):** Has no spawn egg in `EntityList` and never spawns naturally
  in untouched vanilla 1.2.5.
- **`Packet70Bed(4, 0)` (End credits):** Emitted only when entering an End exit portal created by
  defeating the flying `EnderDragon` inside The End (`dimension=1`).
- **Unused vanilla DataWatcher wire types (`3`, `5`, `6`):** Float, ItemStack, and
  ChunkCoordinates DataWatcher entries are decoded by `Protocol29Codec`, but no untouched vanilla
  1.2.5 entity registers those types via `DataWatcher.addObject`.
- **Mod-extended `0x84` actions and NBT tile-entity payloads:** Vanilla 1.2.5 `Packet132TileEntityData`
  carries three fixed `int` fields (`c1..c3`) and only `TileEntityMobSpawner` (`action=1`) emits
  it. Forge 3.3.8.152 `TileEntity.onDataPacket(qq, vp)` dispatch for custom actions is covered in
  [`1.2.5/forge-1.2.5/protocol`](#forge-125-protocol-suite-125forge-125protocol) (`p29-forge-tile-entity-0x84`).
- **Online-mode authentication and RCON/Query:** All scenarios run with `online-mode=false` (`0x02`
  reply `"-"`) so no network access to Mojang auth servers is required, and without RCON/GS4 query
  sockets.
- **S2C-only `readPacketData` / C2S-only `writePacketData` halves:** Inside the 68 concrete
  `Packet*` classes, server-only methods run (`writePacketData` for S2C packets, `readPacketData`
  for C2S packets), while the unused opposite-direction serializer methods remain unexecuted on a
  dedicated server JAR.

## Forge 1.2.5 protocol suite (`1.2.5/forge-1.2.5/protocol`)

Worldline pins a dedicated Protocol 29 Forge variant (`1.2.5/forge-1.2.5/protocol`) under
[`evidence/1.2.5/forge-1.2.5/protocol/`](../../evidence/1.2.5/forge-1.2.5/protocol/suite.tsv),
leaving `1.2.5/vanilla/protocol` unchanged. Each scenario overlays
`forge-3.3.8.152-server-1.2.5` (`1642ef6d...`) onto the official `minecraft-1.2.5-server.jar`
with the reproducible first-party probe mod `worldline-probe-forge-125`
(`639198ec...`, source under [`loaders/probes/forge125/`](../../loaders/probes/forge125/)) on canonical
Temurin 8 (`temurin-1.8.0_514-b01`, `-XX:+UnlockExperimentalVMOptions -XX:hashCode=2`), running
twice sequentially per scenario (`evidence.sha256=24005e19bebe9232e15468cc8217546cde84f8c06176223aed14279b29ef62e8`).

```text
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java verify --variant forge-1.2.5 [--fast]
WORLDLINE_TWIN_JAVA=local/toolchains/jdk8 java -Xmx1g oracles/protocol/protocol125/Protocol29Oracle.java coverage --variant forge-1.2.5
```

### Frozen Forge scenarios (5 scenarios, 2/2 runs each)

| # | Scenario | Pillar | Forge packets and handlers exercised | Frozen SHA-256 |
| ---: | --- | --- | --- | --- |
| 1 | `p29-forge-login-handshake` | `forge-login` | Vanilla kick, `Size: -1` kick, non-4096 kick, `0xFA` `REGISTER` (`WL:FORGE`/`WL:FML`), `PacketModList` (`has4096=true`), `LOGIN_READY` | `60a1393adbc6a9b171aabc3c93609535281d9495a5e5f85412a95327683cfd2a` |
| 2 | `p29-forge-custom-payload-channels` | `forge-custom-payload` | `REGISTER` / `UNREGISTER` sub-packets, `MessageManager` / `IPacketHandler` (`WL:FORGE`), `BaseMod.onPacket250Received` (`WL:FML`) | `806a8fb6d57f678ddadc1db72d4f2b5b4babe7518534e04ab8100985cb7bcb42` |
| 3 | `p29-forge-missing-mods-kick` | `forge-login` | `PacketMissingMods` (`0xFA` `"Forge"` type `3`) on empty mod list and mismatched probe version, `left the game.` chat, post-kick login health | `56809513834f9f76b811b1809f9a993640203996b6a385916a94f42f1c26bd47` |
| 4 | `p29-forge-tile-entity-0x84` | `forge-tile-entity` | Probe `TileEntity` initial `0x84` (`1,101,202,303`), C2S `0x84` -> `onDataPacket` (`7,11,22,1033`), missing-TE server warning, second-client chunk sync | `68af1eeb67c0cc9b081677134b18f70056dbf7223eb0a6299986a54056429b94` |
| 5 | `p29-forge-dimension-and-entity-spawn` | `forge-dim-entity` | `0xFA` `"Forge"` type `1` `PacketEntitySpawn` (`typeID=200`, `DataWatcher`, `IThrowableEntity`, `ISpawnHandler`), `0x1D` destroy, Overworld <-> Nether `0x09` + `onClientDimensionChanged` | `4973fe7fc2756b167eeea5225487a9f5fb71f4afc25845ef13fa6bfeee644c63` |

### Verified Forge 3.3.8.152 bytecode findings

- **Forge 4096 block-change wire width (`vf.class` / `Packet53BlockChange`):** Forge build
  `#136+` widens `Packet53BlockChange` (`0x35`) `blockId` on the wire from an unsigned byte to a
  4-byte `int`, so `--variant forge-1.2.5` decodes `0x35` with a 4-byte block ID while `vanilla`
  keeps the 1-byte layout.
- **`0xFA` Forge/FML login negotiation (`PacketHandlerServer`, `PacketModList`,
  `PacketMissingMods`):** `NetLoginHandler` expects `Packet1Login.serverMode == 68066119`
  (`0x040EA547`), otherwise disconnecting with `"This server requires you to have Minecraft Forge
  installed. http://MinecraftForge.net/"`. C2S `PacketModList` (`"Forge"` type `2`) checks
  negative mod-list sizes (`"Invalid mod list response, Size: -1"`), rejects `has4096 == false`
  (`"Must have Forge build #136+ (4096 fix) to connect to this server"`), and returns
  `PacketMissingMods` (`"Forge"` type `3`) when required `NetworkMod.clientSideRequired()` entries
  are missing or mismatched, closing the socket and broadcasting `§e<user> left the game.` to active
  clients without emitting a disconnect log line.
- **Custom channel registration (`MessageManager` vs `FMLServerHandler`):**
  `MessageManager.getInstance().registerChannel` / `unregisterChannel` emit S2C `0xFA`
  `"REGISTER"` / `"UNREGISTER"` payloads and track per-connection Forge `IPacketHandler` targets
  independently of `ModLoader.registerPacketChannel` / `ModLoader.isChannelActive` (`WL:FML`).
- **`0x84` tile-entity dispatch (`NetServerHandler.a(vp)` / `TileEntity.onDataPacket`):**
  Forge hooks `NetServerHandler` to forward incoming `0x84` packets at existing loaded tile
  entities to `TileEntity.onDataPacket(NetworkManager, Packet132TileEntityData)` while logging
  `Received a TileEntityData packet for a location that did not have a TileEntity:` when no tile
  entity exists at the target coordinates.
- **Forge `PacketEntitySpawn` and Nether world height:** Entities registered via
  `MinecraftForge.registerEntity` (`typeID=200`, `> 127`) emit `0xFA` `"Forge"` type `1` carrying
  `(modId, entityId, typeId, posXYZ, yaw, pitch, yawHead, DataWatcher, throwerId, velocityXYZ)`
  followed by custom `ISpawnHandler` data (`0x125f0125` and `"forge-spawn-probe"`). On dimension
  transfer to Nether (`dim=-1`), `World.getHeight()` (`ge.y()`) returns `128` (`hasNoSky == true`)
  in `Packet9Respawn (0x09)`, and `FMLServerHandler.announceDimensionChange` invokes
  `IConnectionHandler.onClientDimensionChanged`.

### JaCoCo 0.8.12 Forge protocol coverage

Measured by `Protocol29Oracle.java coverage --variant forge-1.2.5` over the 5 frozen scenarios
(`787` analyzed classes across official server, Forge 3.3.8.152, and `worldline-probe-forge-125`):
- **Protocol and Forge handler slice (`105` classes):** `10,744 / 21,034` instructions (`51.1%`),
  `697 / 1,662` branches (`41.9%`), `2,396 / 4,804` lines (`49.9%`), `417 / 907` methods
  (`46.0%`), `42 / 74` packet classes.
- **Total overlaid archive (`787` classes):** `69,867 / 232,253` instructions (`30.1%`),
  `4,237 / 22,989` branches (`18.4%`), `12,132 / 39,278` lines (`30.9%`), `2,183 / 6,549`
  methods (`33.3%`).

| Class | Instructions | Branches | Lines | Methods |
| --- | ---: | ---: | ---: | ---: |
| `forge/ForgeHooksServer` | `150 / 168` | `11 / 12` | `39 / 43` | `5 / 6` |
| `forge/PacketHandlerServer` | `360 / 413` | `24 / 28` | `68 / 78` | `6 / 7` |
| `forge/MessageManager` | `185 / 241` | `16 / 28` | `46 / 61` | `10 / 13` |
| `forge/MessageManager.ConnectionInstance` | `164 / 273` | `10 / 34` | `42 / 65` | `8 / 11` |
| `forge/packets/PacketEntitySpawn` | `215 / 306` | `12 / 26` | `49 / 66` | `3 / 5` |
| `forge/packets/PacketModList` | `120 / 238` | `11 / 24` | `28 / 45` | `4 / 5` |
| `forge/packets/PacketMissingMods` | `8 / 10` | `1 / 2` | `3 / 3` | `2 / 2` |
| `forge/packets/PacketOpenGUI` | `0 / 184` | `0 / 2` | `0 / 35` | `0 / 6` |
| `cpw/mods/fml/server/FMLServerHandler` | `363 / 721` | `32 / 80` | `84 / 154` | `28 / 44` |
| `cpw/mods/fml/common/FMLCommonHandler` | `449 / 842` | `27 / 54` | `105 / 186` | `26 / 37` |
| `net/minecraft/src/Packet132TileEntityData` | `92 / 92` | `0 / 0` | `30 / 30` | `6 / 6` |
| `net/minecraft/src/Packet250CustomPayload` | `63 / 63` | `3 / 6` | `16 / 16` | `5 / 5` |
| `mod_WorldlineForgeProto` | `378 / 388` | `21 / 36` | `73 / 76` | `12 / 12` |
| `WorldlineProbeForgeTileEntity` | `158 / 223` | `2 / 14` | `29 / 47` | `4 / 10` |
| `WorldlineProbeForgeEntity` | `74 / 131` | `0 / 6` | `24 / 40` | `6 / 10` |

### Remaining uncovered Forge protocol branches

- **`forge/packets/PacketOpenGUI` (`0 / 184` instructions, `0 / 6` methods):** Server-side mod GUI
  opening (`EntityPlayer.openGui` -> `"Forge"` type `4`) is not yet wired to a probe `IGuiHandler`
  container scenario in the 5-scenario Forge baseline.
- **Client-side deserializers (`PacketEntitySpawn`, `PacketModList`, `PacketMissingMods`):**
  `readData` / `execute` halves and non-throwable (`throwerId == 0`) branches execute on a client
  JVM rather than a dedicated server.
- **Diagnostic and static-helper branches (`PacketHandlerServer`, `MessageManager`):** `DEBUG`
  logging branches, static `sendPacket` helper overloads, and unused channel cleanup branches remain
  unexercised in the current 5 scenarios.
- **Vanilla packet baseline (`32 / 74` packet classes at `0` methods in the Forge run):** Unchanged
  vanilla packet IDs remain covered by `1.2.5/vanilla/protocol` (`68 / 68` concrete vanilla packets).
