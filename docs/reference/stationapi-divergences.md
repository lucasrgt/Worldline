---
title: StationAPI divergence root causes
description: Bytecode and runtime bisection of the four StationAPI server-simulation divergences once left unexplained, and their resolution.
status: stable
since: 2.0
---

# StationAPI divergence root causes

Under `evidence/b1.7.3/stationapi/server-simulation` (`2e8f66c07`), fifteen of the nineteen frozen
vanilla `server-simulation` cases diverge from vanilla:

- Three sky-world (`dimension 1`) cases diverge at setup (`nether`, `generated-17320110802`,
  `generated-17320110803`).
- Eleven client cases first diverge at tick 3 because StationAPI sends an extra `0xFE` managed
  packet at login; on the Beta 1.7.3 `NetworkManager` writer schedule that overflows the 5120-byte
  socket buffer and delivers `Packet1Login` one tick early (tick 3 instead of tick 4).
- Four simulation divergences were previously open (`block-physics` at tick 202, plus the
  post-login furnace and crafting divergences of `mp-blocks-containers-world`, `players-actions`,
  and `generated-17320110900`, which come after tick 3 on the writer schedule).

All four open divergences were bisected against pinned `StationAPI-2.0.0-alpha.6.5.jar`
(`2f398b25df588026bc9a53d3fcca7e55a449e5aeda670023f3ccd6acab2a1978`) and verified empirically on an
unmodified `KnotServer nogui` server boot plus counterfactual lockstep runs on both `5079281d5`
(before the writer schedule) and `2e8f66c07` (with the writer schedule), with zero edits to
StationAPI or frozen hashes.

## Summary

| Case | Post-login / world state divergence | StationAPI module and mixin/method | Primary cause | Counterfactual with `StatList.init()` restored |
| --- | --- | --- | --- | --- |
| `block-physics` | Tick 202: netherrack fire at `(68, 91, 70)` returns early, shifting `World.rand`, `World.updateLCG`, and pending ticks (`440` vs `443`) | `station-blocks-v0` `FireBlockMixin#stationapi_allowInfiniburnBlocks` (`BlockFire.updateTick`, `pt.a` / `class_474.method_1602`) | Empty `BlockTags.INFINIBURN` | Matches frozen vanilla `block-physics.sha256` across all 1,600 ticks (`8ad7a807c36051ba...`, 6,815,668 bytes) |
| `mp-blocks-containers-world` | Furnace at `(-37, 66, -27)` filled with stick (`280:1:0`) returns fuel time `0` and stays `id 61` instead of lighting (`id 62` -> `61`: ticks 44->144 pre-retime; ticks 65->165 on `2e8f66c07`) | `station-recipes-v0` `FurnaceBlockEntityMixin#stationapi_getCustomBurnTime` -> `FuelRegistry#getFuelTime`; `station-vanilla-fix-v0` `VanillaFuelItemFixImpl#registerFuel` | Empty `ItemTags.WOODEN_STICKS`, `COALS`, `SAPLINGS` | Restores furnace ignition (`62 3` at tick 65 -> `61 3` at tick 165 on `2e8f66c07`; matches vanilla ticks 0..181 beyond `pk=` pre-writer-schedule), then exposes genuine StationAPI grass-bonemeal bug (`DyeItemMixin` / `BonemealAPI`, tick 182 pre-retime / tick 290 on `2e8f66c07`) |
| `players-actions` | 2x2 planks crafting leaves slot 0 empty (`win=0:63b684a607d984af` vs `0:88761997c7474c46` at tick 112 on `2e8f66c07`; tick 84 pre-retime) and yields `cursor=-` instead of workbench `58:1:0` at tick 120 | `station-vanilla-fix-v0` `CraftingRecipeManagerMixin` / `BasicBlockRecipesMixin#stationapi_tagifyShapedRecipes` -> `VanillaTagRecipeFixImpl#tagifyIngredients`; `station-recipes-v0` `StationShapedRecipe#matches` | Empty `ItemTags.PLANKS` | Crafts `72:1:0` at tick 112 and `58:1:0` at ticks 114/120 on `2e8f66c07`; matched vanilla on all 200 ticks (77,853 lines) beyond `pk=` pre-writer-schedule |
| `generated-17320110900` | Pre-writer-schedule tick 227: 3x3 workbench two-plank sticks grid leaves slot 0 empty (`win=1:a061a1cddd73f37b` vs `1:d92fbc87f10d3c38`); on `2e8f66c07` the tick-3 early login shifts `carol` before `cwin=1` opens | Same `CraftingRecipeManagerMixin` / `VanillaTagRecipeFixImpl` / `StationShapedRecipe#matches` path as `players-actions` | Empty `ItemTags.PLANKS` (masked by tick-3 login shift on `2e8f66c07`) | Matched vanilla on all 260 ticks (123,571 lines) beyond `pk=` pre-writer-schedule; on `2e8f66c07` `carol` never opens `cwin=1` under StationAPI so `ASIS == STAT` |

