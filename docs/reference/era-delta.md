---
title: Minecraft 1.2.5 to Beta 1.7.3 era-delta census
description: Static bytecode analyzer mode, TSV schemas, 16-concept taxonomy, and official vanilla 1.2.5 vs Beta 1.7.3 delta summary.
status: stable
since: 2.0
---

# Minecraft 1.2.5 to Beta 1.7.3 era-delta census

`tools/harness/modscan/ModScan.java era-delta` is a read-only static bytecode analyzer that
compares official Minecraft 1.2.5 JARs against official Beta 1.7.3 JARs and inventories every
vanilla 1.2.5 and Forge/FML/ModLoader reference inside local 1.2.5 mod archives.

Every classification is derived directly from official Mojang JAR bytecode
(`local/artifacts/minecraft-1.2.5-{client,server}.jar` vs
`local/artifacts/minecraft-b1.7.3-{client,server}.jar`) mapped through RetroMCP Tiny v2 mappings
(`local/workspaces/{1.2.5,b1.7.3}/conf/mappings.tiny`) and optional Beta 1.7.3 Calamus, Nostalgia,
and Feather mappings (`local/mappings/`).

## Public safety boundary

Reports about third-party mods stay local under gitignored `local/era-delta/`. Only the analyzer
code (`tools/harness/modscan/`), the vanilla-only official-JAR delta table
(`tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv`), and this documentation are
committed. No official JARs, mod archives, `.class` files, decompiled sources, or third-party mod
counts enter git.

## Usage

Regenerate the public vanilla-only delta table from official local JARs and mappings:

```text
java -Xmx1g tools/harness/modscan/ModScan.java era-delta \
  --vanilla-out tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv
```

Scan a local directory of Minecraft 1.2.5 mod archives into gitignored `local/era-delta/`:

```text
java -Xmx1g tools/harness/modscan/ModScan.java era-delta \
  --out-dir local/era-delta \
  /path/to/your/mc125-mods
```

Options:

- `--out-dir DIR`: writes one `<mod>.tsv` per input archive plus ranked `aggregate.tsv`.
- `--vanilla-out FILE`: writes the official vanilla-only 1.2.5 vs Beta 1.7.3 class delta TSV.
- `--mc125-client PATH`, `--mc125-server PATH`: override official 1.2.5 JARs (auto-discovered from
  `artifacts/minecraft-1.2.5-{client,server}.properties`).
- `--b173-client PATH`, `--b173-server PATH`: override official Beta 1.7.3 JARs (auto-discovered
  from `artifacts/minecraft-b1.7.3-{client,server}.properties`).
- `--mc125-mappings PATH`, `--b173-mappings PATH`: override RetroMCP `mappings.tiny` paths
  (defaults: `local/workspaces/{1.2.5,b1.7.3}/conf/mappings.tiny`).
- `--b173-extra-mappings DIR`: optional directory containing Calamus, Nostalgia, and Feather Beta
  1.7.3 Tiny v2 JARs (default: `local/mappings` when present).
- `--skip-libs`: omit bundled or runtime library archives.

## Bytecode extraction and classification

For every `.class` entry in a mod archive, `EraDeltaAnalyzer` records seven reference kinds across
five API surfaces (`vanilla`, `forge-hook`, `forge`, `fml`, `modloader`):

- `field-read` (`GETFIELD`, `GETSTATIC`) and `field-write` (`PUTFIELD`, `PUTSTATIC`), including
  inherited vanilla/loader fields accessed through mod subclasses.
- `method-call` (`INVOKEVIRTUAL`, `INVOKESPECIAL`, `INVOKESTATIC`, `INVOKEINTERFACE`), including
  inherited vanilla/loader methods invoked through mod subclasses.
- `extends` (direct superclass) and `implements` (direct interfaces).
- `override` (methods overridden from vanilla 1.2.5 supertypes, Forge/FML/ModLoader callbacks, or
  Forge-injected hooks on vanilla classes).
- `base-class-edit` (mod archive entries sharing an internal name with an official 1.2.5 Mojang
  class).

