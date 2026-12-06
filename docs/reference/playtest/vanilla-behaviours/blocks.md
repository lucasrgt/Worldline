---
title: "Vanilla behaviours: Blocks"
description: Placing, breaking and saving blocks, and walking into them.
status: draft
since: 2.0
order: 4
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# Blocks

Placing, breaking and saving blocks, and walking into them. This family has 9 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.SIGN_TEXT_PERSISTENCE)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.BLOCKS))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Sign text persistence](#sign-text-persistence) | Text written on standing and wall signs survives a save and a fresh login. | `SIGN_TEXT_PERSISTENCE` |
| [Block placement persistence](#block-placement-persistence) | A block placed from the player's hand keeps its exact ID and metadata after a save and fresh login. | `BLOCK_PLACEMENT_PERSISTENCE` |
| [Block lifecycle](#block-lifecycle) | A block is placed, survives a reload, breaks with a tool, and drops exactly what the official game drops. | `BLOCK_LIFECYCLE_CONFORMANCE` |
| [Block state domains](#block-state-domains) | Every metadata state a block reaches through normal play is produced and survives a fresh login. | `BLOCK_STATE_DOMAIN_CONFORMANCE` |
| [Block collision shapes](#block-collision-shapes) | Player movement into stone, slabs, stairs, fences and torches is stopped or allowed as in the official game. | `BLOCK_COLLISION_CONFORMANCE` |
| [Fence collision](#fence-collision) | The server pushes a player back when they walk into placed fences, but accepts the same walk through air. | `FENCE_COLLISION` |
| [Fragile block break](#fragile-block-break) | Broken glass drops nothing, broken ice leaves water, and ice beside a torch melts. | `FRAGILE_BLOCK_BREAK` |
| [Falling sand and gravel](#falling-sand-and-gravel) | Sand and gravel fall as entities when their support is removed and land one block lower. | `GRAVITY_BLOCK_FALL` |
| [3D inventory block rendering](#3d-inventory-block-rendering) | The official client draws each block's 3D inventory icon with the exact textured pixels. | `NATIVE_3D_INVENTORY_RENDER` |

## Sign text persistence

Text written on standing and wall signs survives a save and a fresh login.

`Behaviors.SIGN_TEXT_PERSISTENCE`, id `sign-text-persistence`

**The scene.** A raised stone column. The player places a sign on top as a standing sign and a second sign on the column's east face as a wall sign, then writes four lines on each. The server saves and a new login reads both signs back.

**What must match the official game:**

- The standing sign block and its facing metadata (63:4).
- The wall sign block and its facing metadata (68:5).
- The four text lines on each sign after a fresh login.

**Mods that can break it:** A mod that changes sign placement, how sign text is sent, or how sign text is saved.

## Block placement persistence

A block placed from the player's hand keeps its exact ID and metadata after a save and fresh login.

`Behaviors.BLOCK_PLACEMENT_PERSISTENCE`, id `block-placement-persistence`

**The scene.** A raised stone column. The player places one held block on top: dirt, grass, stone, cobblestone, oak planks, sand, gravel, an oak, spruce or birch log, a stone, wood, cobblestone or sandstone slab, or a double slab. The server saves and a new login reads the cell back.

**What must match the official game:**

- The block ID and metadata the server writes for the held item (for example dirt 3:0, birch log 17:2, sandstone slab 44:1).
- Slab item damage values map to the matching slab metadata.
- The same cell after a fresh login.

**Not checked:**

- Sand and gravel falling.
- Flint drops from gravel.
- Crafting the slab items.

**Mods that can break it:** A mod that changes what block or metadata a vanilla item places, or how placed blocks are saved.

## Block lifecycle

A block is placed, survives a reload, breaks with a tool, and drops exactly what the official game drops.

`Behaviors.BLOCK_LIFECYCLE_CONFORMANCE`, id `block-lifecycle-conformance`

**The scene.** Each block gets its own fresh world with a raised stone area. The player places the block, the server saves and the player logs in again, then the player breaks it with a tool and the drops are collected. A second save and fresh login confirm the cell stays empty. Blocks include common solids, ores, storage blocks, obsidian, rails, pressure plates, workstations, an empty chest, grass, cobweb, bookshelf and cake.

**What must match the official game:**

- The placed block ID and metadata, including dispenser and furnace facing.
- The block after a save and fresh login.
- Breaking turns the cell to air and it stays air after a second fresh login.
- The exact drops, such as dirt from grass, string from cobweb broken with a sword, and nothing from bookshelf or cake.
- The tool's state after the break.

**Not checked:**

- Random drops.
- A loaded chest spilling its contents.
- Breaking with the wrong tool.
- Break time or hardness.

**Mods that can break it:** A mod that changes block drops, placement metadata, tool harvesting, or how blocks save and load.

## Block state domains

Every metadata state a block reaches through normal play is produced and survives a fresh login.

`Behaviors.BLOCK_STATE_DOMAIN_CONFORMANCE`, id `block-state-domain-conformance`

**The scene.** Each block family gets a fresh world. For directional blocks the player faces yaw 0, 90, 180 and -90 and places one block each way: dispenser, wood stairs, cobblestone stairs, chest, furnace, pumpkin and jack-o'-lantern. For wooden doors the player places four doors in four directions, then opens each with an empty hand. The server saves and the player logs in again.

**What must match the official game:**

- The metadata each facing produces for each block.
- The chest stays at metadata 0 in every direction.
- Wooden doors reach every metadata value 0 to 15 across lower and upper halves, closed and open.
- The full grid of states after a fresh login.

**Not checked:**

- Container contents, double chests and lit furnaces.
- Iron doors and doors opened by redstone.
- Breaking, collision, sound and rendering.

**Mods that can break it:** A mod that changes how directional blocks or doors choose their metadata, or how that metadata is saved.

## Block collision shapes

Player movement into stone, slabs, stairs, fences and torches is stopped or allowed as in the official game.

`Behaviors.BLOCK_COLLISION_CONFORMANCE`, id `block-collision-conformance`

**The scene.** Each block gets a fresh world. The player first walks a set of fixed paths through air, then the block is placed and the player walks the same paths again. The blocks are stone, a stone slab, wooden stairs with metadata 2, an adjacent fence and a standing torch. Each walk returns to the same start, and the server saves and the player logs in again.

**What must match the official game:**

- How the server accepts or corrects each walk through air.
- How far the player gets against each block: full cube, half step, stair step, raised fence, and no collision for the torch.
- The placed blocks after a fresh login.

**Not checked:**

- Shapes that change with neighboring blocks.
- Mob pathfinding.
- Which block the client targets with the cursor.
- Rendering.

**Mods that can break it:** A mod that changes block collision boxes or how the server checks player movement against blocks.

## Fence collision

The server pushes a player back when they walk into placed fences, but accepts the same walk through air.

`Behaviors.FENCE_COLLISION`, id `fence-collision`

**The scene.** A raised stone column. The player walks one block in +Z through air. Then two fences are placed side by side on that path and the player tries the same step again. The server saves and a new login reads the fences.

**What must match the official game:**

- The walk through air is accepted with the full block of movement.
- The walk into the fences is corrected back to the start.
- Both fence blocks (85:0) after a fresh login.

**Not checked:**

- Jumping over fences.
- Fence crafting.

**Mods that can break it:** A mod that changes the fence collision box or how the server corrects player movement.

## Fragile block break

Broken glass drops nothing, broken ice leaves water, and ice beside a torch melts.

`Behaviors.FRAGILE_BLOCK_BREAK`, id `fragile-block-break`

**The scene.** A raised stone column with side pads. The player places ice on the west pad and breaks it, then places glass on a north riser and breaks it. A second ice block goes on top of the column beside a floor torch and melts from random ticks.

**What must match the official game:**

- Broken glass becomes air with no item drop.
- Broken ice becomes still water (9:0).
- Ice beside the torch becomes still water.
- The results after a save and fresh login.

**Not checked:**

- The exact time the ice takes to melt.

**Mods that can break it:** A mod that changes glass or ice drops, what ice leaves behind when broken, or how light melts ice.

## Falling sand and gravel

Sand and gravel fall as entities when their support is removed and land one block lower.

`Behaviors.GRAVITY_BLOCK_FALL`, id `gravity-block-fall`

**The scene.** Two stone blocks stand side by side, one with sand on top and one with gravel on top. The player breaks each stone. The sand and gravel fall and settle in the cells below. The server saves and a new login reads the result.

**What must match the official game:**

- The support cell becomes air first.
- A falling sand entity and a falling gravel entity appear.
- Sand and gravel land in the lower cells and the upper cells become air.
- The settled blocks after a fresh login.

**Mods that can break it:** A mod that changes falling block physics, the falling block entities, or block updates when a support is removed.

## 3D inventory block rendering

The official client draws each block's 3D inventory icon with the exact textured pixels.

`Behaviors.NATIVE_3D_INVENTORY_RENDER`, id `native-3d-inventory-render`

**The scene.** The official client's terrain texture is loaded and each of the 63 blocks that use a 3D inventory icon is drawn in its default state (metadata 0). The drawing runs in four separate fresh processes and every result must be identical.

**What must match the official game:**

- Which 3D render type each block uses.
- The textured RGBA image of each block's icon.
- That each block draws real geometry.

**Not checked:**

- Blocks drawn in the world.
- The 33 blocks drawn with special or flat item icons.
- Metadata other than 0.

**Mods that can break it:** A mod that changes block render types, block shapes, or the terrain texture used for inventory icons.