> **Writer-schedule note:** Because StationAPI's extra `0xFE` login packet overflows Beta 1.7.3's
> 5120-byte `NetworkManager` writer buffer and delivers `Packet1Login` one tick early, every client
> case that does not diverge at setup now first diverges at tick 3. Separate causes by comparing
> post-login simulation state per tick (crafting window slots and cursor, furnace block ID `61`/`62`,
> pending-tick queue, and world list), not by first-divergence tick number alone.

## 1. Shared primary cause: missing `StatList.init()` before `stationapi_loadData`

In official Minecraft Beta 1.7.3 `MinecraftServer.main`, bytecode offset 0 executes:

```text
0: invokestatic gg.a:()V   // Babric intermediary: net/minecraft/class_217.method_748() (StatList.init)
```

`StatList.<clinit>()` calls `initMinableStats`, which reads `Block.blocksList` (`na.m` /
`class_17.field_1937`). That class-initializes `Block` (`class_17`) and transitively `Item`
(`class_124`):

1. `station-flattening-v0` `BlockMixin#stationapi_setupRegistry` creates `BlockRegistry.INSTANCE`,
   registers `stationapi:blocks` in `Registries.REGISTRIES`, and fires `BlockRegistryEvent` so
   `station-vanilla-fix-v0` `VanillaBlockFixImpl#registerBlocks` populates 97 vanilla blocks.
2. `station-flattening-v0` `ItemMixin#stationapi_setupRegistry` creates `ItemRegistry.INSTANCE`,
   registers `stationapi:items` in `Registries.REGISTRIES`, and fires `ItemRegistryEvent` so
   `station-vanilla-fix-v0` `VanillaItemFixImpl#registerItems` populates 202 vanilla items.

Later, inside `MinecraftServer.startServer()` (`method_2166`, before `"Preparing level ..."`),
`station-resource-loader-v0` `MinecraftServerMixin#stationapi_loadData` posts
`DataResourceReloaderRegisterEvent` and `DataReloadEvent`. `station-registry-api-v0`
`TagReloaderImpl#registerTagLoader` constructs `TagManagerLoader` from
`ServerDynamicRegistryType.createCombinedDynamicRegistries()`, whose static
`STATIC_REGISTRY_MANAGER` wraps `Registries.REGISTRIES`.

On an unmodified `KnotServer nogui` server boot, `StatList.init()` runs first on `main`, so
`TagManagerLoader#reload` sees 9 registries (including `stationapi:blocks` with 97 entries and
`stationapi:items` with 202 entries) and binds all vanilla tags.

Under Worldline's lockstep harness, `LockstepAgent` replaces `MinecraftServer.main` directly with
`IntermediaryLockstepMain.main` without calling `StatList.init()`. Neither `new MinecraftServer()`
nor `PropertyManager`, `NetworkListenThread`, `ServerConfigurationManager`, or `EntityTracker`
touches `StatList`, `Block`, or `Item`. Therefore, when `LockstepLoaderHooks.beforeWorlds` runs
`MinecraftServerMixin#stationapi_loadData`:

1. `Registries.REGISTRIES` holds only 4 registries (`stationapi:message_listeners`,
   `stationapi:packet_types`, `stationapi:dimensions`, `stationapi:json_recipe_parsers`). Neither
   `stationapi:blocks` nor `stationapi:items` exists yet.
2. `TagManagerLoader#reload` scans zero block or item tag JSON files and logs zero warnings.
3. Only later, inside `new WorldServer(...)`, do `Block.<clinit>()` and `Item.<clinit>()` execute,
   leaving every block and item `RegistryEntry.Reference.tags` map permanently empty.

This combines a **lockstep harness startup-order omission** (`LockstepAgent` bypassing
`StatList.init()`) with a **latent StationAPI fragility** (`stationapi_loadData` and
`TagManagerLoader` relying implicitly on `MinecraftServer.main` having triggered `Block`/`Item`
static init, with no bootstrap guard or warning).

