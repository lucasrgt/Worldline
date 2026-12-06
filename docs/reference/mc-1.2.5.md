---
title: Minecraft 1.2.5 reference and porting plan
description: Official 1.2.5 artifacts, Protocol 29 wire diff against Protocol 14, RetroMCP FP NaN-flip audit, and domain porting plan.
status: stable
since: 2.0
---

# Minecraft 1.2.5 reference and porting plan

Minecraft 1.2.5 (`release`, protocol version `29`, Anvil save version `19133`) is Worldline's
second native game version alongside Beta 1.7.3 (`b1.7.3`, protocol version `14`, McRegion save
version `19132`). Every wire format and bytecode finding below was derived directly from the
official Mojang 1.2.5 client and dedicated-server JARs (`javap -c`) and verified against the
RetroMCP 1.2.1 workspace.

## Official artifacts and twin workspace

| Artifact | Descriptor | Size (bytes) | Official SHA-1 | SHA-256 |
| --- | --- | ---: | --- | --- |
| `minecraft-1.2.5-client.jar` | `games/1.2.5/artifacts/minecraft-1.2.5-client.properties` | 4,032,098 | `4a2fac7504182a97dcbcd7560c6392d7c8139928` | `c1c3740a912ef523a8bd46605ab5708643498330140cba175c7ce6f177e468e1` |
| `minecraft-1.2.5-server.jar` | `games/1.2.5/artifacts/minecraft-1.2.5-server.properties` | 1,408,470 | `d8321edc9470e56b8ad5c67bbd16beba25843336` | `19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1` |

Acquisition and verification commands:

```text
java toolchains/acquire/Acquire.java 1.2.5 all
java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java server
java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java client
java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java audit --report
```

The mapped twin workspace lives under gitignored `local/workspaces/1.2.5/` using the pinned
RetroMCP 1.2.1 toolchain (`toolchains/artifacts/retromcp.properties`) and frozen version descriptor
`games/1.2.5/artifacts/retromcp-1.2.5-version.json`. Mappings use the same Tiny v2 column layout as `b1.7.3`
(`named`, `client`, `server`).

## Protocol 29 vs Protocol 14 wire diff

All packet tables and field sequences were extracted from `Packet.<clinit>` (`lx` server, `abs`
client) and each packet's `readPacketData`/`writePacketData` bytecode in
`minecraft-1.2.5-server.jar` and `minecraft-1.2.5-client.jar`, compared against
`minecraft-b1.7.3-server.jar` and `oracles/wire/`.

- **Protocol version:** `29` (checked in `NetLoginHandler` against `Packet1Login.protocolVersion`;
  Beta 1.7.3 is `14`).
- **Registered vanilla packet IDs:** `68` in 1.2.5 (identical sets and directions on server and
  client) vs `57` in b1.7.3 (`+12` added, `-1` removed).

### Shared framing changes

1. **All strings are length-prefixed UTF-16BE (`Packet.readString` / `writeString`).**
   `Packet100OpenWindow` (`0x64`) moved from Java Modified UTF-8 (`DataInputStream.readUTF`) to
   `readString(in, 32)`. No `readUTF()` packet remains in Protocol 29.
2. **ItemStack wire framing adds conditional GZIP-compressed NBT (`Packet.readItemStack`).**
   Used by `0x0F`, `0x66`, `0x67`, `0x68`, and `0x6B`:
   - `short itemId`; if `< 0`, slot is empty (`null`).
   - Otherwise `byte stackSize`, `short itemDamage`.
   - If `Item.itemsList[itemId].isDamageable() || Item.itemsList[itemId].func_46003_i()` (49
     vanilla damageable item IDs: `256..259`, `261`, `267..279`, `283..286`, `290..294`,
     `298..317`, `346`, `359`), read `short nbtLen`; if `>= 0`, read `byte[nbtLen]` and decompress
     as a GZIP root `NBTTagCompound` via `CompressedStreamTools`.
   - A stateless 1.2.5 wire framer must therefore embed this 49-ID damageable item table to frame
     inventory and placement packets without executing Mojang classes.
3. **`DataWatcher` (`0x18`, `0x28`) type table is unchanged (types `0..6`, terminator `0x7F`).**
   Type `5` (`ItemStack`) in `DataWatcher` (`vh`) still encodes `short id, byte count, short dmg`
   without an NBT length prefix in 1.2.5.
