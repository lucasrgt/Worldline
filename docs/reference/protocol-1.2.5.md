---
title: Minecraft 1.2.5 mod-scoped Protocol 29 suite
description: Frozen Protocol 29 wire smoke scenarios scoped to the 1.2.5 mod surface, verified twice sequentially against the untouched official 1.2.5 server JAR.
status: stable
since: 2.0
---

# Minecraft 1.2.5 mod-scoped Protocol 29 suite

Worldline pins a dedicated Protocol 29 (`1.2.5/vanilla/protocol`) smoke suite under
[`evidence/1.2.5/vanilla/protocol/`](../../evidence/1.2.5/vanilla/protocol/suite.tsv) executed by
[`tools/harness/protocol125/Protocol29Oracle.java`](../../tools/harness/protocol125/Protocol29Oracle.java).
Unlike Beta 1.7.3's 577-row general server suite (kept unchanged under
`evidence/b1.7.3/vanilla/protocol/`), this suite is strictly scoped to the five Protocol 29 wire
surfaces that Minecraft 1.2.5 mods rely on in
[`tools/harness/subsystems/mod-surface-1.2.5.tsv`](../../tools/harness/subsystems/mod-surface-1.2.5.tsv).

Every scenario launches the **untouched** official `minecraft-1.2.5-server.jar` (`-Xmx1g`,
`-XX:+UnlockExperimentalVMOptions -XX:hashCode=2`, default `JvmThroughput` one-core flags,
host-wide `GameSlots` slot acquisition, `nogui`, fixed `level-seed=125290040`, isolated temporary
directory, ephemeral `127.0.0.1` port) **twice sequentially** (strictly one game JVM at a time),
drives real TCP loopback sockets with bounded deadlines, and fails if Run 1 and Run 2 diverge by a
single byte. Full `verify` and `freeze` write receipts beside the PIN via `VerifyReceipt`.

## Usage

```text
java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java verify [--fast] [--scenario <id>]
java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java dry-run [--scenario <id>]
java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java freeze
java -Xmx1g tools/harness/protocol125/Protocol29Oracle.java selftest
```

Fast mode (`--fast` or `WORLDLINE_VERIFY=fast`) runs one official server pass per scenario against
the frozen hashes without writing receipts; `freeze`, `dry-run`, and `selftest` refuse fast mode.

## Mod-surface scope (`mod-surface-1.2.5.tsv`)

The 1.2.5 mod-surface census identifies 27 network/packet/container/tile-entity vanilla surfaces
(across `Packet`, `Packet250CustomPayload`, `Packet3Chat`, `NetServerHandler`, `NetClientHandler`,
`DataWatcher`, `Container`, `EntityPlayerMP`, `TileEntity#getDescriptionPacket`, and
`ServerConfigurationManager#sendPacketToPlayersAroundPoint`), including the five previously
`uncovered-other` `Packet250CustomPayload` rows and the multiplayer-only client/container hooks
(`Container#updateProgressBar`, `EntityLiving#handleHealthUpdate`, `DataWatcher` byte/short/int
accessors). The suite maps those surfaces to five Protocol 29 pillars:

| Pillar | Scenarios | Packet IDs exercised | `mod-surface-1.2.5.tsv` surfaces covered |
| --- | ---: | --- | --- |
| `custom-payload` | 3 | `0xFA`, `0x03` | `Packet250CustomPayload` (`class`, `<init>`, `channel`, `data`, `length`), `Packet`, `NetServerHandler#sendPacket`, `NetClientHandler#addToSendQueue` |
| `entities` | 2 | `0x14`, `0x15`, `0x17`, `0x18`, `0x1A`, `0x1D`, `0x26`, `0x28`, `0x07`, `0x0E`, `0x0F`, `0x13` | `DataWatcher` (`addObject`, `updateObject`, `getWatchableObjectByte/Short/Int`), `Entity#dataWatcher`, `EntityLiving#handleHealthUpdate`, `Entity#setVelocity`, `EntityArrow` spawn + velocity |
| `windows` | 2 | `0x64`, `0x65`, `0x66`, `0x67`, `0x68`, `0x69`, `0x6A`, `0x6B`, `0x46` | `Container` (`windowId`, `slotClick`, `transferStackInSlot`, `mergeItemStack`, `onCraftGuiOpened/Closed`, `updateCraftingResults`, `updateProgressBar`), `ICrafting#updateCraftingInventoryInfo`, `EntityPlayerMP#currentWindowId`, `ItemStack` GZIP NBT (`NBTTagCompound`, `CompressedStreamTools`) |
| `tile-entities` | 2 | `0x82`, `0x84`, `0x35` | `TileEntity#getDescriptionPacket` (`TileEntityMobSpawner` -> `0x84`, `TileEntitySign` -> `0x82`), `Packet#isChunkDataPacket` |
| `login-handshake` | 4 | `0xFE`, `0xFF`, `0x02`, `0x01`, `0x06`, `0xCA`, `0xC9`, `0x32`, `0x33`, `0x0D`, `0x04`, `0x68`, `0x08`, `0x2B`, `0xFA` | Protocol 29 login/handshake, Anvil chunk stream, Forge `Packet1Login` `serverMode` flag and `REGISTER` handshake compatibility |