## 2. Per-case causal chains

### 2.1 `block-physics` (tick 202)

- **Module and method:** `station-blocks-v0` `FireBlockMixin#stationapi_allowInfiniburnBlocks`
  (`@ModifyConstant` on `BlockFire.updateTick`, `pt.a` / `class_474.method_1602`).
- **Mechanism:** Vanilla sets
  `boolean infiniburn = world.getBlockId(x, y - 1, z) == Block.netherrack.blockID`.
  `FireBlockMixin` replaces both boolean constants with
  `world.getBlockState(x, y - 1, z).isIn(BlockTags.INFINIBURN, BlockTagContext.of(...)) ? 1 : 0`
  with no vanilla ID fallback. (By contrast, `LeavesBlockMixin` and `CropBlockMixin` wrap and fall
  back to the original vanilla check, so leaves and crops are unaffected by empty tags.)
- **Trace chain:** `block-physics.script` places netherrack (`87`) at `(68, 90, 70)`, fire (`51`)
  at `(68, 91, 70)`, and wool (`35`) beside it at `(69, 91, 70)`. Through tick 161 wool makes
  `canNeighborBurn == true`, bypassing the `!infiniburn && !canNeighborBurn` guard. At tick 162
  the wool burns into fire (`51 0`) and `(68, 91, 70)` schedules its next update 40 ticks later at
  tick 202. At tick 202, `canNeighborBurn` is `false` and `BlockTags.INFINIBURN`
  (`data/minecraft/stationapi/tags/blocks/infiniburn.json`) is empty, so `(68, 91, 70)` enters
  `if (!infiniburn && !canNeighborBurn)`. Because `meta=2 <= 3` on an opaque block, `(68, 91, 70)`
  stays `51 2` (matching vanilla block edits) but returns early before the fire-spread
  `World.rand` draws. That shifts `World.rand`, leaves `(69, 91, 70)` at `51 0` instead of `51 1`,
  changes snow/ice random-tick branching (`nextInt(16) == 0`), shifts `World.updateLCG`
  (`723302294` vs `1409905421`), and alters random-ticked fluid scheduling (`440` vs `443` pending
  ticks).
- **Counterfactual:** With `StatList.init()` called before `stationapi_loadData` on `2e8f66c07`,
  all 1,600 ticks of `block-physics` (6,815,668 bytes) equal frozen vanilla `block-physics.sha256`
  (`8ad7a807c36051ba1b75b88f58adafa10f7bb39b8b9eee64344ce78e86d271a1`) byte-for-byte.

### 2.2 `mp-blocks-containers-world` (furnace tick 44 / 65, plus genuine bug at tick 182 / 290)

- **Furnace modules and methods:**
  - `station-recipes-v0` `FurnaceBlockEntityMixin#stationapi_getCustomBurnTime` (`@Inject` at
    `HEAD`, cancellable, on `TileEntityFurnace.getItemBurnTime` / `method_1280`), delegating
    unconditionally to `FuelRegistry#getFuelTime(ItemStack)`.
  - `station-vanilla-fix-v0` `VanillaFuelItemFixImpl#registerFuel` registers wooden blocks (`300`)
    and lava bucket (`20000`) via `FuelRegistry.addFuelItem`, but registers sticks (`100`), coals
    (`1600`), and saplings (`100`) only via `FuelRegistry.addFuelTag` (`ItemTags.WOODEN_STICKS`,
    `ItemTags.COALS`, `ItemTags.SAPLINGS`).
- **Trace chain:** Player 1 (`bob`) places `15:4:0` (iron ore) in furnace slot 0 and `280:1:0`
  (stick) in slot 1 at `(-37, 66, -27)`. `FuelRegistry#getFuelTime` finds `ItemTags.WOODEN_STICKS`
  (`data/c/stationapi/tags/items/sticks/wooden.json`) empty and no `ITEM_FUEL_TIME` entry for
  `Item.STICK`, returning `0` instead of `100`. The furnace stays unlit (`id 61`) instead of
  lighting (`id 62`) for 100 ticks (ticks 44->144 pre-retime; ticks 65->165 on `2e8f66c07`).