4. **Asymmetric `Packet3Chat` (`0x03`) string limit.**
   The server enforces `maxLen = 119` (`qr.b`), while `net.minecraft.client.Minecraft.<init>`
   raises the client inbound limit to `32767` (`Short.MAX_VALUE`).

### Added packet IDs (+12)

| Hex | Dec | Dir | Mapped class | Wire fields (official 1.2.5 bytecode) |
| --- | ---: | --- | --- | --- |
| `0x1A` | 26 | S2C | `Packet26EntityExpOrb` | `int entityId, int posX, int posY, int posZ, short xpValue` |
| `0x23` | 35 | S2C | `Packet35EntityHeadRotation` | `int entityId, byte headYaw` |
| `0x29` | 41 | S2C | `Packet41EntityEffect` | `int entityId, byte effectId, byte amplifier, short duration` |
| `0x2A` | 42 | S2C | `Packet42RemoveEntityEffect` | `int entityId, byte effectId` |
| `0x2B` | 43 | S2C | `Packet43Experience` | `float expBar, short level, short totalExp` (note wire order: level before total) |
| `0x6B` | 107 | Both | `Packet107CreativeSetSlot` | `short slot, ItemStack item` (with conditional GZIP NBT) |
| `0x6C` | 108 | C2S | `Packet108EnchantItem` | `byte windowId, byte enchantmentIndex` |
| `0x84` | 132 | S2C | `Packet132TileEntityData` | `int x, short y, int z, byte actionType, int custom1, int custom2, int custom3` (fixed 25 bytes; not NBT yet) |
| `0xC9` | 201 | S2C | `Packet201PlayerInfo` | `string16(16) playerName, byte isConnected, short pingMillis` |
| `0xCA` | 202 | Both | `Packet202PlayerAbilities` | `boolean disableDamage, boolean isFlying, boolean allowFlying, boolean isCreativeMode` |
| `0xFA` | 250 | Both | `Packet250CustomPayload` | `string16(16) channel, short length`; if `0 < length < 32767`, `byte[length] data` |
| `0xFE` | 254 | C2S | `Packet254ServerPing` | Empty payload; server replies with `0xFF` carrying `motd + "§" + online + "§" + max` |

### Removed packet IDs (-1)

| Hex | Dec | b1.7.3 Dir | Mapped class | Notes |
| --- | ---: | --- | --- | --- |
| `0x1B` | 27 | C2S | `Packet27Position` | Removed from `Packet.<clinit>` on both client and server |

### Changed packet IDs (17 modified packets)

| Hex | Dec | Dir | Mapped class | Protocol 14 (b1.7.3) -> Protocol 29 (1.2.5) diff |
| --- | ---: | --- | --- | --- |
| `0x00` | 0 | Both | `Packet0KeepAlive` | Empty payload -> `int randomId` |
| `0x01` | 1 | Both | `Packet1Login` | `(int, str16(16), long seed, byte dim)` -> `(int proto/eid, str16(16) user, str16(16) levelType, int serverMode, int dim, byte difficulty, byte worldHeight, byte maxPlayers)`; seed removed, `dim` widened `byte` -> `int`, `levelType` in `{"default","flat","default_1_1"}` |
| `0x02` | 2 | Both | `Packet2Handshake` | `str16(32)` -> `str16(64)` (C2S carries `username;host:port`) |
| `0x03` | 3 | Both | `Packet3Chat` | Server stays `str16(119)`; client constructor raises inbound cap to `32767` |
| `0x08` | 8 | S2C | `Packet8UpdateHealth` | `(short health)` -> `(short health, short food, float foodSaturation)` |
| `0x09` | 9 | Both | `Packet9Respawn` | `(byte dim)` -> `(int dim, byte difficulty, byte creativeMode, short worldHeight, str16(16) levelType)` |
| `0x0F` | 15 | C2S | `Packet15Place` | Inline `(short, byte, short)` item -> `Packet.readItemStack` (conditional GZIP NBT) |
| `0x18` | 24 | S2C | `Packet24MobSpawn` | Added `byte headYaw` after `yaw, pitch` (before `DataWatcher`); `type` masked `& 0xFF` |
| `0x33` | 51 | S2C | `Packet51MapChunk` | Replaced raw cuboid framing with Anvil 16x16x16 section bitmasks + biomes (details below) |
| `0x34` | 52 | S2C | `Packet52MultiBlockChange` | Replaced parallel `short[], byte[], byte[]` with `int dataLength` + packed 4-byte records (`short coord`, `short (blockId<<4)\|meta`) for 12-bit block IDs |
| `0x3D` | 61 | S2C | `Packet61DoorChange` | `y` masked `& 0xFF` (unsigned `0..255` for 256-high Anvil worlds) |
| `0x46` | 70 | S2C | `Packet70Bed` | `(byte reason)` -> `(byte reason, byte gameMode)` |
| `0x64` | 100 | S2C | `Packet100OpenWindow` | `title` changed from `readUTF()` to `readString(in, 32)`; byte fields masked `& 0xFF` |
| `0x66` | 102 | C2S | `Packet102WindowClick` | Inline item -> `Packet.readItemStack` (conditional GZIP NBT) |
| `0x67` | 103 | S2C | `Packet103SetSlot` | Inline item -> `Packet.readItemStack` (conditional GZIP NBT) |
| `0x68` | 104 | S2C | `Packet104WindowItems` | Inline item array -> `Packet.readItemStack` per slot (conditional GZIP NBT) |
| `0xFF` | 255 | Both | `Packet255KickDisconnect` | `str16(100)` -> `str16(256)` |

