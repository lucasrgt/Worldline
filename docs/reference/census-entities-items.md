---
title: Entity and Item Behavioral Census (Beta 1.7.3)
description: Observed behavioral census for every Minecraft Beta 1.7.3 EntityList entry, the player, and every block/non-block item, frozen via the dual-twin execution method.
status: stable
since: 2.0
---

# Entity and Item Behavioral Census (Beta 1.7.3)

The Entity and Item Behavioral Census freezes machine-verifiable behavioral facts observed by
executing real Minecraft Beta 1.7.3 server logic headlessly across both the untouched official
server JAR and its RetroMCP-mapped twin. It complements the existing registry/block census under
`behavior/functional-census/b1.7.3/` without modifying any existing census files or schemas.

## Commands

Pinned to JDK 21 (the entry point fails closed on any other feature release). Always cap JVM heap
at `-Xmx1g` and unset `DISPLAY`/`WAYLAND_DISPLAY` for headless runs:

```bash
export PATH=$HOME/.local/share/jdk/jdk-21.0.13+9/bin:$PATH
export JAVA_HOME=$HOME/.local/share/jdk/jdk-21.0.13+9
unset DISPLAY WAYLAND_DISPLAY

# Verify all 14 frozen TSVs from a cold start (4 processes MATCH, <= 2 concurrent JVMs)
rm -rf .worldline/census
java -Xmx1g tools/harness/census/EntityItemCensus.java verify

# Re-freeze all 14 TSVs under behavior/functional-census/{entities,items}/
java -Xmx1g tools/harness/census/EntityItemCensus.java freeze
```

`EntityItemCensus.java` is a standalone JEP 330 single-file entry point. It compiles the ASM
randomness-rewriting launcher, shared probes, mapped twin, and official twin into
`.worldline/census/classes/` with `-J-Xmx1g -encoding UTF-8 -Xlint:all -Werror`, extracts non-class
resources from the official server JAR for the mapped twin, verifies the official server JAR
SHA-256 against `games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties`, and delegates execution to
`CensusRunner`. Remove `.worldline/census/` after verification when keeping the workspace clean.

## Twin Method & Resource Discipline

Every `verify` or `freeze` run executes **4 separate fresh headless JVM processes** in two
sequential pairs (at most **2 concurrent game JVMs** at any moment, each capped at `-Xmx1g` with
`DISPLAY` and `WAYLAND_DISPLAY` removed and `-Djava.awt.headless=true`):

1. **Mapped pair (`mapped-1`, `mapped-2`):** runs `MappedCensusMain` against the RetroMCP-mapped
   server classes in `local/workspaces/b1.7.3/minecraft_server/bin` plus extracted official JAR
   non-class resources.
2. **Official pair (`official-1`, `official-2`):** runs `OfficialCensusMain` compiled directly
   against the untouched official Beta 1.7.3 server JAR
   (`033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d`).

Inside every game JVM, `CensusLauncher` + `CensusRewriter` rewrites no-arg `new java.util.Random()`
allocations in game classes to `CensusRandom.create(role)` so all world, entity, block, item,
tile-entity, and explosion PRNGs are deterministically seeded from `CensusConfig` (`WORLD_SEED =
17320110707L`, `RAND_SEED = 17320110701L`, `MATH_SEED = 17320110703L`, `ENTITY_SEED =
17320110704L`, `DROP_SEED = 17320110800L`, `SPAWN_SEED = 17320110900L`, `DESPAWN_SEED =
17320111000L`). All 4 processes must emit **byte-identical** TSVs for all 14 files; any single-byte
divergence fails hard.

World spawn is configured at `(-22, 64, -22)` inside the preloaded chunk grid `[-2..2] x [-2..2]`.
This keeps `EntityPlayerMP` spawn jitter `[-32..-13]` inside loaded chunks while placing the
`(0, 64, 0)` test arena strictly outside the 16-block `WorldServer.canMineBlock` spawn-protection
radius so non-op item probes (notably `ItemBucket`) exercise real in-world block modification.

## Evidence Binding & Lazuli Provenance

Every data table and manifest under `behavior/functional-census/entities/` and
`behavior/functional-census/items/` uses LF line endings and binds each row to an explicit
`evidence_id` and deterministic SHA-256 `signature`:

- `evidence_id`: `census-b1.7.3-<group>-<table>` (for example `census-b1.7.3-entities-attributes`
  or `census-b1.7.3-items-tool-mining`).
- `signature`: lowercase SHA-256 hex (computed via `oracles/harness/HexDigest.java`) over the
  canonical UTF-8 payload:

  ```text
  census:behavior/functional-census/<group>/<file>.tsv\n<tab-joined data columns>\t<evidence_id>
  ```

- `manifest.tsv` (one per group) binds each `census:behavior/functional-census/<group>/<file>.tsv`
  reference to its `table_evidence_id`, `row_count`, `columns`, whole-file `file_sha256`, and
  `official_jar_sha256`, allowing Lazuli's provenance gate to cite
  `census:behavior/functional-census/entities/...` and `census:behavior/functional-census/items/...`.

## Inventory of Frozen TSV Files

### Entities (`behavior/functional-census/entities/`)

| File | Rows | Columns | `table_evidence_id` |
| --- | ---: | ---: | --- |
| `attributes.tsv` | <!-- worldline:value census.entities.attributes.rows -->29<!-- /worldline:value --> | <!-- worldline:value census.entities.attributes.cols -->21<!-- /worldline:value --> | `census-b1.7.3-entities-attributes` |
| `drops.tsv` | <!-- worldline:value census.entities.drops.rows -->35<!-- /worldline:value --> | <!-- worldline:value census.entities.drops.cols -->15<!-- /worldline:value --> | `census-b1.7.3-entities-drops` |
| `combat.tsv` | <!-- worldline:value census.entities.combat.rows -->335<!-- /worldline:value --> | <!-- worldline:value census.entities.combat.cols -->18<!-- /worldline:value --> | `census-b1.7.3-entities-combat` |
| `knockback.tsv` | <!-- worldline:value census.entities.knockback.rows -->84<!-- /worldline:value --> | <!-- worldline:value census.entities.knockback.cols -->14<!-- /worldline:value --> | `census-b1.7.3-entities-knockback` |
| `despawn.tsv` | <!-- worldline:value census.entities.despawn.rows -->28<!-- /worldline:value --> | <!-- worldline:value census.entities.despawn.cols -->13<!-- /worldline:value --> | `census-b1.7.3-entities-despawn` |
| `spawn_conditions.tsv` | <!-- worldline:value census.entities.spawn_conditions.rows -->176<!-- /worldline:value --> | <!-- worldline:value census.entities.spawn_conditions.cols -->12<!-- /worldline:value --> | `census-b1.7.3-entities-spawn-conditions` |
| `biome_spawns.tsv` | <!-- worldline:value census.entities.biome_spawns.rows -->115<!-- /worldline:value --> | <!-- worldline:value census.entities.biome_spawns.cols -->11<!-- /worldline:value --> | `census-b1.7.3-entities-biome-spawns` |
| `manifest.tsv` | <!-- worldline:value census.entities.manifest.rows -->7<!-- /worldline:value --> | <!-- worldline:value census.entities.manifest.cols -->8<!-- /worldline:value --> | `census-b1.7.3-entities-manifest` |

### Items (`behavior/functional-census/items/`)

| File | Rows | Columns | `table_evidence_id` |
| --- | ---: | ---: | --- |
| `attributes.tsv` | <!-- worldline:value census.items.attributes.rows -->202<!-- /worldline:value --> | <!-- worldline:value census.items.attributes.cols -->18<!-- /worldline:value --> | `census-b1.7.3-items-attributes` |
| `tool_mining.tsv` | <!-- worldline:value census.items.tool_mining.rows -->1260<!-- /worldline:value --> | <!-- worldline:value census.items.tool_mining.cols -->12<!-- /worldline:value --> | `census-b1.7.3-items-tool-mining` |
| `use_behavior.tsv` | <!-- worldline:value census.items.use_behavior.rows -->203<!-- /worldline:value --> | <!-- worldline:value census.items.use_behavior.cols -->16<!-- /worldline:value --> | `census-b1.7.3-items-use-behavior` |
| `crafting.tsv` | <!-- worldline:value census.items.crafting.rows -->151<!-- /worldline:value --> | <!-- worldline:value census.items.crafting.cols -->14<!-- /worldline:value --> | `census-b1.7.3-items-crafting` |
| `crafting_summary.tsv` | <!-- worldline:value census.items.crafting_summary.rows -->145<!-- /worldline:value --> | <!-- worldline:value census.items.crafting_summary.cols -->10<!-- /worldline:value --> | `census-b1.7.3-items-crafting-summary` |
| `manifest.tsv` | <!-- worldline:value census.items.manifest.rows -->5<!-- /worldline:value --> | <!-- worldline:value census.items.manifest.cols -->8<!-- /worldline:value --> | `census-b1.7.3-items-manifest` |