- **Counterfactual:** Calling `StatList.init()` before `stationapi_loadData` binds `WOODEN_STICKS`,
  `COALS`, and `SAPLINGS`. On `2e8f66c07` the furnace lights (`b -37 66 -27 62 3` at tick 65) and
  burns out 100 ticks later (`b -37 66 -27 61 3` at tick 165). Pre-writer-schedule (`5079281d5`),
  ticks 0..181 matched vanilla on every non-`pk` line, including stick ignition, burnout, and coal
  smelting.
- **Additional API observation (`FuelRegistry#getFuelTime`):** `FuelRegistry#getFuelTime` calls
  `stack.getRegistryEntry().streamTags()`, which evaluates under `TagEvaluationContext.BYPASSED`
  (`ignoreTagConditions() == true`) rather than `stack.streamTags(TagEvaluationContext.DEFAULT)`.
  Any fuel tag entry using item metadata/NBT conditions (for example `minecraft:coal@0` or
  `minecraft:coal@1`) matches all damage values of that base item.

### 2.3 `players-actions` (ticks 84/85; 112/114/120 on `2e8f66c07`) and `generated-17320110900`

- **Modules and methods:**
  - `station-vanilla-fix-v0` `CraftingRecipeManagerMixin#stationapi_tagifyShapedRecipes` and
    `BasicBlockRecipesMixin#stationapi_tagifyShapedRecipes` call
    `VanillaTagRecipeFixImpl#tagifyIngredients`, replacing `Block.PLANKS` (`class_17.field_1949`)
    in vanilla shaped recipes with `ItemTags.PLANKS` (`data/c/stationapi/tags/items/planks.json` ->
    `#c:planks/oak` -> `minecraft:oak_planks`) and registering them as `StationShapedRecipe`.
  - `station-recipes-v0` `StationShapedRecipe#matches` checks `stack.isIn(tagKey)` with no vanilla
    item-ID fallback.
- **Trace chain (`players-actions`):** When `alice` clicks oak planks (`5:16:0`) into 2x2
  inventory slots 1 and 2 (wooden pressure plate `72:1:0`: tick 84 pre-retime; tick 112 on
  `2e8f66c07`), empty `ItemTags.PLANKS` makes `StationShapedRecipe#matches` return `false` so
  output slot 0 stays empty (`win=0:63b684a607d984af` vs `0:88761997c7474c46` on `2e8f66c07`). Two
  more planks into slots 3 and 4 (workbench `58:1:0`: tick 85 pre-retime; tick 114 on `2e8f66c07`)
  fail identically, leaving `cursor=-` instead of `cursor=58:1:0` at tick 120. Pre-writer-schedule,
  restoring `StatList.init()` made all 200 ticks (77,853 lines) match vanilla beyond `pk=`.
- **Trace chain (`generated-17320110900`):** Pre-writer-schedule (`5079281d5`), `carol` opened a
  3x3 workbench (`cwin=1`) and clicked oak planks into slots 1 and 4 at tick 227 (sticks `"#"`,
  `"#"`); empty `ItemTags.PLANKS` caused the exact same `StationShapedRecipe#matches` failure, and
  restoring `StatList.init()` made all 260 ticks (123,571 lines) match vanilla beyond `pk=`. Under
  the `2e8f66c07` writer schedule, the tick-3 early-login shift alters `carol`'s sequence before
  tick 384 so `cwin=1` never opens under StationAPI (`ASIS == STAT` across all 205,826 lines).

## 3. Genuine upstream StationAPI bug uncovered at bonemeal (`BonemealAPI`)

Even with `StatList.init()` restored and every tag bound, grass bonemeal in
`mp-blocks-containers-world` (`alice` using `351:32:15` on the top face of an isolated grass block
`2:0` at `(-34, 65, -23)`; tick 182 pre-retime, tick 290 on `2e8f66c07`) diverges from vanilla:

- **Vanilla (`gu.a` / `ItemDye.onItemUse`, pre-retime tick 182):** spawns yellow dandelion `37:0`
  at `(-34, 66, -23)` with `World.rand` untouched (`rng=95c79915a379`).
- **StationAPI (`station-items-v0` `DyeItemMixin#stationapi_onBonemealUse` ->
  `BonemealAPI#generate`):** cancels vanilla `ItemDye.onItemUse`, spawns tall grass `31:1` at
  `(-34, 66, -23)` (both pre-retime tick 182 and `2e8f66c07` tick 290), and mutates `World.rand`
  (`rng=4e1da00ba867` pre-retime), shifting `World.updateLCG` and random ticks from the next tick
  onward.

