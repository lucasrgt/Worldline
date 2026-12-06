---
title: "Vanilla behaviours: Items and tools"
description: Using items: tools and weapons, buckets, vehicles, projectiles, crafting and smelting.
status: draft
since: 2.0
order: 3
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# Items and tools

Using items: tools and weapons, buckets, vehicles, projectiles, crafting and smelting. This family has 22 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.BOW_MOB_HIT)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.ITEMS))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Bow hits on mobs](#bow-hits-on-mobs) | Arrows fired from a bow hurt a pig and a zombie. | `BOW_MOB_HIT` |
| [Pig drops porkchop](#pig-drops-porkchop) | Killing a pig drops raw porkchop that two players both see. | `PIG_PORK_DROP` |
| [Painting placement](#painting-placement) | A painting placed on a wall appears the same way to two players. | `PAINTING_SPAWN` |
| [Painting facing](#painting-facing) | Paintings on opposite wall faces get opposite facings, seen the same by two players. | `PAINTING_ORIENTATION` |
| [Jukebox plays a record](#jukebox-plays-a-record) | Putting a record in a jukebox starts it playing and keeps the record inside. | `JUKEBOX_RECORD_PLAY` |
| [Jukebox ejects record](#jukebox-ejects-record) | Breaking a playing jukebox drops the record inside as an item. | `JUKEBOX_EJECT` |
| [Shears harvest](#shears-harvest) | Shears collect leaves as a block and take wool from a sheep without hurting it. | `SHEARS_HARVEST` |
| [Sword damage](#sword-damage) | Wood, iron and diamond swords kill a pig in their official number of hits. | `SWORD_DAMAGE` |
| [Milk bucket](#milk-bucket) | Using an empty bucket on a cow fills it with milk, and drinking empties it again. | `MILK_BUCKET_CYCLE` |
| [Water and lava buckets](#water-and-lava-buckets) | Buckets place and pick up water and lava sources, swapping between full and empty buckets. | `BUCKET_FLUID_CYCLE` |
| [Tool block breaking](#tool-block-breaking) | Breaking blocks with the right tool leaves air, drops the right item and wears the tool. | `TOOL_BLOCK_BREAK` |
| [Vehicle placement](#vehicle-placement) | Boat and minecart items create vehicles that two players see the same way. | `VEHICLE_SPAWN` |
| [Projectile launch](#projectile-launch) | Bows, snowballs, eggs and fishing rods each create their own projectile type. | `PROJECTILE_SPAWN` |
| [Fishing catch](#fishing-catch) | Casting into water and reeling in at a bite yields a raw fish. | `FISHING_CATCH` |
| [Sheep dye color](#sheep-dye-color) | A dyed sheep gives wool in the dye's color when sheared. | `SHEEP_DYE_COLOR` |
| [Empty map use](#empty-map-use) | Using an empty map in the air leaves it as the same empty map. | `EMPTY_MAP_RETENTION` |
| [Mob death drops](#mob-death-drops) | Killing each mob type drops its official item. | `MOB_DEATH_DROPS` |
| [Vehicle break drops](#vehicle-break-drops) | Breaking boats and minecarts drops their official wreckage items. | `VEHICLE_BREAK_DROPS` |
| [Crafting recipes](#crafting-recipes) | Official recipes turn their ingredients into the official result, in the 2x2 grid and at a workbench. | `CRAFTING_RECIPES` |
| [Furnace recipes](#furnace-recipes) | Each furnace input smelts into its official output. | `FURNACE_RECIPES` |
| [Furnace fuel burn](#furnace-fuel-burn) | Coal, planks and a lava bucket each burn for their own official time in a furnace. | `FURNACE_FUEL_BURN` |
| [Double chest window](#double-chest-window) | Two adjacent chests open as one Large chest window with the combined slots. | `DOUBLE_CHEST_WINDOW` |

## Bow hits on mobs

Arrows fired from a bow hurt a pig and a zombie.

`Behaviors.BOW_MOB_HIT`, id `bow-mob-hit`

**The scene.** A raised 7x7 grass pad inside a fence pen holds a pig spawner. The player aims a bow with arrows at a pig and shoots. The spawner is then set to zombies at time 14000 and the player shoots a zombie.

**What must match the official game:**

- Firing creates an arrow owned by the player.
- The arrow hurts the pig.
- The arrow hurts the zombie.

**Not checked:**

- Picking up a landed arrow.
- Arrows fired by skeletons.
- What another player sees of the arrow.

**Mods that can break it:** A mod that changes bows, arrow flight, or arrow damage to mobs.

## Pig drops porkchop

Killing a pig drops raw porkchop that two players both see.

`Behaviors.PIG_PORK_DROP`, id `pig-pork-drop`

**The scene.** A raised 7x7 grass platform holds a default pig spawner, with two players present. Once the pig has moved, one player attacks it until it dies. Kills are retried because a pig can drop nothing.

**What must match the official game:**

- Both players see the same pig.
- Both see the pig die and be removed.
- At least one raw porkchop item drops and both players see it.

**Not checked:**

- How many porkchops drop.

**Mods that can break it:** A mod that changes pig drops, mob death, or how dropped items are shown to players.

## Painting placement

A painting placed on a wall appears the same way to two players.

`Behaviors.PAINTING_SPAWN`, id `painting-spawn`

**The scene.** The player uses a painting on the west face of a raised stone wall: 2x2 in one scene, and 4x2, 4x3 and 4x4 walls in another. A second player watches.

**What must match the official game:**

- Both players see the same painting at the same position.
- The painting faces the same direction for both players.
- The 4x2, 4x3 and 4x4 walls each take a painting.

**Not checked:**

- Which artwork is picked (the title is random).
- Paintings on other wall faces.

**Mods that can break it:** A mod that changes painting placement, painting sizes, or how paintings are shown to players.

## Painting facing

Paintings on opposite wall faces get opposite facings, seen the same by two players.

`Behaviors.PAINTING_ORIENTATION`, id `painting-orientation`

**The scene.** Two raised 2x2 stone walls stand offset from each other. The player places one painting on the west face of the first wall and one on the east face of the second, while a second player watches.

**What must match the official game:**

- Both players see both paintings at the same positions.
- The west-face painting has direction 1 and the east-face painting direction 3.

**Not checked:**

- Which artwork is picked (the title is random).

**Mods that can break it:** A mod that changes painting placement or painting facing.

## Jukebox plays a record

Putting a record in a jukebox starts it playing and keeps the record inside.

`Behaviors.JUKEBOX_RECORD_PLAY`, id `jukebox-record-play`

**The scene.** The player places jukeboxes on a raised stone support and uses a record on each: the gold disc (13) and the green disc (cat).

**What must match the official game:**

- The server plays the record effect with that disc's ID.
- The record leaves the player's hand.
- The jukebox metadata becomes 1, holding a record.
- No record pops out.
- The filled jukeboxes survive a save and fresh login.

**Not checked:**

- Breaking a playing jukebox.

**Mods that can break it:** A mod that changes jukebox use, record items, or the record play event.

## Jukebox ejects record

Breaking a playing jukebox drops the record inside as an item.

`Behaviors.JUKEBOX_EJECT`, id `jukebox-eject`

**The scene.** Two jukeboxes on a raised stone support get the gold disc (13) and the green disc (cat). The player then breaks both with a gold axe.

**What must match the official game:**

- Each record starts playing when it goes in.
- Breaking each jukebox drops its record as an item.
- Both cells are air after a save and fresh login.

**Mods that can break it:** A mod that changes what happens when a jukebox is removed or what a broken jukebox drops.

## Shears harvest

Shears collect leaves as a block and take wool from a sheep without hurting it.

`Behaviors.SHEARS_HARVEST`, id `shears-harvest`

**The scene.** Next to an oak log on a raised column, the player breaks one leaf block with shears and another with an empty hand. In a second scene on a 7x7 grass platform, the player shears leaves, then uses shears on a sheep from a spawner.

**What must match the official game:**

- Shears break the leaf and drop one leaf block.
- An empty hand breaks the leaf with no leaf drop.
- Shearing a sheep drops wool.
- The sheep stays alive.

**Not checked:**

- Sapling drop chances.
- Shears durability.
- Dye colors and cobweb harvest.
- Sheep death drops.

**Mods that can break it:** A mod that changes shears, leaf drops, or sheep shearing.

## Sword damage

Wood, iron and diamond swords kill a pig in their official number of hits.

`Behaviors.SWORD_DAMAGE`, id `sword-damage`

**The scene.** A raised 7x7 grass platform with a fence around it holds a pig spawner. The player hits successive pigs with a wood, an iron, then a diamond sword. Another scene, at time 14000, hits a zombie and a skeleton once each with a diamond sword.

**What must match the official game:**

- Two wood sword hits leave the pig alive, and later hits kill it.
- One iron or diamond sword hit leaves the pig alive, and the next kills it.
- Each hit plays the hurt status and each kill the death status.
- One diamond sword hit hurts a zombie and a skeleton without killing them.
- The attacker stays at 20 health.

**Not checked:**

- What the killed mobs drop.
- Knockback.
- Gold and stone swords.
- Player versus player damage.

**Mods that can break it:** A mod that changes sword damage, mob health, or melee attacks.

## Milk bucket

Using an empty bucket on a cow fills it with milk, and drinking empties it again.

`Behaviors.MILK_BUCKET_CYCLE`, id `milk-bucket-cycle`

**The scene.** A raised 7x7 grass platform holds a spawner set to cows. The player uses an empty bucket on a cow, then drinks the milk in the air. Another scene drinks a ready milk bucket while looking at a stone floor.

**What must match the official game:**

- Using an empty bucket on a cow gives a milk bucket.
- Drinking gives back an empty bucket.
- Health stays at 20 because milk does not heal.
- The empty bucket survives a save and fresh login.

**Not checked:**

- Water and lava buckets.
- Status effects (Beta 1.7.3 has none).

**Mods that can break it:** A mod that changes cow interaction, milk drinking, or bucket items.

## Water and lava buckets

Buckets place and pick up water and lava sources, swapping between full and empty buckets.

`Behaviors.BUCKET_FLUID_CYCLE`, id `bucket-fluid-cycle`

**The scene.** A raised stone basin is used for each fluid. The player places still water from a water bucket and picks it back up, then does the same with lava. Another scene opens dirt gates so water and lava flow, then tries the flowing cells and the sources with an empty bucket.

**What must match the official game:**

- A water or lava bucket places a still source and becomes an empty bucket.
- An empty bucket picks up a still source, leaving air, and becomes a water or lava bucket.
- Flowing water and lava cannot be picked up and stay in place.
- The blocks and held buckets survive a save and fresh login.

**Not checked:**

- Milk buckets.

**Mods that can break it:** A mod that changes bucket use, fluid placement, or which fluid cells count as sources.

## Tool block breaking

Breaking blocks with the right tool leaves air, drops the right item and wears the tool.

`Behaviors.TOOL_BLOCK_BREAK`, id `tool-block-break`

**The scene.** Blocks go on a raised stone column one at a time: cobblestone, ores, obsidian, logs, dirt, sand, gravel, clay, snow and soul sand. The player breaks each with a matching pickaxe, axe or shovel. Another scene breaks cobblestone and stone with wood, iron and gold pickaxes and checks the tools afterward.

**What must match the official game:**

- Each broken block turns to air.
- Each block drops its official item: coal ore gives coal, diamond ore a diamond, clay gives clay balls, snow gives snowballs.
- Each log variant drops the matching log.
- One block break leaves 1 point of damage on the pickaxe, which survives a save and fresh login.

**Not checked:**

- Breaking blocks by hand.
- How often gravel drops flint.
- Farmland and hoe tilling.
- Falling sand and gravel.

**Mods that can break it:** A mod that changes block hardness, tool effectiveness, block drops, or tool durability.

## Vehicle placement

Boat and minecart items create vehicles that two players see the same way.

`Behaviors.VEHICLE_SPAWN`, id `vehicle-spawn`

**The scene.** The player uses a boat while standing in a water cell, and a minecart, a chest minecart and a furnace minecart on a rail on a raised stone column. A second player watches.

**What must match the official game:**

- Each item creates its own vehicle type: boat, minecart, chest minecart or furnace minecart.
- Both players see the same vehicle.
- The vehicle appears at the same position, at the rail center for minecarts.

**Mods that can break it:** A mod that changes boat or minecart placement, vehicle types, or how vehicles are shown to players.

## Projectile launch

Bows, snowballs, eggs and fishing rods each create their own projectile type.

`Behaviors.PROJECTILE_SPAWN`, id `projectile-spawn`

**The scene.** On a raised stone column the player fires a bow, throws a snowball and an egg, and casts a fishing rod while a second player watches. Other scenes first craft the bow and arrows at a workbench, or throw an egg next to a chicken.

**What must match the official game:**

- Each use creates its own projectile type: arrow, snowball, egg or fishing hook.
- The arrow records the player as its shooter, while snowball, egg and hook record no thrower.
- Both players see the same projectile at the same spawn position.

**Not checked:**

- Arrow hit damage and picking up arrows.
- Chicks hatching from eggs.
- Catching fish.

**Mods that can break it:** A mod that changes bows, throwable items, fishing rods, or how projectiles are shown to players.

## Fishing catch

Casting into water and reeling in at a bite yields a raw fish.

`Behaviors.FISHING_CATCH`, id `fishing-catch`

**The scene.** A raised stone column stands next to a still-water pool. The player casts a fishing rod into the pool, waits for a bite, and reels in.

**What must match the official game:**

- Casting creates a fishing hook.
- Reeling in at a bite drops a raw fish item.

**Not checked:**

- When the bite comes (the catch is random).

**Mods that can break it:** A mod that changes fishing rods, the fishing hook, or what fishing catches.

## Sheep dye color

A dyed sheep gives wool in the dye's color when sheared.

`Behaviors.SHEEP_DYE_COLOR`, id `sheep-dye-color`

**The scene.** A raised 7x7 grass platform holds two sheep spawners. The player dyes one sheep with rose red and the other with yellow dye, then shears both.

**What must match the official game:**

- The red sheep gives red wool (wool metadata 14).
- The yellow sheep gives yellow wool (wool metadata 4).
- Both sheep stay alive.

**Not checked:**

- Shearing undyed sheep.
- Wool crafting.
- Breeding and wool regrowth.
- Sheep death drops.

**Mods that can break it:** A mod that changes sheep dyeing, sheep colors, or shearing drops.

## Empty map use

Using an empty map in the air leaves it as the same empty map.

`Behaviors.EMPTY_MAP_RETENTION`, id `empty-map-retention`

**The scene.** The player holds an empty map on a raised stone fixture and uses it in the air. Another scene first crafts a clock at a workbench and holds it, then uses the empty map.

**What must match the official game:**

- The held map stays one empty map with damage 0.
- The map, and the clock where crafted, survive a save and fresh login.

**Not checked:**

- Crafting the map.
- A filled map ID (the server does not assign one in this version).
- The compass needle.

**Mods that can break it:** A mod that makes empty maps fill or changes how map items are used.

## Mob death drops

Killing each mob type drops its official item.

`Behaviors.MOB_DEATH_DROPS`, id `mob-death-drops`

**The scene.** Raised 7x7 grass platforms hold spawners set to each mob, at time 14000 for hostile mobs. The player kills the mobs with a diamond sword and retries kills, since a mob can drop nothing. Squids are hunted from a dock in water, zombie pigmen in the Nether, and slimes in a slime chunk cave below y 16.

**What must match the official game:**

- Zombies drop feathers, skeletons drop arrows and bones.
- Spiders drop string and creepers drop gunpowder.
- Pigs drop raw porkchop, sheep drop white wool, cows drop leather and chickens drop feathers.
- Squids drop ink sacs, zombie pigmen drop cooked porkchop and small slimes drop slimeballs.

**Not checked:**

- How many items drop and where.
- Experience (Beta 1.7.3 has none).
- Rare drops such as gold swords.
- Charged creepers and other hostile mobs.

**Mods that can break it:** A mod that changes mob loot, mob death, or the items mobs drop.

## Vehicle break drops

Breaking boats and minecarts drops their official wreckage items.

`Behaviors.VEHICLE_BREAK_DROPS`, id `vehicle-break-drops`

**The scene.** Two boats sit on a water cell while a second player watches, and the player hits each with an empty hand until it breaks. In another scene a minecart and a chest minecart sit on rails on a raised stone column and the player hits them with a diamond sword.

**What must match the official game:**

- A broken boat drops planks and sticks, not a boat item.
- A broken minecart drops a minecart.
- A broken chest minecart drops a minecart and a chest.
- Both players see the same boats.

**Not checked:**

- Riding vehicles.
- Vehicle crafting.
- Chest minecart storage and furnace minecart use.

**Mods that can break it:** A mod that changes vehicle health, vehicle breaking, or what broken vehicles drop.

## Crafting recipes

Official recipes turn their ingredients into the official result, in the 2x2 grid and at a workbench.

`Behaviors.CRAFTING_RECIPES`, id `crafting-recipes`

**The scene.** The player holds seeded ingredients and crafts in the personal 2x2 grid or at a workbench placed on a raised stone column. Scenes cover planks, sticks and torches, every tool and armor tier, dyes and wool, slabs and stairs, food, vehicles, navigation items, storage blocks and machine blocks. The player takes each result from the result slot.

**What must match the official game:**

- The server accepts every grid click.
- Taking the result gives the official item and count, such as 4 planks from 1 log.
- The ingredients are used up.
- Crafted items and leftovers survive a save and fresh login.

**Not checked:**

- Shift clicks.
- Using the crafted items.

**Mods that can break it:** A mod that adds, removes or changes recipes, or changes how the crafting grid works.

## Furnace recipes

Each furnace input smelts into its official output.

`Behaviors.FURNACE_RECIPES`, id `furnace-recipes`

**The scene.** Three furnaces stand on a raised stone fixture, each loaded with one input and one coal. Scenes cover iron ore, gold ore, raw porkchop, sand, cobblestone, raw fish, cactus, oak log and clay.

**What must match the official game:**

- Iron and gold ore give ingots, and raw porkchop and raw fish give their cooked versions.
- Sand gives glass and cobblestone gives stone.
- Cactus gives cactus green, an oak log gives charcoal and clay gives brick.
- The item cooks in 199 ticks of progress and the coal burns for 1600 ticks.

**Not checked:**

- Taking the output out.
- Experience.
- Fuels other than coal.

**Mods that can break it:** A mod that adds, removes or changes smelting recipes, or changes furnace timing.

## Furnace fuel burn

Coal, planks and a lava bucket each burn for their own official time in a furnace.

`Behaviors.FURNACE_FUEL_BURN`, id `furnace-fuel-burn`

**The scene.** Three furnaces stand on a raised stone fixture. Each gets one cobblestone and one fuel: coal, oak planks or a lava bucket.

**What must match the official game:**

- Coal burns for 1600 ticks.
- Oak planks burn for 300 ticks.
- A lava bucket burns for 20000 ticks.
- Each furnace turns the cobblestone into stone.

**Not checked:**

- Charcoal.
- Taking the output out.
- Experience.

**Mods that can break it:** A mod that changes fuel burn times or which items count as fuel.

## Double chest window

Two adjacent chests open as one Large chest window with the combined slots.

`Behaviors.DOUBLE_CHEST_WINDOW`, id `double-chest-window`

**The scene.** Two chests are placed side by side on a raised two-block stone pad. The player opens one with an empty hand, logs in again, and opens it again.

**What must match the official game:**

- The window title is Large chest.
- The chest part has 54 slots inside a 90-slot window.
- Both chests survive a save and fresh login and still open with 54 slots.

**Not checked:**

- Single chest windows.

**Mods that can break it:** A mod that changes how chests join, the chest window size, or chest inventories.