## Frozen scenarios (13 scenarios, 2/2 official-JAR runs each)

| Scenario | Pillar | Packets | Frozen SHA-256 |
| --- | --- | --- | --- |
| `p29-server-list-ping` | `login-handshake` | `0xFE -> 0xFF` | `8020a40dc17a9b8fd57d4626f7db103dcf823249a9040d41b78006e1bf14bf08` |
| `p29-login-protocol-rejection` | `login-handshake` | `0x02`, `0x01`, `0x03 -> 0xFF` | `50fb716173ac3f064a29b355aecc4ac5aa43e3fa7de4f01aa63959b1a3e4e5fb` |
| `p29-login-handshake-sequence` | `login-handshake` | `0x02`, `0x01`, `0x06`, `0xCA`, `0xC9`, `0x32`, `0x33`, `0x0D`, `0x04`, `0x68`, `0x08`, `0x2B` | `eec8747218dae1523cf8cff9135a7771b66f46808e84b99d6c88715b6a71df6f` |
| `p29-login-forge-handshake` | `login-handshake` | `0x02`, `0x01` (`serverMode=68066119`), pre/post-login `0xFA` (`REGISTER`, `Forge`), `0x33` | `060c1aa96ddb4172069a4595232f92511a06b8d928f452c534e0478572ee942f` |
| `p29-custom-payload-channels` | `custom-payload` | `0xFA` (`REGISTER`, `UNREGISTER`, 16-char channel, lengths `0/-1/1/256/32766`) | `d50fe91731783275b394a5ed668f09f34487002fd9f7cd32fe9e1ed461653e3f` |
| `p29-custom-payload-fragmented` | `custom-payload` | `0xFA` (8-segment fragmented 512B frame + 5-frame coalesced split burst) | `fa8f842cbb1dcd85d1e3213c22422f572ea353bdec19017f18910f4bbc41e3cd` |
| `p29-custom-payload-bounds` | `custom-payload` | `0xFA` (channel len `17`, len `-1`, vanilla `length=32767` desync) | `b9d13a8d479e37953555ded711298f7c7bb6c2644310135cad815dc47309b63f` |
| `p29-entity-mob-spawn-metadata` | `entities` | `0x18` (Wolf + Pig, `headYaw`, DataWatcher types `0/1/2/4`), `0x28`, `0x26`, `0x1A`, `0x1D` | `76df812e9330e77be16388208cd58cc11bd4a935388caa3911ef2b5eb50f59b9` |
| `p29-entity-vehicle-pickup-named` | `entities` | `0x14`, `0x28` (sneak/sprint flags), `0x15`, `0x17` (`thrower=0` cart + `thrower>0` arrow+vel), `0x1D` | `40baebd6ec1158449aceb372eeb47c1ee06b3f0468cdae6abeb0a0a76f7f06b8` |
| `p29-window-chest-click-nbt` | `windows` | `0x64`, `0x65`, `0x66` (normal + shift + mismatch), `0x67` (+GZIP NBT), `0x68`, `0x6A` | `65d9cf2fd3d7d1cdce818c4c031206e203bef4b78d4dbdbb91a0ac0eb2e002e7` |
| `p29-window-furnace-progressbar` | `windows` | `0x64`, `0x65`, `0x66`, `0x68`, `0x69` (initial `0/0/0` + ignited `fuelTotal=1600`, burn/cook > 0), `0x6A` | `36363c809b03ebfb1e6054e690016f15501a3c12494c5503a813c3f59f1b2675` |
| `p29-tile-entity-mob-spawner` | `tile-entities` | `0x84` (`TileEntityMobSpawner` `action=1, c1=90, c2=0, c3=0` on place + chunk sync) | `5791cbcdceb00c3a7580902808c1a80f939e138bb2fc761fbf1a7140799f732d` |
| `p29-tile-entity-update-sign` | `tile-entities` | `0x82` (15-char max, disallowed `U+00A7` -> `!?`, broadcast + chunk sync, 16-char wire rejection) | `50cc26537b588c8287d6ea6bb0a73955b3ec8b7548e835eb8789c16eb23efb94` |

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
  acknowledges `0x0D` and sends `0x0A` flying ticks.