### Unchanged packet IDs (39 packets)

`0x04`, `0x05`, `0x06`, `0x07`, `0x0A`, `0x0B`, `0x0C`, `0x0D`, `0x0E`, `0x10`, `0x11`, `0x12`,
`0x13`, `0x14`, `0x15`, `0x16`, `0x17`, `0x19`, `0x1C`, `0x1D`, `0x1E`, `0x1F`, `0x20`, `0x21`,
`0x22`, `0x26`, `0x27`, `0x28`, `0x32`, `0x35`, `0x36`, `0x3C`, `0x47`, `0x65`, `0x69`, `0x6A`,
`0x82`, `0x83`, `0xC8`. (Note: `0x0E`, `0x0F`, `0x35` already read `y` via `read()` as an unsigned
byte `0..255`, naturally supporting 256-high Anvil worlds without wire format changes.)

### Anvil `Packet51MapChunk` (`0x33`) wire format

Wire header (21 bytes before compressed data; note `getPacketSize()` reports `17 + compressedSize`):

1. `int chunkX`, `int chunkZ` (chunk coordinates, not block coordinates).
2. `boolean includeInitialize` (ground-up continuous column flag).
3. `short primaryBitMask` (`& 0xFFFF`, 16 bits for vertical `16x16x16` `ExtendedBlockStorage` sections `Y = 0..15`).
4. `short addBitMask` (`& 0xFFFF`, 16 bits for optional 4-bit block-ID MSB extension nibble arrays).
5. `int compressedSize`.
6. `int unusedInt` (always read and written as 4 bytes on the wire).
7. `byte[compressedSize]` zlib-compressed (`Deflater(-1)`) payload.

Let `N = popcount(primaryBitMask & 0xFFFF)` and `A = popcount(addBitMask & 0xFFFF)`.
The server packs `2048 * (5 * N + A) + (includeInitialize ? 256 : 0)` bytes in section-grouped order:

1. `N * 4096` bytes: Block ID LSBs (`getBlockLSBArray`) for each set bit in `primaryBitMask`.
2. `N * 2048` bytes: Block metadata nibbles (`getMetadataArray`).
3. `N * 2048` bytes: Block light nibbles (`getBlocklightArray`).
4. `N * 2048` bytes: Sky light nibbles (`getSkylightArray`) — always present in 1.2.5 regardless of dimension.
5. `A * 2048` bytes: Block ID MSB nibbles (`getBlockMSBArray`) for each set bit in `addBitMask` (present only if `A > 0`).
6. `256` bytes: Biome ID array (`16x16`, indexed `z * 16 + x`) when `includeInitialize == true`.

Receiver note from `s.readPacketData` / `sz.readPacketData`: the official JAR allocates
`byte[12288 * N + (includeInitialize ? 256 : 0)]` before calling `Inflater.inflate`, assuming room
for `add` arrays on every primary section.

