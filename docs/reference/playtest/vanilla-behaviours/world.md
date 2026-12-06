---
title: "Vanilla behaviours: World"
description: Dimensions, portals and the terrain a seed generates.
status: draft
since: 2.0
order: 7
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# World

Dimensions, portals and the terrain a seed generates. This family has 7 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.DUAL_DIMENSION_SESSION)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.WORLD))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Overworld and Nether at once](#overworld-and-nether-at-once) | One server hosts a player in the Overworld and another in the Nether at the same time. | `DUAL_DIMENSION_SESSION` |
| [Bed explodes in the Nether](#bed-explodes-in-the-nether) | Using a bed in the Nether makes it explode instead of letting the player sleep. | `NETHER_BED_EXPLOSION` |
| [Portal activation](#portal-activation) | Lighting a valid obsidian frame fills it with portal blocks. | `PORTAL_ACTIVATION` |
| [Portal travel scale](#portal-travel-scale) | Portal travel to the Nether divides the player's position by 8. | `PORTAL_COORDINATE_SCALE` |
| [Portal exit creation](#portal-exit-creation) | Portal travel builds a new portal when no portal is near the destination. | `PORTAL_EXIT_CREATION` |
| [Nether login](#nether-login) | A player saved in the Nether logs in there and gets Nether terrain. | `NETHER_LOGIN` |
| [Fixed seed terrain](#fixed-seed-terrain) | A fixed seed generates the same terrain as the official game. | `FIXED_SEED_TERRAIN` |

## Overworld and Nether at once

One server hosts a player in the Overworld and another in the Nether at the same time.

`Behaviors.DUAL_DIMENSION_SESSION`, id `dual-dimension-session`

**The scene.** One server hosts two players at the same time: one saved in the Overworld and one saved in the Nether. Both load chunk (0,0).

**What must match the official game:**

- Each player receives the right dimension at login.
- The Overworld chunk has skylight and the Nether chunk has none.
- The Nether terrain matches the official Nether chunk, leaving out fluids, mushrooms and fire.

**Not checked:**

- Fluids, mushrooms and fire in the Nether chunk.

**Mods that can break it:** A mod that changes dimension handling, login, Nether generation or skylight.

## Bed explodes in the Nether

Using a bed in the Nether makes it explode instead of letting the player sleep.

`Behaviors.NETHER_BED_EXPLOSION`, id `nether-bed-explosion`

**The scene.** The player starts in the Nether on netherrack, holding a bed. The player places the bed and then uses it with an empty hand.

**What must match the official game:**

- The bed places as both halves, foot and head.
- Using it makes a flaming explosion of strength 5.
- The player does not go to sleep.
- The bed is gone, also after a reload.

**Not checked:**

- Sleeping in the Overworld.
- TNT blast rays and fire that stays.
- Player death.

**Mods that can break it:** A mod that changes beds, sleeping rules per dimension or explosions.

## Portal activation

Lighting a valid obsidian frame fills it with portal blocks.

`Behaviors.PORTAL_ACTIVATION`, id `portal-activation`

**The scene.** The player builds a stone column and a 4x5 obsidian frame of 14 blocks with 6 air cells inside. The player uses flint and steel on the inside of the frame. The player then logs in again.

**What must match the official game:**

- The 6 inside cells become portal blocks.
- The 14 obsidian blocks stay.
- Frame and portal stay after a save and a fresh login.
- The player stays in the Overworld.

**Not checked:**

- Travel through the portal.
- Other world changes nearby.

**Mods that can break it:** A mod that changes portal frames, portal blocks, flint and steel or fire placement.

## Portal travel scale

Portal travel to the Nether divides the player's position by 8.

`Behaviors.PORTAL_COORDINATE_SCALE`, id `portal-coordinate-scale`

**The scene.** The player builds and lights an obsidian portal and stands in it for 120 ticks. In one scene the portal is near spawn, and the player later walks back in to return. In another the portal is at chunk (20,20), hundreds of blocks from spawn.

**What must match the official game:**

- The player moves to the Nether after standing in the portal.
- From the far portal, the Nether position lands within 128 blocks of the Overworld position divided by 8, and more than 128 blocks from the Overworld position.
- The Nether side has a portal of 6 portal blocks in 14 obsidian, and no skylight.
- Walking back in returns the player to the Overworld next to a valid portal.

**Not checked:**

- Exact portal block coordinates.
- Whether the return trip reuses the first portal or builds a new one.

**Mods that can break it:** A mod that changes portal travel, dimension coordinates or Nether portal placement.

## Portal exit creation

Portal travel builds a new portal when no portal is near the destination.

`Behaviors.PORTAL_EXIT_CREATION`, id `portal-exit-creation`

**The scene.** The player lights an obsidian portal in the Overworld and goes to the Nether. After 220 ticks away from the portal, the player logs in again 32 blocks east, so the matching Overworld spot is outside the 128-block search window of the first portal. The player builds and lights a second frame there and goes back.

**What must match the official game:**

- The return trip creates a new Overworld portal: 6 portal blocks in 14 obsidian.
- The new portal is not the first portal.
- The new portal stays after a save.

**Not checked:**

- How the game searches for an existing portal.
- Linking two existing portals.

**Mods that can break it:** A mod that changes portal travel, the portal search or portal frame generation.

## Nether login

A player saved in the Nether logs in there and gets Nether terrain.

`Behaviors.NETHER_LOGIN`, id `nether-login`

**The scene.** Before the first login, the player is saved in the Nether (dimension -1) with an empty inventory. The server has the Nether on. The player logs in.

**What must match the official game:**

- The server accepts the login in the Nether.
- The first chunk has the exact netherrack and bedrock counts and terrain shape.
- The player is saved back in the Nether.

**Not checked:**

- Lava and mushrooms, which change before the chunk is read.

**Mods that can break it:** A mod that changes Nether generation, login, or how the player's dimension is saved.

## Fixed seed terrain

A fixed seed generates the same terrain as the official game.

`Behaviors.FIXED_SEED_TERRAIN`, id `fixed-seed-terrain`

**The scene.** Fresh worlds are generated with seed 17320110707 and the player loads chunk (0,0). Other scenes load the 3x3 chunks around the origin after a settle period and a restart, check the saved region files, and repeat over three seeds and four neighboring chunks.

**What must match the official game:**

- Chunk (0,0) has the same number of non-air blocks and the same top block (height, ID, metadata) in every column.
- The 3x3 region keeps the same solid block count, top blocks and solid cells along chunk borders.
- The world saves to valid region files and its geology is the same after a restart, with caves and ore veins.
- Blocks that ticks do not change match for three seeds and four chunks.

**Not checked:**

- Lighting, biome names, entities and structures.
- Buried gravel and ore order, which can swap.
- Plants, fluids, snow and ice that ticks change.
- Other seeds and distant chunks.

**Mods that can break it:** A mod that changes world generation, ores, caves or chunk saving, even for vanilla blocks.
