---
title: "Vanilla behaviours: Nature"
description: Fire, water and lava, plants and crops, farmland, leaves, grass and light.
status: draft
since: 2.0
order: 6
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# Nature

Fire, water and lava, plants and crops, farmland, leaves, grass and light. This family has 14 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.FIRE_IGNITION)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.NATURE))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Fire ignition](#fire-ignition) | Flint and steel places fire in the air above the block it is used on. | `FIRE_IGNITION` |
| [Fire propagation](#fire-propagation) | Fire keeps burning on netherrack and burns away a wool block next to it. | `FIRE_PROPAGATION` |
| [Fluid flow](#fluid-flow) | Water and lava flow into an opened neighboring cell with the official flow metadata. | `FLUID_FLOW` |
| [Water and lava solidification](#water-and-lava-solidification) | Water turns still lava into obsidian and flowing lava into cobblestone. | `WATER_LAVA_SOLIDIFICATION` |
| [Farmland state](#farmland-state) | A hoe turns dirt into farmland, and jumping on it turns it back to dirt. | `FARMLAND_STATE` |
| [Plant growth](#plant-growth) | Wheat, saplings, cactus and sugar cane grow under valid conditions. | `PLANT_GROWTH` |
| [Crop planting](#crop-planting) | Seeds used on hydrated farmland plant a wheat crop. | `CROP_PLANTING` |
| [Crop harvest](#crop-harvest) | Breaking mature wheat, sugar cane and cactus drops wheat, sugar cane and cactus items. | `CROP_HARVEST` |
| [Leaf decay](#leaf-decay) | Leaves decay to air once no log supports them within 4 blocks. | `LEAF_DECAY` |
| [Grass spread](#grass-spread) | Lit dirt next to grass turns into grass, while covered dirt stays dirt. | `GRASS_SPREAD` |
| [Light opacity](#light-opacity) | Glass, ice and leaves each let through a different amount of skylight. | `LIGHT_OPACITY` |
| [Light melting](#light-melting) | Torch light melts ice into water and a snow layer into air. | `LIGHT_MELTING` |
| [Light propagation](#light-propagation) | Placing glowstone updates the saved block light around it. | `LIGHT_PROPAGATION` |
| [Fixed-seed lighting](#fixed-seed-lighting) | A fresh world from a fixed seed has the exact block light and sky light in chunk (0, 0). | `FIXED_SEED_LIGHTING` |

## Fire ignition

Flint and steel places fire in the air above the block it is used on.

`Behaviors.FIRE_IGNITION`, id `fire-ignition`

**The scene.** The player uses flint and steel on top of a raised stone column. In a second scene the player uses it on netherrack and the world runs for 40 ticks. Each scene saves and a new login reads the cell.

**What must match the official game:**

- Fire (51) appears in the air cell above.
- On stone the fire may stay or go out, and the stone stays.
- On netherrack the fire keeps burning through the wait and a fresh login.

**Not checked:**

- The fire's age metadata.

**Mods that can break it:** A mod that changes flint and steel, fire placement, or which blocks keep fire burning.

## Fire propagation

Fire keeps burning on netherrack and burns away a wool block next to it.

`Behaviors.FIRE_PROPAGATION`, id `fire-propagation`

**The scene.** Netherrack sits on a raised stone column with a wool block in a neighboring cell. The player lights the netherrack with flint and steel and the world runs for up to 8000 ticks. A new login reads the cells.

**What must match the official game:**

- The netherrack fire stays lit.
- The wool cell becomes air or fire.
- Both results after a fresh login.

**Not checked:**

- How long the wool takes to burn.

**Mods that can break it:** A mod that changes fire spread, block flammability, or fire on netherrack.

## Fluid flow

Water and lava flow into an opened neighboring cell with the official flow metadata.

`Behaviors.FLUID_FLOW`, id `fluid-flow`

**The scene.** Two raised stone trenches hold still water and still lava behind dirt gates, and the player breaks each gate. In a second scene the fixed-seed world has still water above dirt, and the player breaks the dirt. Each scene saves and a new login reads the fluids.

**What must match the official game:**

- Water flows sideways as 9:1 and lava as 11:2 while both sources stay still.
- Water flows down into the opened cell as 9:8.
- Exactly one cell changes in the downward scene.
- The fluids after a fresh login.

**Mods that can break it:** A mod that changes fluid flow, flow metadata, or fluid update timing.

## Water and lava solidification

Water turns still lava into obsidian and flowing lava into cobblestone.

`Behaviors.WATER_LAVA_SOLIDIFICATION`, id `water-lava-solidification`

**The scene.** Two raised basins each get a lava source from a bucket, then water from a bucket beside it. Two raised trenches each release lava from behind a dirt gate, then the player places still water next to the flowing lava. The server saves and a new login reads the cells.

**What must match the official game:**

- Each still lava source becomes obsidian (49:0).
- Each flowing lava cell becomes cobblestone (4:0) while the lava sources stay.
- The water cells stay.
- The results after a fresh login.

**Mods that can break it:** A mod that changes how water and lava react, or bucket placement of fluids.

## Farmland state

A hoe turns dirt into farmland, and jumping on it turns it back to dirt.

`Behaviors.FARMLAND_STATE`, id `farmland-state`

**The scene.** A dirt cell sits on a raised stone support. The player tills it with a wooden hoe, then jumps and lands on it until it turns back to dirt. The server saves and a new login reads the cell.

**What must match the official game:**

- Dirt (3) becomes farmland (60:0).
- Trampling turns the farmland back to dirt (3).
- The dirt after a fresh login.

**Not checked:**

- Farmland hydration from nearby water.

**Mods that can break it:** A mod that changes hoe use, farmland trampling, or farmland block behaviour.

## Plant growth

Wheat, saplings, cactus and sugar cane grow under valid conditions.

`Behaviors.PLANT_GROWTH`, id `plant-growth`

**The scene.** A raised dirt plot is hoed and sown with wheat, and bone meal is used on it. Cactus is placed on isolated sand and sugar cane on grass beside still water, then random ticks run. Oak, spruce and birch saplings on dirt pads get bone meal.

**What must match the official game:**

- Bone meal takes wheat from 59:0 to 59:7.
- Cactus and sugar cane reach a height of at least 2.
- Each sapling becomes a log of its own wood type (17:0, 17:1, 17:2).
- The grown plants after a fresh login.

**Not checked:**

- Exact growth time and extra height.
- Exact tree shape.
- Harvesting, and bone meal on cactus or sugar cane.

**Mods that can break it:** A mod that changes plant growth, bone meal, random ticks, or tree generation.

## Crop planting

Seeds used on hydrated farmland plant a wheat crop.

`Behaviors.CROP_PLANTING`, id `crop-planting`

**The scene.** The player uses seeds on hydrated farmland and a wheat crop is planted in the cell above.

**What must match the official game:**

- Seeds are accepted on hydrated farmland.
- A new wheat crop appears in the cell above.

**Mods that can break it:** A mod that changes seed use, wheat placement, or farmland rules.

## Crop harvest

Breaking mature wheat, sugar cane and cactus drops wheat, sugar cane and cactus items.

`Behaviors.CROP_HARVEST`, id `crop-harvest`

**The scene.** A raised stone column holds three plants. Dirt is tilled with a wooden hoe, seeds plant wheat, and bone meal makes it mature. Sugar cane is planted on dirt beside still water, and cactus on sand. The player breaks each plant.

**What must match the official game:**

- Mature wheat (59:7) becomes air and drops one wheat item.
- Sugar cane becomes air and drops one sugar cane item.
- Cactus becomes air and drops one cactus item, and the sand stays.
- The player's health stays at 20.

**Not checked:**

- Wheat growing on its own from random ticks.
- Seed drops from wheat.

**Mods that can break it:** A mod that changes crop drops or how plants break.

## Leaf decay

Leaves decay to air once no log supports them within 4 blocks.

`Behaviors.LEAF_DECAY`, id `leaf-decay`

**The scene.** Oak, spruce and birch logs each get leaves placed next to them, then the player breaks the logs and random ticks run. In a second scene an oak log has one connected chain of 4 leaves and another of 5.

**What must match the official game:**

- All three leaf blocks become air after their logs are gone.
- A leaf 4 blocks from the log along a connected chain survives.
- A leaf 5 blocks away decays to air.
- The results after a fresh login.

**Not checked:**

- Differences between species.
- Sapling drop rates and shear drops.

**Mods that can break it:** A mod that changes leaf decay, leaf support distance, or random ticks.

## Grass spread

Lit dirt next to grass turns into grass, while covered dirt stays dirt.

`Behaviors.GRASS_SPREAD`, id `grass-spread`

**The scene.** A raised stone pad holds a ring of 8 grass blocks, four open dirt cells and one dirt cell covered by stone. Random ticks run. The server saves and a new login reads the pad.

**What must match the official game:**

- At least one lit dirt cell becomes grass.
- The covered dirt cell stays dirt.
- The result after a fresh login.

**Not checked:**

- How long the spread takes and which lit cell turns first.
- Farmland and hoe use.

**Mods that can break it:** A mod that changes grass spread, light checks, or random ticks.

## Light opacity

Glass, ice and leaves each let through a different amount of skylight.

`Behaviors.LIGHT_OPACITY`, id `light-opacity`

**The scene.** A raised stone column with side pads. The player places glass on the west pad, ice on the east pad, and oak leaves on an oak log on the north face. After a save and fresh login, the sky light and block light at each cell are read.

**What must match the official game:**

- Sky light 15 in the glass cell.
- Sky light 12 in the ice cell.
- Sky light 14 in the leaves cell.
- Block light 0 in all three cells.

**Mods that can break it:** A mod that changes block light opacity or the sky light calculation.

## Light melting

Torch light melts ice into water and a snow layer into air.

`Behaviors.LIGHT_MELTING`, id `light-melting`

**The scene.** On a raised stone column, ice is placed on top and a snow layer on a wall to the west. A floor torch goes on a wall to the east so its light reaches both. Random ticks run.

**What must match the official game:**

- Ice (79:0) becomes still water (9:0).
- The snow layer (78:0) becomes air.
- Both results after a fresh login.

**Not checked:**

- The exact melt time.

**Mods that can break it:** A mod that changes torch light, ice or snow melting, or random ticks.

## Light propagation

Placing glowstone updates the saved block light around it.

`Behaviors.LIGHT_PROPAGATION`, id `light-propagation`

**The scene.** In a fixed-seed world, the player places a glowstone block and the world runs for 40 ticks. The server saves and a new login reads the chunk's light data, which is compared with the light before the placement.

**What must match the official game:**

- Every block light value that changed around the glowstone.
- Sky light does not change.

**Not checked:**

- Light removal when a source is broken.
- Other light sources.
- Light across chunk borders.
- Rendering.

**Mods that can break it:** A mod that changes light emission, light spreading, or how light is saved.

## Fixed-seed lighting

A fresh world from a fixed seed has the exact block light and sky light in chunk (0, 0).

`Behaviors.FIXED_SEED_LIGHTING`, id `fixed-seed-lighting`

**The scene.** The server generates a fresh world from a fixed seed and the player logs in at chunk (0, 0) without changing any block. The block light and sky light of that chunk are read.

**What must match the official game:**

- Every block light value in the chunk.
- Every sky light value in the chunk.
- How many cells have each light level from 0 to 15.

**Not checked:**

- Light updates after blocks change.
- Light across chunk borders.
- Day and night brightness and rendering.
- Other seeds and dimensions.

**Mods that can break it:** A mod that changes terrain generation, light emission, or initial light calculation.