## RetroMCP 1.2.5 floating-point NaN-flip defect audit

Running `java -Xmx1g games/1.2.5/adapters/boot/Mc125Smoke.java audit --report` compares every ordered
floating-point comparison site (`fcmpl`/`fcmpg`/`dcmpl`/`dcmpg` paired with `iflt`/`ifge`/`ifgt`/`ifle`)
in the official 1.2.5 JARs against the RetroMCP-recompiled classes under `local/workspaces/1.2.5/`.

Since 2026-12-01 the 1.2.5 workspace is recompiled with Worldline's patched Fernflower
(`toolchains/artifacts/fernflower.properties`, see [recompile defects](../concepts/recompile-defects.md))
and the audit reports **0 flipped sites** on both sides (5,787 server and 7,646 client methods).
The table and lists below record what RetroMCP 1.2.1's unpatched `io.github.lassebq:fernflower:1.0.0`
produced before that rebuild (kept as `local/workspaces/1.2.5.fernflower-1.0.0-20261201`):

| Side | Official classes | Matched classes | Skipped (third-party) | Matched methods | Flipped classes | Flipped methods | Flipped sites | Structural errors |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Server | 744 | 744 | 0 | 5,787 | 40 | 49 | 91 | 0 |
| Client | 1,109 | 983 | 126 | 7,646 | 46 | 56 | 106 | 0 |
| **Total** | **1,853** | **1,727** | **126** | **13,433** | — | **105** | **197** | **0** |

The 126 skipped client classes are third-party libraries excluded by RetroMCP's `ignore` list
(`49` `argo/*`, `48` `com/jcraft/*`, `29` `paulscode/sound/*`). Compared to Beta 1.7.3 (`25` server
methods / `59` sites; `31` client methods / `73` sites), 1.2.5 adds `24` new affected server
methods (`+32` sites) and `25` new affected client methods (`+33` sites), concentrated in the new
entity AI tasks, path navigation, villages, ravines, strongholds/structures, potions, brewing
stands, enchantment tables, and the Ender Dragon.

Of the affected methods, `48` methods (`90` sites across `39` classes) are shared between server
and client, `1` method (`1` site) is server-only, and `8` methods (`16` sites across `7` classes)
are client-only.

### Server affected members (49 methods, 91 sites)