## Schema and Observation Methodology

### 1. `entities/attributes.tsv` (<!-- worldline:value census.entities.attributes.rows -->29<!-- /worldline:value --> rows)

Covers all <!-- worldline:value func_census.b173.entity.subjects -->24<!-- /worldline:value --> `EntityList` registrations present in Beta 1.7.3 (`1, 9, 10, 11, 20, 21, 40, 41, 48,
49, 50, 51, 52, 53, 54, 55, 56, 57, 90, 91, 92, 93, 94, 95`) plus `Player` (`-1`), expanding
multi-state variants (`Slime` `size-1`/`size-2`/`size-4`, `PigZombie` `default`/`angry`, `Wolf`
`wild`/`tamed`).

Columns:
`subject_id`, `entity_id`, `entity_name`, `variant`, `instantiable`, `category`, `width`,
`height`, `eye_height`, `max_health`, `base_move_speed`, `immune_to_fire`, `ignited_in_daylight`,
`daylight_fire_damage`, `burns_in_daylight`, `max_spawned_in_chunk`, `fall_damage_h3`,
`fall_damage_h6`, `fall_damage_h10`, `evidence_id`, `signature`.

How each column was observed:
- `width`, `height`, `eye_height`, `max_health`, `max_spawned_in_chunk`: constructed live via
  `EntityList.createEntityInWorld` (or `EntityPlayerMP` for `Player`) and queried via live fields
  and `getEyeHeight()` / `getMaxSpawnedInChunk()`.
- `ignited_in_daylight`, `daylight_fire_damage`, `burns_in_daylight`: entity placed at
  `(0.5, 65.0, 0.5)` on an open stone floor under noon sky (`worldTime = 6000L`, skylight computed)
  with `health = 200`, `fire = 0`, and ticked 200 times via `Entity.onUpdate()`. Records whether
  `fire > 0` ever occurred, total health lost, and whether both ignition and fire damage occurred.
- `fall_damage_h3`, `fall_damage_h6`, `fall_damage_h10`: arena set to night (`worldTime = 18000L`,
  `calculateInitialSkylight()`) so daylight burning cannot pollute fall damage; entity placed at
  `(0.5, 65.0 + H, 0.5)` with `health = 200`, `fire = 0`, `fallDistance = 0`, zero velocity,
  `onGround = false`, and ticked via `onUpdate()` until landing (`onGround && tick > 0`). For
  `EntityPlayerMP`, whose server-side `updateFallState` is a no-op, the probe integrates vanilla
  gravity `vy = (vy - 0.08) * 0.98` and invokes `EntityPlayerMP.handleFalling(dy, landed)` directly.

### 2. `entities/drops.tsv` (35 rows)

Runs `DROP_TRIALS = 64` seeded deaths per entity/variant (adding `Creeper` `skeleton-kill`, `Pig`
`burning`, `Sheep` `sheared`, and `Slime` `size-1`/`size-2`/`size-4`).

Columns:
`subject_id`, `entity_id`, `entity_name`, `variant`, `trials`, `item_id`, `item_meta`, `item_name`,
`trials_with_drop`, `min_count`, `max_count`, `total_count`, `count_histogram`, `evidence_id`,
`signature`.

How observed:
- On each trial, the entity's `rand` is seeded with `DROP_SEED + entityId * 1000L + trial`, then
  killed via `attackEntityFrom(killer, health + 100)` (`EntitySkeleton` killer for `Creeper`
  `skeleton-kill`, fresh `EntityPlayerMP` otherwise). For `FallingSand`, `blockID` is initialized
  to `Block.sand.blockID` (12) because its no-arg world constructor defaults `blockID = 0`.