Any field or method referenced or overridden on an official 1.2.5 vanilla class that is absent from
the official 1.2.5 JAR hierarchy is classified as `forge-hook` (a Forge-patched vanilla hook such
as `Block.addCreativeItems`, `Item.onItemUseFirst`, `World.isBlockSolidOnSide`, or
`Entity.getEntityData`).

Each reference is classified against official Beta 1.7.3 JAR bytecode into three statuses:

- `same-semantics`: official Beta 1.7.3 has the matching class and member with the same descriptor
  and no detected bytecode semantic shift.
- `different-equivalent`: official Beta 1.7.3 has a corresponding class or member, but bytecode
  comparison proves a break:
  - `signature-changed`: parameter or return type changed (for example `Tessellator.draw()I` vs
    `()V`, `GuiContainer.drawGuiContainerBackgroundLayer(FII)V` vs `(F)V`,
    `Block.idDropped(ILjava/util/Random;I)I` vs `(ILjava/util/Random;)I`,
    `ModelRenderer.<init>(ModelBase,II)V` vs `(II)V`).
  - `renamed-in-b1.7.3` / `renamed-and-signature-changed` / `renamed-class`: verified RetroMCP or
    Calamus/Nostalgia/Feather correspondence in official Beta 1.7.3 (for example `World.isRemote`
    vs `multiplayerWorld`, `World.spawnEntityInWorld` vs `entityJoinedWorld`,
    `Container.mergeItemStack` vs `func_28125_a`, `Container.transferStackInSlot` vs
    `getStackInSlot`, `IInventory.isUseableByPlayer` vs `canInteractWith`, `NBTTagList.appendTag`
    vs `setTag`, `WorldSavedData` vs `MapDataBase`).
  - `height-256-vs-128`: official 1.2.5 bytecode checks `256`/`255` where official Beta 1.7.3
    checks `128`/`127` (or adds a `y < 256` guard on `(int, int, int)` world/chunk methods such as
    `World.getBlockId`, `World.getBlockMetadata`, `World.getBlockTileEntity`, `World.setBlock`).
  - `block-ids-4096-vs-256`: `Block.<clinit>` allocates 4096-element arrays in official 1.2.5 vs
    256-element arrays in official Beta 1.7.3 (`Block.blocksList`, `opaqueCubeLookup`,
    `lightOpacity`, `canBlockGrass`, `lightValue`, `requiresSelfNotify`, `useNeighborBrightness`).
  - `item-nbt-semantics`: official 1.2.5 `ItemStack` method bytecode reads or writes
    `ItemStack.stackTagCompound` (`copy`, `splitStack`, `writeToNBT`, `readFromNBT`,
    `isItemStackEqual`).
  - `anvil-vs-mcregion-semantics`: official 1.2.5 `Chunk` bytecode touches `ExtendedBlockStorage`
    sections (`storageArrays`) or `blockBiomeArray`.
  - `protocol-29-vs-14`: read, write, or size methods on the 17 modified Protocol 29 packets
    documented in [Minecraft 1.2.5 reference](mc-1.2.5.md).
  - `1.2.5-subsystem-semantics`: matched method bytecode directly references 1.2.5-only subsystems
    (`FoodStats`, `Enchantment*`, `Potion*`, `PlayerCapabilities`, `EntityAITasks`, `DamageSource`,
    `OpenGlHelper`).
- `none`: absent from both official Beta 1.7.3 JARs (1.2.5-only vanilla classes/members, plus all
  `forge`, `fml`, `modloader`, and `forge-hook` surfaces).

## Concept taxonomy (16 categories)

Every vanilla class delta and every mod reference maps deterministically to one of 16 categories:

| Concept | Scope |
| --- | --- |
| `world-height-256` | 256-block world height limits, `World.getHeight()`, `Packet61DoorChange`, `(x, y, z)` methods with bytecode `256`/`255` vs `128`/`127` guards |
| `anvil-vs-mcregion` | `Anvil*`, `ExtendedBlockStorage`, `Chunk`, `RegionFile*`, `ThreadedFileIOBase`, `GenLayer*`, `BiomeGen*`, `WorldType`, `WorldSettings`, `Packet51MapChunk`, Forge chunk/save/dimension handlers |
| `extended-block-ids` | 12-bit 4096 block ID arrays on `Block`, `ExtendedBlockStorage` MSB nibble arrays, `Packet52MultiBlockChange`, Forge block-ID configuration |
| `item-nbt` | `ItemStack.stackTagCompound`, tag accessors, `loadItemStackFromNBT`, NBT-aware `ItemStack` copy/split/serialization, `Packet.readItemStack`/`writeItemStack`, Forge `Entity.getEntityData` |
| `enchantments` | `Enchantment*`, `BlockEnchantmentTable`, `TileEntityEnchantmentTable`, `ContainerEnchantment`, `GuiEnchantment`, `Packet108EnchantItem`, fortune-parameterized `Block` drop hooks |
| `hunger` | `FoodStats`, `ItemFood`, `ItemAppleGold`, `EntityPlayer` exhaustion/food hooks, `Packet8UpdateHealth` |
| `experience` | `EntityXPOrb`, `RenderXPOrb`, `ItemExpBottle`, `EntityExpBottle`, `Packet26EntityExpOrb`, `Packet43Experience`, player XP fields/methods |
| `potions` | `Potion*`, `ItemPotion`, `ItemGlassBottle`, `EntityPotion`, `BlockBrewingStand`, `TileEntityBrewingStand`, `BlockCauldron`, `BlockNetherStalk`, `Packet41EntityEffect`, `Packet42RemoveEntityEffect` |
| `villagers` | `EntityVillager`, `INpc`, `Village*`, `ComponentVillage*`, `MapGenVillage`, `StructureVillage*`, `EntityIronGolem` |
| `forge-ore-dict` | `forge/oredict/*`, `forge/IOreHandler`, `MinecraftForge` ore registration and lookup |
| `forge-liquids` | `forge/liquids/*`, `forge/IBucketHandler`, `MinecraftForge` bucket/liquid hooks (Forge 3.x on 1.2.5 had no unified `forge.liquids` package; 1.2.5 ecosystem mods commonly used cross-mod liquid interfaces instead) |
| `inventory-gui` | `Container*`, `Gui*`, `Slot*`, `IInventory`, `Inventory*`, `PlayerCapabilities`, `PlayerControllerCreative`, `EnumRarity`, window packets `0x64`–`0x6B`, Forge `ISidedInventory` / `IGuiHandler` / `ICraftingHandler` / `addCreativeItems` |
| `networking-250` | `Packet250CustomPayload`, `Packet132TileEntityData`, `Packet201PlayerInfo`, `Packet202PlayerAbilities`, `Packet254ServerPing`, `NetworkManager`, `Net*Handler`, `forge/NetworkMod`, `IPacketHandler`, `IConnectionHandler`, `MessageManager`, `ISpawnHandler` |
| `rendering-hooks` | `Tessellator`, `OpenGlHelper`, `ActiveRenderInfo`, `Render*`, `Model*`, `FontRenderer`, `Texture*`, Forge `ITextureProvider`, `IArmorTextureProvider`, `IItemRenderer`, `IMultipassRender`, `MinecraftForgeClient`, `FMLTextureFX` |
| `entity-data-watchers` | `DataWatcher`, `WatchableObject`, `Packet40EntityMetadata`, `Packet24MobSpawn` |
| `core-world-block-item-entity` | General `World`, `Block*`, `Item*`, `Entity*`, `TileEntity*`, `DamageSource*`, `EntityAI*`, `Structure*`, `Minecraft`, `ModLoader`, `BaseMod`, `forge/Configuration`, `forge/MinecraftForge`, `forge/ForgeHooks`, and `cpw/mods/fml/common/*` |

## Official vanilla 1.2.5 vs Beta 1.7.3 summary

The committed table
[`tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv`](../../tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv)
covers all `1,032` Mojang classes (union of official 1.2.5 client and server JARs, excluding
bundled `com/jcraft/*`, `paulscode/*`, and `argo/*` libraries) and `12,798` non-`<clinit>` members:

| Concept | 1.2.5 classes | Same | Diff | None | 1.2.5 members | Same | Diff | None |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `anvil-vs-mcregion` | 68 | 1 | 28 | 39 | 803 | 240 | 54 | 509 |
| `core-world-block-item-entity` | 596 | 127 | 269 | 200 | 7,115 | 3,558 | 458 | 3,099 |
| `enchantments` | 31 | 0 | 0 | 31 | 255 | 0 | 0 | 255 |
| `entity-data-watchers` | 4 | 1 | 3 | 0 | 55 | 46 | 4 | 5 |
| `experience` | 6 | 0 | 0 | 6 | 60 | 0 | 0 | 60 |
| `extended-block-ids` | 2 | 0 | 2 | 0 | 256 | 194 | 16 | 46 |
| `hunger` | 4 | 0 | 2 | 2 | 52 | 9 | 5 | 38 |
| `inventory-gui` | 90 | 21 | 53 | 16 | 1,149 | 678 | 53 | 418 |
| `item-nbt` | 1 | 0 | 1 | 0 | 64 | 37 | 9 | 18 |
| `networking-250` | 60 | 32 | 22 | 6 | 780 | 534 | 43 | 203 |
| `potions` | 17 | 0 | 0 | 17 | 252 | 0 | 0 | 252 |
| `rendering-hooks` | 105 | 25 | 52 | 28 | 1,128 | 639 | 50 | 439 |
| `villagers` | 36 | 0 | 0 | 36 | 380 | 0 | 0 | 380 |
| `world-height-256` | 12 | 0 | 12 | 0 | 449 | 254 | 52 | 143 |
| **Total** | **1,032** | **207** | **444** | **381** | **12,798** | **6,189** | **744** | **5,865** |

`forge-ore-dict` and `forge-liquids` are non-vanilla loader categories (`0` rows in the vanilla-only
table) and populate during local mod scans.

## TSV formats

All outputs are deterministic UTF-8 LF TSV files with a format marker on line 1 and column headers
on line 2.

### `vanilla-era-delta 1` (committed public table)

Columns: `concept`, `mc125_class`, `mc125_client_obf`, `mc125_server_obf`, `b173_class`,
`b173_client_obf`, `b173_server_obf`, `class_status`, `members_total`, `same_semantics`,
`different_equivalent`, `none`, `delta_notes`.

### `era-delta-mod 1` (local per-mod `<mod>.tsv`)

Columns: `mod_archive`, `surface`, `ref_kind`, `mc125_class`, `mc125_obf_class`, `member`,
`descriptor`, `b173_status`, `concept`, `b173_equivalent`, `hits`, `call_sites`, `detail`.

### `era-delta-aggregate 1` (local ranked `aggregate.tsv`)

Columns: `rank`, `mod_count`, `total_hits`, `surface`, `ref_kinds`, `mc125_class`,
`mc125_obf_class`, `member`, `descriptor`, `b173_status`, `concept`, `b173_equivalent`, `mods`,
`detail`.

Rows in `aggregate.tsv` merge multiple `ref_kind`s targeting the same
`(surface, mc125_class, member, descriptor)` and rank by `mod_count` descending, then `total_hits`
descending, then lexicographical key order.

## Determinism check

Running `era-delta` twice into separate output directories produces byte-identical TSV files:

```text
java -Xmx1g tools/harness/modscan/ModScan.java era-delta \
  --out-dir local/era-delta \
  --vanilla-out tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv \
  /path/to/your/mc125-mods
java -Xmx1g tools/harness/modscan/ModScan.java era-delta \
  --out-dir local/era-delta-check \
  --vanilla-out local/era-delta-check/vanilla.tsv \
  /path/to/your/mc125-mods
diff -u tools/harness/modscan/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv local/era-delta-check/vanilla.tsv
rm local/era-delta-check/vanilla.tsv
diff -ru local/era-delta local/era-delta-check
```