| Mapped class and method | Official | Flips | Opcode transitions (official -> recompiled) |
| --- | --- | ---: | --- |
| `AxisAlignedBB.calculateXOffset(AxisAlignedBB, double)` | `fp.a` | 4 | 2x `dcmpg/ifle->dcmpl/ifle`, 2x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.calculateYOffset(AxisAlignedBB, double)` | `fp.b` | 4 | 2x `dcmpg/ifle->dcmpl/ifle`, 2x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.calculateZOffset(AxisAlignedBB, double)` | `fp.c` | 4 | 2x `dcmpg/ifle->dcmpl/ifle`, 2x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.intersectsWith(AxisAlignedBB)` | `fp.a` | 6 | 3x `dcmpg/ifle->dcmpl/ifle`, 3x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.isVecInside(Vec3D)` | `fp.a` | 6 | 3x `dcmpg/ifle->dcmpl/ifle`, 3x `dcmpl/iflt->dcmpg/ifge` |
| `Block.dropBlockAsItemWithChance(World, int, int, int, int, float, int)` | `vz.a` | 1 | `fcmpl/ifle->fcmpg/ifgt` |
| `BlockPistonBase.getBlockTextureFromSideAndMetadata(int, int)` | `le.a` | 6 | 3x `dcmpl/ifgt->dcmpg/ifgt`, 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpg/ifge->dcmpl/iflt` |
| `ContainerEnchantment.canInteractWith(EntityPlayer)` | `ke.b` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `ContainerWorkbench.canInteractWith(EntityPlayer)` | `kk.b` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `Entity.moveFlying(float, float, float)` | `tv.a` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `EntityAIArrowAttack.updateTask()` | `abd.e` | 2 | 2x `dcmpl/ifgt->dcmpg/ifgt` |
| `EntityAIAttackOnCollide.updateTask()` | `bl.e` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAIDoorInteract.shouldExecute()` | `np.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAIFollowOwner.updateTask()` | `tk.e` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `EntityAIFollowParent.shouldExecute()` | `gx.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAIFollowParent.continueExecuting()` | `gx.b` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAILeapAtTarget.shouldExecute()` | `cz.a` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAIOcelotAttack.updateTask()` | `ct.e` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAIPlay.shouldExecute()` | `cw.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityAITarget.func_48284_a(EntityLiving, boolean)` | `zw.a` | 2 | `dcmpg/ifle->dcmpl/ifle`, `dcmpl/iflt->dcmpg/ifge` |
| `EntityArrow.<init>(World, EntityLiving, EntityLiving, float, float)` | `ts.<init>` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `EntityDragon.createEnderPortal(int, int)` | `vl.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityLiving.onUpdate()` | `ne.F_` | 1 | `fcmpg/ifgt->fcmpl/ifle` |
| `EntityMinecart.isUseableByPlayer(EntityPlayer)` | `aaw.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityMoveHelper.onUpdateMoveHelper()` | `l.c` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `EntityPotion.onImpact(MovingObjectPosition)` | `cd.a` | 1 | `dcmpg/ifge->dcmpl/ifge` |
| `InventoryPlayer.isUseableByPlayer(EntityPlayer)` | `ko.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `MapGenCaves.generateCaveNode(long, int, int, byte[], double, double, double, float, float, float, int, int, double)` | `ty.a` | 4 | 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifgt->dcmpg/ifgt`, `dcmpl/ifle->dcmpg/ifgt` |
| `MapGenCavesHell.generateCaveNode(int, int, byte[], double, double, double, float, float, float, int, int, double)` | `qw.a` | 4 | 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifgt->dcmpg/ifgt`, `dcmpl/ifle->dcmpg/ifgt` |
| `MapGenRavine.generateRavine(long, int, int, byte[], double, double, double, float, float, float, int, int, double)` | `zm.a` | 4 | 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifgt->dcmpg/ifgt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Path.sortBack(int)` | `mo.a` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `Path.sortForward(int)` | `mo.b` | 2 | 2x `fcmpg/ifge->fcmpl/iflt` |
| `PathNavigate.func_48646_a(int, int, int, int, int, int, Vec3D, double, double)` | `zp.a` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `PathNavigate.func_48666_b(int, int, int, int, int, int, Vec3D, double, double)` | `zp.b` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `PlayerManager.updateMountedMovingPlayer(EntityPlayerMP)` | `zf.c` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `RandomPositionGenerator.func_48393_c(EntityCreature, int, int, Vec3D)` | `fr.c` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `SpawnerAnimals.performSpawning(World, boolean, boolean)` | `dj.a` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `StructureComponent.randomlyFillWithBlocks(...)` | `ln.a` | 1 | `fcmpl/ifle->fcmpg/ifgt` |
| `TileEntityBrewingStand.isUseableByPlayer(EntityPlayer)` | `aay.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `TileEntityChest.isUseableByPlayer(EntityPlayer)` | `lh.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `TileEntityDispenser.isUseableByPlayer(EntityPlayer)` | `bm.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `TileEntityFurnace.isUseableByPlayer(EntityPlayer)` | `tr.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `Vec3D.getIntermediateWithXValue(Vec3D, double)` | `cj.a` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Vec3D.getIntermediateWithYValue(Vec3D, double)` | `cj.b` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Vec3D.getIntermediateWithZValue(Vec3D, double)` | `cj.c` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Village.findNearestVillageAggressor(EntityLiving)` | `pa.b` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `VillageCollection.findNearestVillage(int, int, int, int)` | `ra.a` | 2 | `fcmpl/iflt->fcmpg/ifge`, `fcmpl/ifle->fcmpg/ifgt` |
| `World.findNearestEntityWithinAABB(Class, AxisAlignedBB, Entity)` | `ge.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `WorldGenBigTree.leafNodeNeedsBase(int)` | `jy.c` | 1 | `dcmpg/ifge->dcmpl/iflt` |

### Additional client-only affected members (8 methods, 16 sites)

The client JAR shares 48 of the 49 server methods above (every server method except
`PlayerManager.updateMountedMovingPlayer`, totaling 90 sites, with client mapped names
`EntityAITarget.func_48376_a`, `PathNavigate.isSafeToStandAt`, `PathNavigate.isPositionClear`, and
`RandomPositionGenerator.func_48621_c`), plus:

| Mapped class and method | Official | Flips | Opcode transitions (official -> recompiled) |
| --- | --- | ---: | --- |
| `ClippingHelper.isBoxInFrustum(double, double, double, double, double, double)` | `wc.a` | 8 | 8x `dcmpl/ifle->dcmpg/ifgt` |
| `EntityCrit2FX.onUpdate()` | `fs.J_` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `EntityRenderer.hurtCameraEffect(float)` | `lr.d` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `EntityRenderer.renderRainSnow(float)` | `lr.c` | 1 | `fcmpg/ifgt->fcmpl/ifle` |
| `GuiAchievement.updateAchievementWindow()` | `qd.a` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Render.renderShadowOnBlock(...)` | `um.a` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `RenderIronGolem.func_48420_a(EntityIronGolem, float, float, float)` | `co.a` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `RenderLiving.renderLivingLabel(EntityLiving, String, double, double, double, int)` | `fe.a` | 1 | `fcmpl/ifle->fcmpg/ifgt` |