Bytecode comparison of `BonemealAPI.<clinit>` / `#generate` against official `gu.a` proves four
behavioral differences on real dedicated servers with zero extra mods:

1. **Wrong plant weights:** `BonemealAPI.<clinit>` registers `GrassFeature` weight `10`,
   `Block.DANDELION` weight `1`, and `Block.ROSE` weight `1` in `WeightedList` (`10/12 = 83.33%`
   tall grass, `1/12 = 8.33%` dandelion, `1/12 = 8.33%` rose) instead of vanilla's `9/10 = 90%`
   tall grass, `2/30 = 6.67%` dandelion, `1/30 = 3.33%` rose (vanilla exact integer weights are
   `27 : 2 : 1`).
2. **Wrong RNG source:** `BonemealAPI#generate` draws from `world.random` (`class_18.field_214`),
   whereas vanilla `ItemDye.onItemUse` draws from `Item.itemRand` (`ej.b` / `class_124.field_1145`).
3. **Different spread pattern and count:** `BonemealAPI#generate` loops `for (byte i = 0; i < 127; i++)`
   over a uniform `7x5x7` box (`nextInt(7) - 3`, `nextInt(5) - 2`, `nextInt(7) - 3`) instead of
   vanilla's 128-iteration `i / 16` centered random walk.
4. **Clicked-face offset:** `BonemealAPI#generate` attempts the initial plant at
   `(x + side.offsetX, y + side.offsetY, z + side.offsetZ)` rather than vanilla's `(x, y + 1, z)`.

## 4. Hazard reached when tags bind

With `StatList.init()` before `stationapi_loadData`, one more StationAPI map-iteration site runs:
`net/modificationstation/stationapi/api/registry/RegistryEntryList$Named#copyOf(Ljava/util/Map;)V`
(`hash-iteration:java/util/Map.keySet`, in `station-registry-api-v0`). A bound tag copies its
membership map and lists its keys. The `stationapi`, `stationapi+probe` and local StationAPI PINs
declare it.

## 5. Resolution

The oracle twins now call `StatList.func_27092_a()` first, as the official `main` does (see
[Main prefix](server-simulation/determinism.md#main-prefix)). The `stationapi` variant was refrozen:

| Case | Old `traces.sha256` | New | First divergence from vanilla |
| --- | --- | --- | --- |
| `block-physics` | `9c4299208f8e` | `8ad7a807c360` | none: equals frozen vanilla |
| `players-actions` | `64fcd7d2d34b` | `71ab7b2f7d94` | tick 3 (login); the plank recipes craft as in vanilla |
| `mp-blocks-containers-world` | `1bdfcce72123` | `102fcace8b5c` | tick 3 (login); the furnace lights from a stick as in vanilla; bone meal on grass still differs in tick 290 |
| `generated-17320110900` | `b24377288031` | unchanged | tick 3 (login); `carol` never opens the workbench under the shift |
| `nether` | `c759cea42056` | `d7d132893b2e` | setup (sky world) |
| `generated-17320110802` | `c287f98a4802` | `3c5926e97beb` | setup (sky world) |
| `generated-17320110803` | `3c34fba1ffc6` | `be988e2b281d` | setup (sky world) |
| `generated-17320110804` | `8780932dda1a` | `9ee1b968491f` | tick 3 (login), then the sky world |
| `mp-nether-edges` | `7651d8ff6b53` | `560d2c9db821` | tick 3 (login), then the sky world |

The other ten cases keep their hashes: `arrow-explosion`, `generated-inputs`, `mushroom-spread`
and `world-only` equal vanilla, and `generated-17320110800`, `generated-17320110801`,
`mp-boats-fishing-sleep`, `mp-minecarts-rails`, `mp-pvp-wolves-handoff` and `mp-redstone-pistons`
first diverge in tick 3. `stationapi+probe` `probe-surfaces` moved from `746d503e5fa7` to
`36aa75821e67`. Five of the nineteen cases now equal vanilla and fourteen diverge.

What remains are real StationAPI differences: the sky dimension it registers, its extra `0xFE`
login packet and the `BonemealAPI` grass-bonemeal path (section 3). The empty-tag divergences of
section 2 are gone. The vanilla traces did not move: Beta 1.7.3 26/26 and 1.2.5 7/7 match their
frozen hashes with the call, as do `modloadermp` 19/19, `modloadermp+probe`, `ornithe` 19/19,
`ornithe+probe` and `forge-1.2.5` 7/7.