- All spawned `EntityItem` instances in `world.loadedEntityList` are summed per `(item_id, meta)`
  and summarized as `trials_with_drop`, `min_count`, `max_count`, `total_count`, and
  `count:frequency,...` histogram.

### 3. `entities/combat.tsv` (335 rows)

Measures actual attack damage against a fresh `EntityPlayerMP` across difficulties
(`easy = 1`, `normal = 2`, `hard = 3`) and all 6 armor configurations (`none`, full `leather`,
`chain`, `iron`, `gold`, `diamond`) over 10 consecutive hits without repairing armor between hits.

Columns:
`subject_id`, `entity_id`, `entity_name`, `variant`, `difficulty`, `armor_tier`, `attack_mode`,
`hit1_damage`, `hit2_damage`, `hit5_damage`, `hit10_damage`, `total_10hit_damage`, `armor_before`,
`armor_after_hit1`, `armor_after_hit10`, `armor_pieces_broken_after_10`, `evidence_id`,
`signature`.

How observed:
- Arena runs at night (`worldTime = 18000L` with `calculateInitialSkylight()` + lighting drain so
  `EntitySpider.attackEntity` never randomly aborts from daytime brightness `> 0.5F`).
- Non-combat entities emit a single `attack_mode = none` (or `not_applicable` for abstract `Mob`)
  row; attackers invoke their real Beta 1.7.3 damage path:
  - Melee mobs (`Monster`, `Spider`, `Giant`, `Zombie`, `PigZombie`, `Wolf` wild/tamed):
    `attackEntity(player, 1.0F)` with `attackTime = 0`.
  - `Creeper` (`default` and `powered`): ignited (`timeSinceIgnited = 29`, state = 1) at distance
    `1.5` (`x = 2.0, y = 65.0`) and triggered via `attackEntity(player, 1.5F)`.
  - `PrimedTnt`: spawned at `(2.0, 65.5, 0.5)` (`y + 0.5`, matching vanilla block-centered primed
    TNT height above the `y = 64` stone floor so rays are not floor-occluded) with `fuse = 0` and
    detonated via `onUpdate()`.
  - `Ghast`: spawns `EntityFireball(world, ghast, -1, 0, 0)` colliding into the player via
    `onUpdate()`.
  - `Skeleton` / `Arrow` / `Snowball`: spawns projectile (`EntityArrow` with `EntitySkeleton`
    owner, unowned `EntityArrow`, `EntitySnowball`) moving into the player via `onUpdate()`.
  - `Slime` (`size-1`/`size-2`/`size-4`): invokes `onCollideWithPlayer(player)`.
  - `Player`: fresh unarmed `EntityPlayerMP` calls `attackTargetEntityWithCurrentItem(player)`.
- Between hits for explosive attackers, the stone floor is rebuilt; `player.health` is reset to 20
  and invulnerability timers cleared while armor durability persists across the 10-hit sequence.

### 4. `entities/knockback.tsv` (84 rows)

Tests all 28 entity/variant combinations across 3 attacker/velocity scenarios: `cardinal_rest`
(attacker at `(-0.5, 65, 0.5)`, victim resting at `(0.5, 65, 0.5)`), `diagonal_rest` (attacker at
`(-0.5, 65, -0.5)`), and `cardinal_moving` (victim starts with `motionX = 0.5, motionY = 0.2`).

Columns:
`subject_id`, `entity_id`, `entity_name`, `variant`, `scenario`, `damaged`, `motion_x`,
`motion_y`, `motion_z`, `motion_x_bits`, `motion_y_bits`, `motion_z_bits`, `evidence_id`,
`signature`.

How observed:
- Invokes `victim.attackEntityFrom(attacker, 1)` and records the resulting boolean and exact
  post-knockback `motionX`/`motionY`/`motionZ` decimals plus 16-hex IEEE-754 bit patterns
  (`Double.doubleToLongBits`).

### 5. `entities/despawn.tsv` (28 rows)

Tests despawn distance, age, and Peaceful-difficulty behavior for every `EntityList` entry plus
variants (`Slime` `size-1`/`size-2`, `Wolf` `wild`/`tamed`, `Player`).

