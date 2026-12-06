---
title: Minecraft 1.2.5 to Beta 1.7.3 era-delta census
description: Static bytecode analyzer mode, TSV schemas, 16-concept taxonomy, and official vanilla 1.2.5 vs Beta 1.7.3 delta summary.
status: stable
since: 2.0
---

# Minecraft 1.2.5 to Beta 1.7.3 era-delta census

`census/mod-surface/modscan/ModScan.java era-delta` is a read-only static bytecode analyzer that
compares official Minecraft 1.2.5 JARs against official Beta 1.7.3 JARs and inventories every
vanilla 1.2.5 and Forge/FML/ModLoader reference inside local 1.2.5 mod archives.

Every classification is derived directly from official Mojang JAR bytecode
(`local/artifacts/minecraft-1.2.5-{client,server}.jar` vs
`local/artifacts/minecraft-b1.7.3-{client,server}.jar`) mapped through RetroMCP Tiny v2 mappings
(`local/workspaces/{1.2.5,b1.7.3}/conf/mappings.tiny`) and optional Beta 1.7.3 Calamus, Nostalgia,
and Feather mappings (`local/mappings/`). The vanilla table and the correspondence table also match
the eras by Calamus gen2 identity ([Calamus identity](#calamus-identity-matching)).

## Public safety boundary

Reports about third-party mods stay local under gitignored `local/era-delta/`. Only the analyzer
code (`census/mod-surface/modscan/`), the vanilla-only official-JAR delta table
(`census/era-delta/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv`), and this documentation are
committed. No official JARs, mod archives, `.class` files, decompiled sources, or third-party mod
counts enter git.

## Usage

Fetch the pinned Ornithe data once (it fails closed on a size or SHA-256 mismatch), then regenerate
the public vanilla-only delta table and the local correspondence table:

```text
java toolchains/mappings/AcquireMappings.java games/1.2.5/mappings/*.properties \
  games/b1.7.3/mappings/calamus-intermediary-gen2.properties games/b1.7.3/mappings/feather-gen2-build.2.properties
java -Xmx1g census/mod-surface/modscan/ModScan.java era-delta \
  --vanilla-out census/era-delta/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv \
  --correspondence-out local/era-delta/correspondence-1.2.5-b1.7.3.txt \
  --findings-out local/era-delta/correspondence-findings.tsv
```

Scan a local directory of Minecraft 1.2.5 mod archives into gitignored `local/era-delta/`:

```text
java -Xmx1g census/mod-surface/modscan/ModScan.java era-delta \
  --out-dir local/era-delta \
  /path/to/your/mc125-mods
```

Options:

- `--out-dir DIR`: writes one `<mod>.tsv` per input archive plus ranked `aggregate.tsv`.
- `--vanilla-out FILE`: writes the official vanilla-only 1.2.5 vs Beta 1.7.3 class delta TSV.
- `--correspondence-out FILE`: writes the `era-correspondence 1` table (keep it under `local/`).
- `--findings-out FILE`: writes every row where the Calamus and RetroMCP matchings differ (local).
- The three outputs above need the pinned Calamus gen2 (`1.2.5`, `b1.7.3`) and Feather gen2
  (`1.2.5+build.2`, `b1.7.3+build.2`) JARs in `local/mappings/` and stop when one is missing.
- `--mc125-client PATH`, `--mc125-server PATH`: override official 1.2.5 JARs (auto-discovered from
  `games/1.2.5/artifacts/minecraft-1.2.5-{client,server}.properties`).
- `--b173-client PATH`, `--b173-server PATH`: override official Beta 1.7.3 JARs (auto-discovered
  from `games/b1.7.3/artifacts/minecraft-b1.7.3-{client,server}.properties`).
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
[`census/era-delta/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv`](../../census/era-delta/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv)
covers all <!-- worldline:value eradelta.classes -->1,032<!-- /worldline:value --> Mojang classes (union of official 1.2.5 client and server JARs, excluding
bundled `com/jcraft/*`, `paulscode/*`, and `argo/*` libraries) across <!-- worldline:value eradelta.concepts -->14<!-- /worldline:value --> vanilla concepts and <!-- worldline:value eradelta.members -->12,798<!-- /worldline:value --> non-`<clinit>` members:

| Concept | 1.2.5 classes | Same | Diff | None | 1.2.5 members | Same | Diff | None |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `anvil-vs-mcregion` | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.classes -->68<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.classes.same -->1<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.classes.diff -->28<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.classes.none -->39<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.members -->803<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.members.same -->240<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.members.diff -->54<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.anvil-vs-mcregion.members.none -->509<!-- /worldline:value --> |
| `core-world-block-item-entity` | <!-- worldline:value eradelta.concept.core-world-block-item-entity.classes -->596<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.classes.same -->127<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.classes.diff -->269<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.classes.none -->200<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.members -->7,115<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.members.same -->3,558<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.members.diff -->458<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.core-world-block-item-entity.members.none -->3,099<!-- /worldline:value --> |
| `enchantments` | <!-- worldline:value eradelta.concept.enchantments.classes -->31<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.classes.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.classes.none -->31<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.members -->255<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.members.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.members.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.enchantments.members.none -->255<!-- /worldline:value --> |
| `entity-data-watchers` | <!-- worldline:value eradelta.concept.entity-data-watchers.classes -->4<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.classes.same -->1<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.classes.diff -->3<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.classes.none -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.members -->55<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.members.same -->46<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.members.diff -->4<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.entity-data-watchers.members.none -->5<!-- /worldline:value --> |
| `experience` | <!-- worldline:value eradelta.concept.experience.classes -->6<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.classes.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.classes.none -->6<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.members -->60<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.members.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.members.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.experience.members.none -->60<!-- /worldline:value --> |
| `extended-block-ids` | <!-- worldline:value eradelta.concept.extended-block-ids.classes -->2<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.classes.diff -->2<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.classes.none -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.members -->256<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.members.same -->194<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.members.diff -->16<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.extended-block-ids.members.none -->46<!-- /worldline:value --> |
| `hunger` | <!-- worldline:value eradelta.concept.hunger.classes -->4<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.classes.diff -->2<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.classes.none -->2<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.members -->52<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.members.same -->9<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.members.diff -->5<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.hunger.members.none -->38<!-- /worldline:value --> |
| `inventory-gui` | <!-- worldline:value eradelta.concept.inventory-gui.classes -->90<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.classes.same -->21<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.classes.diff -->53<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.classes.none -->16<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.members -->1,149<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.members.same -->678<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.members.diff -->53<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.inventory-gui.members.none -->418<!-- /worldline:value --> |
| `item-nbt` | <!-- worldline:value eradelta.concept.item-nbt.classes -->1<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.classes.diff -->1<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.classes.none -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.members -->64<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.members.same -->37<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.members.diff -->9<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.item-nbt.members.none -->18<!-- /worldline:value --> |
| `networking-250` | <!-- worldline:value eradelta.concept.networking-250.classes -->60<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.classes.same -->32<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.classes.diff -->22<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.classes.none -->6<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.members -->780<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.members.same -->534<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.members.diff -->43<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.networking-250.members.none -->203<!-- /worldline:value --> |
| `potions` | <!-- worldline:value eradelta.concept.potions.classes -->17<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.classes.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.classes.none -->17<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.members -->252<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.members.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.members.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.potions.members.none -->252<!-- /worldline:value --> |
| `rendering-hooks` | <!-- worldline:value eradelta.concept.rendering-hooks.classes -->105<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.classes.same -->25<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.classes.diff -->52<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.classes.none -->28<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.members -->1,128<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.members.same -->639<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.members.diff -->50<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.rendering-hooks.members.none -->439<!-- /worldline:value --> |
| `villagers` | <!-- worldline:value eradelta.concept.villagers.classes -->36<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.classes.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.classes.none -->36<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.members -->380<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.members.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.members.diff -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.villagers.members.none -->380<!-- /worldline:value --> |
| `world-height-256` | <!-- worldline:value eradelta.concept.world-height-256.classes -->12<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.classes.same -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.classes.diff -->12<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.classes.none -->0<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.members -->449<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.members.same -->254<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.members.diff -->52<!-- /worldline:value --> | <!-- worldline:value eradelta.concept.world-height-256.members.none -->143<!-- /worldline:value --> |
| **Total** | **<!-- worldline:value eradelta.classes -->1,032<!-- /worldline:value -->** | **<!-- worldline:value eradelta.classes.same -->207<!-- /worldline:value -->** | **<!-- worldline:value eradelta.classes.diff -->444<!-- /worldline:value -->** | **<!-- worldline:value eradelta.classes.none -->381<!-- /worldline:value -->** | **<!-- worldline:value eradelta.members -->12,798<!-- /worldline:value -->** | **<!-- worldline:value eradelta.members.same -->6,189<!-- /worldline:value -->** | **<!-- worldline:value eradelta.members.diff -->744<!-- /worldline:value -->** | **<!-- worldline:value eradelta.members.none -->5,865<!-- /worldline:value -->** |

`forge-ore-dict` and `forge-liquids` are non-vanilla loader categories (`0` rows in the vanilla-only
table) and populate during local mod scans.

## Calamus identity matching

Calamus gen2 is a cross-version intermediary: a class or member that survives from Beta 1.7.3 to
1.2.5 keeps one Calamus name. `EraCalamusIndex` reads both official JARs of each era through that
era's pinned Calamus file, and `EraCorrespondence` matches the eras mechanically: the same
intermediary name is the same class or member. Feather gen2 gives the readable names.

- A Calamus file names a method only on the class that declares it first. An override takes the
  name of the nearest supertype in the same JAR with the same official name and descriptor, as the
  Fabric remapper does; private and static methods never inherit a name.
- Hashed names (`f_…`, `m_…`) are the identity, so a member whose descriptor changed still
  matches (`descriptor-changed`). Unhashed names (`<init>`, JDK overrides such as `compareTo`)
  match only with the same intermediary descriptor.
- A member missing from the 1.2.5 class is looked up through the Beta 1.7.3 supertypes, as the
  RetroMCP matching does.

Each 1.2.5 class and member is then checked against the RetroMCP-name matching above:

| Check | Classes | Fields | Methods |
| --- | ---: | ---: | ---: |
| `agree` | 641 | 2,216 | 4,379 |
| `agree-override` | 0 | 0 | 64 |
| `calamus-only` | 9 | 444 | 487 |
| `retromcp-only` | 9 | 33 | 140 |
| `disagree` | 1 | 12 | 11 |
| `absent` (neither) | 372 | 1,547 | 2,975 |
| **Total** | **1,032** | **4,252** | **8,056** |

- `agree-override`: both name one virtual method, and RetroMCP answers with a supertype's
  declaration of it (for example `NBTTagFloat#write` against `NBTBase#writeTagContents`).
- 151 methods and 20 fields keep their Calamus identity with a new descriptor; 146 of them agree
  with RetroMCP.
- The Calamus view has 12,308 members against 12,798 in the table above. RetroMCP names 490
  members (287 fields, 203 methods) differently on the client and the server, so its union counts
  them twice; Calamus gives each one identity. Both RetroMCP names are cross-checked.
- Every official class outside the bundled libraries has a Calamus name in both eras.

### Findings

Every row that is not `agree`, `agree-override` or `absent` is a finding, listed by
`--findings-out`. Samples were checked in the official bytecode.

**Disagreements (24): Calamus is right in every sampled case.**

| 1.2.5 (RetroMCP) | Calamus in b1.7.3 | RetroMCP in b1.7.3 | Bytecode evidence |
| --- | --- | --- | --- |
| class `GuiErrorScreen` | `GuiUnused` | `GuiErrorScreen` | `uw` and `ce` have the same fields, methods and colour constants; b1.7.3 `GuiErrorScreen` is the out-of-memory screen, which 1.2.5 calls `GuiMemoryErrorScreen` (`calamus-only`) |
| `GuiSelectWorld#buttonRename`, `#buttonDelete` and their accessors (4) | swapped | same names | 1.2.5 stores the `selectWorld.delete` button in `m` (named `buttonRename`); Calamus pairs it with b1.7.3 `u`, which also holds the delete button |
| `EntityBoat#velocityX/Y/Z`, `EntityMinecart#velocityX/Y/Z` (6) | the class's own fields (`field_9386_l`, ...) | `Entity#motionX/Y/Z` | `setVelocity(DDD)` writes `Entity.motion*` and then the class's own fields in both eras (boat `an,ao,ap` against `j,k,l`, minecart `au,av,aw` against `q,r,s`); RetroMCP matched a Feather alias of `motionX` |
| `World#getChunkProvider` | `getIChunkProvider` | `getChunkProvider` | 1.2.5 `z()` and b1.7.3 `w()` both return the provider field; b1.7.3 `getChunkProvider` is the protected factory |
| `World#getTopSolidOrLiquidBlock` | `findTopSolidBlock` | `getTopSolidOrLiquidBlock` | 1.2.5 `g(II)I` tests `blocksMovement` (plus a leaves check) like b1.7.3 `findTopSolidBlock`; b1.7.3 `getTopSolidOrLiquidBlock` also accepts liquids |
| `Material#isOpaque` | `getIsTranslucent` | `getCanBlockGrass` | 1.2.5 `j()` and b1.7.3 `h()` have the same body (`if (flag) return false; return c();`); `getCanBlockGrass` returns `true` |
| `EntityLiving#cameraPitch` | `field_9328_R` | `cameraPitch` | `prev = current` copies `bG` into `bF` (1.2.5) and `ag` into `af` (b1.7.3); RetroMCP's b1.7.3 `cameraPitch` is the copy |
| `RenderBlocks#renderCrossedSquares(Block,III)Z` | `renderBlockReed(Block,III)Z` | `renderCrossedSquares(Block,IDDD)V` | both dispatchers compute the colour and call the `(IDDD)V` drawer |
| `EntityWolf#isShaking` | `isWolfShaking` | `field_25042_g` | the field is set and read at the same offsets (80, 102, 195) of `onUpdate` in both eras |
| `ItemDye#dyeColors:[I`, `NoiseGeneratorOctaves#generateNoiseOctaves`, `SaveFormatComparator#compareTo`, `GuiStats#drawGradientRect`, `BlockJukeBox#ejectRecord` (5) | same descriptor | a same-name member of another descriptor | RetroMCP's name fallback picks an overload or a bridge; the Calamus match keeps the descriptor |

`RenderFallingSand#renderBlocks` and `EntityClientPlayerMP#incrementStat` were not sampled; their
Calamus match keeps the class's own declaration where RetroMCP takes an inherited one.

**RetroMCP-only (9 classes, 173 members).**

- 82 members belong to the 9 classes. RetroMCP is right on the two sampled: b1.7.3
  `Packet0KeepAlive` (empty, registered as packet 0) is matched by Calamus, by shape, to 1.2.5
  `Packet254ServerPing` (empty, packet 254) instead of 1.2.5 `Packet0KeepAlive` (packet 0, now
  with an int id), and `IsoImageBuffer` has the same fields and methods in both eras, which
  Calamus leaves unmatched. `ChunkLoader` keeps only its two static converters in 1.2.5, so the
  RetroMCP match is partial. The isometric-preview classes (`CanvasIsomPreview`,
  `ThreadRunIsoClient`, `TerrainTextureManager`, `OsMap`), `EnumOS1` and `GuiMultiplayer` (whose
  b1.7.3 counterpart is 1.2.5 `GuiScreenServerList` under Calamus) were not sampled.
- 75 constructors and 12 other members match only by name to another descriptor (RetroMCP's
  `signature-changed` fallback); they are not descriptor-preserving correspondences.
- 4 members keep their descriptor and look like Calamus misses
  (`Packet52MultiBlockChange#metadataArray`, `EntityClientPlayerMP#wasSneaking`,
  `Minecraft#clickMiddleMouseButton`, `PathEntity#getCurrentNodeVec3d`).

**Calamus-only (9 classes, 931 members).** RetroMCP misses these because MCP renamed them between
the eras: `WorldProviderEnd`, `ChunkProviderEnd` and `BiomeGenEnd` come from the b1.7.3 sky
dimension, `Direction` is b1.7.3 `ModelBed`, `ThreadServerSleep` and `ThreadClientSleep` are the
two `ThreadSleepForever` classes, and most members are b1.7.3 `field_…`/`func_…` names that 1.2.5
renamed (`StepSound#stepSoundVolume` is `field_1677_b`).

The bridge remap takes the Calamus match, except where a finding above shows it wrong; the
packet-id case is why the RetroMCP cross-check stays.

### Correspondence table (`era-correspondence 1`)

`--correspondence-out` writes one line per 1.2.5 class (`c`) and declared field (`f`) or method
(`m`), without `<clinit>`, in Calamus order. It is built from the official JARs, so it stays under
`local/`. Its schema is
[`contracts/formats/era-correspondence.format`](../../contracts/formats/era-correspondence.format).

```text
era-correspondence 1
c <check> <intermediary> <1.2.5 client> <1.2.5 server> <b1.7.3 client> <b1.7.3 server> <feather 1.2.5> <feather b1.7.3> <retromcp 1.2.5> <retromcp b1.7.3>
m <check> <owner> <intermediary> <descriptor> <b1.7.3 owner> <b1.7.3 descriptor> <1.2.5 client> <1.2.5 server> <b1.7.3 client> <b1.7.3 server> <feather 1.2.5> <feather b1.7.3> <retromcp 1.2.5> <calamus in retromcp b1.7.3> <retromcp b1.7.3> <detail>
```

Fields use the `m` layout with the `f` tag. Absent sides are `-`; descriptors use intermediary
names, which are the same in both eras; `detail` is `descriptor-changed` or `-`. The table holds
13,340 lines and is byte-identical across runs.

## TSV formats

All outputs are deterministic UTF-8 LF TSV files with a format marker on line 1 and column headers
on line 2.

### `vanilla-era-delta 2` (committed public table)

Columns: `concept`, `mc125_class`, `mc125_client_obf`, `mc125_server_obf`, `b173_class`,
`b173_client_obf`, `b173_server_obf`, `class_status`, `members_total`, `same_semantics`,
`different_equivalent`, `none`, `delta_notes`, `correspondence_source`.

Version 2 adds `correspondence_source`, the matchings that map the class to Beta 1.7.3:
`calamus+retromcp` (both name the same class), `calamus` or `retromcp` (only one finds one),
`conflict` (they name different classes) or `-` (neither). The other columns are unchanged from
version 1, which RetroMCP names alone still decide.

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
java -Xmx1g census/mod-surface/modscan/ModScan.java era-delta \
  --out-dir local/era-delta \
  --vanilla-out census/era-delta/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv \
  /path/to/your/mc125-mods
java -Xmx1g census/mod-surface/modscan/ModScan.java era-delta \
  --out-dir local/era-delta-check \
  --vanilla-out local/era-delta-check/vanilla.tsv \
  /path/to/your/mc125-mods
diff -u census/era-delta/vanilla-era-delta-1.2.5-vs-b1.7.3.tsv local/era-delta-check/vanilla.tsv
rm local/era-delta-check/vanilla.tsv
diff -ru local/era-delta local/era-delta-check
```