## Evidence domain porting plan for 1.2.5

All 1.2.5 evidence binds into `evidence/manifest.properties` (`schema=2`, `games=b1.7.3,1.2.5`)
under `evidence/1.2.5/vanilla/<domain>/PIN`. Unpatched RetroMCP 1.2.1 introduced 91 server and 106
client FP NaN-flip sites; the patched decompiler removes all of them, so the 1.2.5 mapped twin no
longer carries that inversion.

### 1. `server-simulation`

- **Key 1.2.5 deltas:** 256-block Anvil world height (`ExtendedBlockStorage[16]`), `WorldSettings`
  and `WorldType` (`DEFAULT`, `FLAT`, `DEFAULT_1_1`), three dimensions (`0` Overworld, `-1` Nether,
  `1` The End), hunger/experience/potions/enchanting, new goal-based `EntityAITasks` +
  `VillageCollection` ticking, and `ThreadedFileIOBase` asynchronous chunk saves.
- **Porting steps:**
  1. Add a 1.2.5 lockstep launcher and driver under `games/1.2.5/adapters/boot/lockstep/` hashing the 16
     `ExtendedBlockStorage` sections (`blocksLSB`, optional `blocksMSB`, `metadata`, `blockLight`,
     `skyLight`) plus `biomeArray[256]`, `FoodStats`, XP fields, active `PotionEffect`s, and
     enchantment `NBTTagList`s on `ItemStack`s.
  2. Intercept `System.currentTimeMillis`, `System.nanoTime`, `java.util.Random` seeding, and drain
     `ThreadedFileIOBase` between save checkpoints.
  3. Record official vs mapped twin traces covering Overworld, Nether, The End, AI tasks, brewing,
     enchanting, and Anvil height > 128; pin under `evidence/1.2.5/vanilla/server-simulation/PIN`.

### 2. `client-simulation`

- **Key 1.2.5 deltas:** `AnvilSaveConverter` replaces `SaveConverterMcRegion`, `OpenGlHelper`
  introduces `GL13`/`ARBMultitexture` lightmaps, `PlayerControllerCreative` joins
  `PlayerControllerSP`, and `EntityPlayerSP` adds sprint/food/XP/critical-hit state.
- **Porting steps:**
  1. Build on `games/1.2.5/adapters/boot/probe/Mc125ClientProbe.java` and `games/1.2.5/adapters/boot/gl/` to
     drive deterministic scripted inputs through `Minecraft.runTick()` in both official and mapped
     twins with `display_created=0` and `x11_wayland_sockets=0`.
  2. Extend state hashing to capture `FoodStats`, XP level/bar, sprinting, creative flight,
     `PlayerCapabilities`, and 256-high chunk coordinates.
  3. Record twin-matched traces and pin under `evidence/1.2.5/vanilla/client-simulation/PIN`.

### 3. `protocol`

- **Key 1.2.5 deltas:** Protocol `29` (68 packets), `Packet51MapChunk` Anvil section bitmasks,
  `Packet52MultiBlockChange` 12-bit packed block records, conditional GZIP NBT on the 49 damageable
  items, `Packet250CustomPayload`, `Packet254ServerPing`, and `Packet202PlayerAbilities`.