Columns:
`subject_id`, `entity_id`, `entity_name`, `variant`, `policy`, `near_16_age601`, `mid_40_age0`,
`mid_40_age601`, `mid_40_despawn_checks`, `far_129_age0`, `peaceful_tick`, `evidence_id`,
`signature`.

How observed:
- Places an anchor `EntityPlayerMP` at `(0.5, 65.0, 0.5)` and tests each living entity by invoking
  real `EntityLiving.despawnEntity()` at distance `16` (`entityAge = 601`, 200 checks), distance
  `40` (`entityAge = 0`, 200 checks), distance `40` (`entityAge = 601`, up to 10,000 checks until
  `isDead`, recording `mid_40_despawn_checks`), and distance `129` (`entityAge = 0`, 1 check).
- Tests `peaceful_tick` by setting `world.difficultySetting = 0` and calling `entity.onUpdate()`
  once.
- Non-living object entities emit their respective fixed lifecycle policy (`item_age_6000`,
  `projectile_despawn`, `persistent_object`, `abstract_uninstantiable`, or `player_session`).

### 6. `entities/spawn_conditions.tsv` (176 rows)

Evaluates real `EntityLiving.getCanSpawnHere()` over `SPAWN_TRIALS = 64` seeded calls per cell for
all 16 spawnable living entity/variant entries across an 11-condition environment matrix:
`grass_daylight_y65`, `grass_dark_y65`, `stone_dark_y65`, `stone_dim_y65` (torch at `dx = +7`,
block light 7), `stone_bright_y65` (torch at `dx = +1`, block light 13), `sand_daylight_y65`,
`netherrack_dark_y65`, `water_daylight_y65`, `stone_dark_y10_slimechunk`,
`stone_dark_y10_nonslime`, and `stone_dark_y65_peaceful`.

Columns:
`subject_id`, `entity_id`, `entity_name`, `variant`, `condition`, `sky_light`, `block_light`,
`combined_light`, `can_spawn_successes`, `trials`, `evidence_id`, `signature`.

How observed:
- Each chamber is built with radius `8` and roof clearance `12` blocks (`topY = y + 12`) so even
  `Giant` (`height = 10.8`) never collides with the ceiling.
- Slime chunks and non-slime chunks are discovered via the real Beta 1.7.3 chunk RNG method
  `Chunk.func_334_a(987234911L).nextInt(10) == 0`, with 3x3 chunk neighborhoods preloaded around
  each test chunk.

### 7. `entities/biome_spawns.tsv` (115 rows)

Enumerates every `(biome, EnumCreatureType, SpawnListEntry)` across all 13 `BiomeGenBase` singletons
(`Rainforest`, `Swampland`, `Seasonal Forest`, `Forest`, `Savanna`, `Shrubland`, `Taiga`, `Desert`,
`Plains`, `Ice Desert`, `Tundra`, `Hell`, `Sky`).

Columns:
`biome_name`, `creature_type`, `creature_cap`, `spawn_material`, `subject_id`, `entity_id`,
`entity_name`, `weight`, `max_pack_in_chunk`, `evidence_id`, `signature`.

How observed:
- Queries `biome.getSpawnableList(type)`, `type.getMaxNumberOfCreature()`,
  `type.getCreatureMaterial()`, and instantiates each entry's entity class in the live world to
  query `EntityList.getEntityID`, `EntityList.getEntityString`, and `getMaxSpawnedInChunk()`.

### 8. `items/attributes.tsv` (202 rows)

Covers every non-null `Item.itemsList` slot in Beta 1.7.3: all 96 block items (`1..96`; ID `0` is
null in `Item.itemsList`) plus all 106 non-block items (`256..359`, `2256`, `2257`).

Columns:
`subject_id`, `item_id`, `item_name`, `is_block_item`, `item_kind`, `max_stack_size`, `max_damage`,
`has_subtypes`, `container_item_id`, `get_damage_vs_entity`, `observed_attack_damage`,
`durability_cost_on_hit`, `smelt_result_id`, `smelt_result_meta`, `smelt_result_count`,
`fuel_burn_time`, `evidence_id`, `signature`.

How observed:
- Stack size, durability (`max_damage`), `has_subtypes`, and `container_item_id`: queried on each
  live `Item` instance.