- **DataWatcher types (`vh.class`)**: All seven type tags (`0..6`) are registered in `vh.<clinit>`,
  but vanilla 1.2.5 entities only ever instantiate types `0` (Byte), `1` (Short), `2` (Int), and
  `4` (String, `EntityTameable` owner name on Wolf/Ocelot). `EntityWolf` spawns with initial
  `18:2=0` and updates `18:2=8` via `0x28` on its first AI tick.
- **Container clicks and GZIP ItemStack NBT (`mm.class`, `gi.class`, `lx.class`)**: Conditional
  GZIP-compressed NBT is serialized only for the 49 vanilla damageable item IDs
  (`Item.isDamageable() || func_46003_i()`). `NBTTagCompound` serializes map entries in Java
  `HashMap` bucket order (`"lvl"` before `"id"` inside enchantment entries). On accepted clicks
  (`0x6A accepted=true`), `NetServerHandler` sets `EntityPlayerMP.isChangingQuantityOnly = true`,
  suppressing redundant self-`0x67` updates; on mismatched clicks (`0x6A accepted=false`), the
  server still applies `slotClick`, sends full `0x68` + cursor `0x67 (-1, -1)` resync, and blocks
  further clicks until the client confirms with C2S `0x6A`.
- **Tile entities (`dx.class`, `aav.class`, `vp.class`, `vq.class`)**: Only `TileEntityMobSpawner`
  (`0x84`, `action=1`, `c1=EntityList.getEntityID(mobID)`, `c2=0`, `c3=0`) and `TileEntitySign`
  (`0x82`, 4 lines) override `TileEntity.getDescriptionPacket()` in vanilla 1.2.5. For signs,
  lines `> 15` chars fail at wire framing (`Packet130UpdateSign.a`), while `<= 15`-char lines
  containing disallowed characters (`U+00A7`) are sanitized to `"!?"` in `NetServerHandler.a(vq)`.

## Honest gaps

- **Forge runtime responses on `0xFA`:** This PIN exercises the untouched vanilla 1.2.5 dedicated
  server (`variant=vanilla`), where `NetHandler.a(gl)` is a no-op. Server-side `REGISTER`
  channel tracking, S2C `0xFA` `"REGISTER"` / `"Forge"` mod-list negotiation, and mod-dispatched
  custom payloads only fire when Forge 3.3.8.152 (and network mods) are installed on the server.
- **Unused vanilla DataWatcher wire types (`3`, `5`, `6`):** Float, ItemStack, and
  ChunkCoordinates DataWatcher entries are decoded by `Protocol29Codec`, but no untouched vanilla
  1.2.5 entity calls `DataWatcher.addObject` with those three types, so they are not emitted live
  by the vanilla server.
- **Mod-extended `0x84` actions and NBT tile-entity payloads:** Vanilla 1.2.5 `Packet132TileEntityData`
  carries three fixed `int` fields (`c1..c3`) and only `TileEntityMobSpawner` (`action=1`) emits
  it. Custom mod tile-entity actions and Forge-added tile-entity packet subclasses require a
  modded server variant.
- **Online-mode authentication:** All scenarios run with `online-mode=false` (`0x02` reply `"-"`)
  so no network access to Mojang auth servers is required.