- **Porting steps:**
  1. Implement a standalone Protocol 29 codec and MITM normalizer under `games/1.2.5/adapters/boot/wire/`
     embedding the 49-ID damageable item table and inflating `Packet51MapChunk` sections into
     canonical per-section SHA-256 digests.
  2. Capture live official client <-> official server wire transcripts covering handshake/login,
     Anvil chunk streaming, creative/enchanting slots, custom payloads, server list ping, and
     dimension respawn (`0 -> -1 -> 1`).
  3. Add Protocol 29 conformance scenarios and pin under `evidence/1.2.5/vanilla/protocol/PIN`.

### 4. `worldgen`

- **Key 1.2.5 deltas:** `GenLayer` fractal biome pipeline (`WorldChunkManager`), `WorldType`
  (`DEFAULT`, `FLAT`, `DEFAULT_1_1`), jungles/swamps/mushroom islands/extreme hills, ravines
  (`MapGenRavine`), abandoned mineshafts, villages, strongholds, Nether fortresses, and The End
  (`ChunkProviderEnd`).
- **Porting steps:**
  1. Add a 1.2.5 terrain oracle hashing all 16 vertical sections (`ExtendedBlockStorage`) plus
     `Chunk.getBiomeArray()` (`256` bytes) across fixed seeds for `DEFAULT`, `FLAT`, Nether, and
     The End.
  2. Include targeted structure-seed fixtures (village, stronghold, mineshaft, ravine, Nether
     fortress) and verify official vs mapped twins match byte-for-byte.
  3. Pin digests under `evidence/1.2.5/vanilla/worldgen/PIN`.

### 5. `saves`

- **Key 1.2.5 deltas:** Anvil format (`version=19133`, `region/r.<rx>.<rz>.mca`) replacing McRegion
  (`.mcr`), section list `Level.Sections[]` (`Y`, `Blocks`, optional `Add`, `Data`, `BlockLight`,
  `SkyLight`), `Level.Biomes` (`byte[256]`), `Level.HeightMap` (`int[256]` via new `NBTTagIntArray`
  tag ID `11`), `TileTicks`, `level.dat` `generatorName`/`generatorVersion`/`GameType`/`hardcore`,
  and `DIM1/` (The End) beside `DIM-1/` (Nether).
- **Porting steps:**
  1. Add `NBTTagIntArray` (tag type `11`) support and `.mca` region parsing to a 1.2.5 saves
     inspector.
  2. Capture canonical NBT schemas for `level.dat`, Anvil `chunk`, `player.dat`, and new entities /
     tile entities (`BrewingStand`, `EnchantTable`, `Cauldron`, `EndPortal`, `Villager`, `Ozelot`,
     `Blaze`, `EnderDragon`, `XPOrb`).
  3. Test McRegion-to-Anvil conversion (`AnvilSaveConverter.convertMapFormat`) and reload round-trips
     across both twins; pin under `evidence/1.2.5/vanilla/saves/PIN`.

### 6. `rendering`

- **Key 1.2.5 deltas:** Lightmap multitexturing (`OpenGlHelper` / `GL13` `GL_TEXTURE1`), dynamic
  sun/torch lightmap texture updates in `EntityRenderer`, `FontRenderer` direct `glBegin`/`glEnd`
  glyph draws (5 GL11 entry points beyond b1.7.3's `render/gl` surface), smooth biome color
  blending, enchantment glint pass, and new mob/block models.
- **Porting steps:**
  1. Extend the Mesa EGL surfaceless native bridge for `mc125` with `glActiveTexture`,
     `glClientActiveTexture`, `glMultiTexCoord2f`, and `glBegin`/`glEnd`/`glTexCoord2f`/`glVertex3f`
     /`glFlush` (without modifying `oracles/rendering/`).
  2. Port the deterministic scene catalog and frame-hash comparison to official vs mapped 1.2.5
     clients on `llvmpipe` with `display_created=0` and `x11_wayland_sockets=0`.
  3. Pin frame hashes and tolerance summaries under `evidence/1.2.5/vanilla/rendering/PIN`.