- `get_damage_vs_entity`: queried via `item.getDamageVsEntity(pig)`.
- `observed_attack_damage` & `durability_cost_on_hit`: fresh `EntityPlayerMP` holds a 1-item stack
  and calls `attackTargetEntityWithCurrentItem(pig)` against a live `EntityPig` (`health = 200`),
  measuring actual health delta and stack damage delta.
- `smelt_result_*`: queried via `FurnaceRecipes.smelting().getSmeltingResult(itemId)`.
- `fuel_burn_time`: queried via `TileEntityFurnace.getItemBurnTime(new ItemStack(item, 1, 0))`.

### 9. `items/tool_mining.tsv` (1,260 rows)

Cross-product of 28 mining instruments (`hand` + all 5 tiers of sword/shovel/pickaxe/axe/hoe +
`shears` + `stick`) against 45 canonical blocks covering every breakable Beta 1.7.3 `Material`
and harvest-level tier (`28 * 45 = 1,260`).

Columns:
`subject_id`, `item_id`, `item_name`, `block_id`, `block_name`, `material_name`, `block_hardness`,
`str_vs_block`, `item_can_harvest`, `player_can_harvest`, `evidence_id`, `signature`.

How observed:
- `str_vs_block`: invokes `ItemStack.getStrVsBlock(block)` (or `1.0F` for `hand`).
- `item_can_harvest`: invokes `ItemStack.canHarvestBlock(block)`.
- `player_can_harvest`: equips the stack on a fresh `EntityPlayerMP` and invokes
  `player.canHarvestBlock(block)` (which accounts for `Material.getIsHarvestable()` as well as
  tool-specific `canHarvestBlock`).

### 10. `items/use_behavior.tsv` (203 rows)

Tests every one of the 202 existing items (`meta = 0`) plus a dedicated bonemeal row
(`351 item.dyePowder`, `meta = 15`, context `bonemeal_crops_meta15`) in a controlled world arena.

Columns:
`subject_id`, `item_id`, `item_name`, `probe_context`, `use_succeeded`, `consumed_count`,
`durability_delta`, `result_item_id`, `placed_block_id`, `placed_block_meta`, `heal_delta`,
`declared_heal_amount`, `spawned_entity`, `extra_effect`, `evidence_id`, `signature`.

How observed:
- Food (`air_food`), Bow (`air_bow`, with 1 arrow in slot 1), Snowball/Egg/FishingRod
  (`air_right_click`), Boat (`water_raycast`), and Buckets (`water_pickup` for empty bucket,
  `stone_raycast` for water/lava/milk buckets): invokes `stack.useItemRightClick(world, player)`
  with `player.health = 1`, `yaw = 0`, `pitch = 45` aimed at `(0, 64, 2)`.
- Saddle (`entity_pig`), Shears & Dye meta 0 (`entity_sheep`): invokes
  `player.useCurrentItemOnEntity(target)`.
- Hoes (`grass_top`), Seeds/Crops (`farmland_top`), Reeds (`dirt_near_water`), Paintings/Ladders/
  WallSigns/Buttons/Trapdoors (`stone_wall_side`), Minecarts (`rail_top`), Records (`jukebox_top`),
  Saplings/Flowers/TallGrass (`grass_top`), Cactus/DeadBush (`sand_top`), Mushrooms
  (`stone_dark_top`), Bonemeal (`bonemeal_crops_meta15`), and all other items (`stone_top`):
  invokes `stack.useItem(player, world, tx, ty, tz, side)` and observes block changes, spawned
  entities, stack consumption, durability delta (`afterDamage - initialMeta`), and extra state
  changes (`jukebox_meta_1`, `crops_meta_7`, `emptied_water_source`, `consumed_arrow_1`, etc.).

### 11. `items/crafting.tsv` (151 rows) & `items/crafting_summary.tsv` (145 rows)

Enumerates every recipe registered in live `CraftingManager.getInstance().getRecipeList()` and
verifies each one by populating a real `InventoryCrafting` 3x3 grid and calling
`CraftingManager.findMatchingRecipe(grid)`.

- `crafting.tsv` columns: `recipe_index`, `recipe_type`, `width`, `height`, `recipe_size`,
  `output_subject_id`, `output_item_id`, `output_meta`, `output_count`, `ingredients`,
  `matched_live`, `live_output`, `evidence_id`, `signature`.
- `crafting_summary.tsv` columns: `output_subject_id`, `output_item_id`, `output_meta`,
  `recipe_count`, `min_output_count`, `max_output_count`, `recipe_types`, `live_matched_count`,
  `evidence_id`, `signature`.

All 151 recipes match live (`matched_live = true` for 151/151 rows), collapsing into 145 unique
`(output_item_id, output_meta)` entries in `crafting_summary.tsv`.

### 12. `entities/manifest.tsv` (7 rows) & `items/manifest.tsv` (5 rows)

Columns:
`census_ref`, `table_evidence_id`, `row_count`, `columns`, `file_sha256`, `official_jar_sha256`,
`evidence_id`, `signature`.

## Statically-Read Fields & Special Handling

Most values in the census are observed by executing game ticks, attacks, raycasts, spawning checks,
and crafting lookups. The following fields are read directly from live constructed instances or
registry tables, or require documented probe accommodations:

1. **`EntityList` ID 48 (`Mob` -> `EntityLiving`):** `EntityLiving` is `abstract` in Beta 1.7.3
   and cannot be instantiated. `attributes.tsv`, `drops.tsv`, `combat.tsv`, `knockback.tsv`, and
   `despawn.tsv` record `instantiable = false` / `not_applicable` / `NA` rather than fabricating
   synthetic values.
2. **`EntityLiving.moveSpeed` (`base_move_speed`):** Read via reflection from the constructed live
   instance (after applying variant state, e.g. provoking `PigZombie` to `angry` raises
   `moveSpeed` from `0.5` to `0.95` via live `onUpdate()`). A single-value speed scalar cannot be
   unambiguously inverted from AI wander ticks without confounding pathfinding, friction, and
   jumping.
3. **`Entity.isImmuneToFire` (`immune_to_fire`):** Read from the live instance alongside the
   observed `daylight_fire_damage` tick probe, which together explain why `PigZombie` ignites in
   daylight (`ignited_in_daylight = true`) yet takes zero fire damage (`daylight_fire_damage = 0`,
   `burns_in_daylight = false`).
4. **`ItemFood.getHealAmount()` (`declared_heal_amount`):** Recorded alongside observed
   `heal_delta` in `items/use_behavior.tsv`. Because `EntityPlayer` clamps `health` at `20` and the
   probe starts at `health = 1`, `item.appleGold` (`322`) observes `heal_delta = 19` while its
   declared heal amount is `42`.
5. **`EntityPlayerMP` fall damage:** Server-side `EntityPlayerMP.updateFallState` is intentionally
   empty because vanilla Beta 1.7.3 receives client movement packets and calls
   `EntityPlayerMP.handleFalling(dy, onGround)`. The fall probe therefore integrates vanilla
   gravity and calls `handleFalling` directly.
6. **`FallingSand` (`21`) drop probe:** `EntityList.createEntityInWorld("FallingSand", world)`
   leaves `blockID = 0`; the drop probe sets `blockID = Block.sand.blockID` (12) so death/drop
   behavior is tested with a concrete block ID (it still drops nothing on `attackEntityFrom`).
7. **`PigZombie` (`angry`) variant setup:** Provoking a `PigZombie` via `attackEntityFrom` +
   `onUpdate()` triggers knockback; `applyVariant` restores the spawn coordinates and zeroes
   velocity afterward so `observeFall` and `observeKnockback` measure from a clean resting state.
8. **`Recipe` internal ingredient arrays (`ShapedRecipes` / `ShapelessRecipes`):** The ingredient
   definitions are read via reflection from the registered `IRecipe` instances solely to construct
   the live `InventoryCrafting` input grid and document `ingredients`; every recipe is then
   independently verified live via `CraftingManager.findMatchingRecipe(grid)`.
9. **Biome spawn tables (`biome_spawns.tsv`):** `BiomeGenBase` spawn lists and `EnumCreatureType`
   caps are read from the live initialized game singletons, with each listed entity class
   instantiated in the world to query `EntityList` IDs and `getMaxSpawnedInChunk()`.

## Notable Observed Beta 1.7.3 Behaviors

- **Armor scaling & degradation:** All 5 undamaged full armor sets start at `armor_before = 20`
  (80% damage reduction on hit 1: `(raw * 5) / 25`), and diverge on subsequent hits purely through
  per-tier durability decay (`leather` < `chain == gold` < `iron` < `diamond`).
- **Difficulty scaling scope:** `EntityPlayer.attackEntityFrom` scales damage by difficulty only
  for `EntityMob` (including `Creeper` explosions, whose `exploder` is an `EntityMob`) and
  mob-owned `EntityArrow`. `Slime`, `Wolf`, unowned `Arrow`, `PrimedTnt`, `Ghast` fireball, and
  `Player` are invariant across Easy/Normal/Hard.
- **Giant natural spawn impossibility:** Even with 12-block ceiling clearance (`Giant` height
  `10.8`), `EntityGiantZombie.getCanSpawnHere()` returns `0/64` across all conditions because
  `EntityMob` requires darkness while `EntityGiantZombie.getBlockPathWeight` requires brightness
  `> 0.5`.
- **Squid `getCanSpawnHere()`:** Inherits `EntityWaterMob.getCanSpawnHere()`, which checks only
  `checkIfAABBIsClear` (`64/64` in all 11 probe chambers); the water restriction in Beta 1.7.3 is
  enforced by `SpawnerAnimals` via `EnumCreatureType.waterCreature` (`spawn_material = water`).
- **Slime despawn on Peaceful:** Unlike `EntityMob` and `EntityGhast`, `EntitySlime` does **not**
  despawn on `difficulty = 0` (`peaceful_tick = false`), though `EntitySlime.getCanSpawnHere()`
  still checks `difficulty > 0`.
- **Mining quirks:** Both `Block.oreRedstone` (`73`) and `Block.obsidian` (`49`) are absent from
  `ItemPickaxe.blocksEffectiveAgainst`, so even `item.pickaxeDiamond` has `str_vs_block = 1.0`
  against them while `item_can_harvest = true`. `item.pickaxeGold` has `str_vs_block = 12.0` on
  ores/stone but harvest level `0` (cannot harvest iron, gold, diamond, lapis, or redstone ore).
- **Milk bucket (`335`):** In Beta 1.7.3, `Item.bucketMilk` is an `ItemBucket` with `isFull = -1`;
  right-clicking a block empties it into `item.bucket` (`325`) with `placed_block_id = 0`.
- **Zombie & Boat drops:** `Zombie` drops `item.feather` (`288`, `0..2`); `Boat` breaks into `3`
  `tile.wood` (`5`) + `2` `item.stick` (`280`).
- **Knockback IEEE-754 bits:** All living entities share `EntityLiving.knockBack` using
  `(double) 0.4F = 0.4000000059604645` (`3fd99999a0000000`) and capping `motionY` at `0.4F`.

## Known Scope Boundaries / Open Items

- **Item metadata subtypes beyond `meta = 0`:** `items/attributes.tsv` and `items/use_behavior.tsv`
  probe `meta = 0` for all 202 item IDs plus `bonemeal` (`351:15`); other subtype-specific uses
  (such as saplings `6:1`/`6:2`, wool colors `35:1..15`, dyes `351:1..14` on sheep, or charcoal
  `263:1` as fuel) are not separately enumerated as rows in `use_behavior.tsv` (though dye/wool
  crafting metadata recipes are fully enumerated in `crafting.tsv`).
- **Non-combat contextual item actions:** Bucket lava pickup (`bucketEmpty` on `lavaStill`),
  cow milking (`bucketEmpty` on `EntityCow`), wolf taming (`bone` on `EntityWolf`), and cake
  block right-click eating (block-activation rather than item-use) are not separate rows in
  `use_behavior.tsv`.
- **Tool/armor durability against non-default targets:** `items/tool_mining.tsv` covers 28 tools
  across 45 canonical blocks representing every `Material` and harvest tier rather than all
  `202 x 96` pairs, and `entities/combat.tsv` covers full matching armor sets rather than mixed
  partial armor combinations.
- **Uninstantiable / projectile-only entities:** `EntityList` does not register `EntityEgg` or
  `EntityFish` as named IDs (they appear in `use_behavior.tsv` `spawned_entity` when thrown/cast),
  and `EntityFireball` is observed via `Ghast` combat rather than as a standalone `EntityList` ID.
