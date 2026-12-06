---
title: "Vanilla behaviours: Player"
description: What happens to the player: damage, death, respawn, sleep, food, armor and picking things up.
status: draft
since: 2.0
order: 2
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# Player

What happens to the player: damage, death, respawn, sleep, food, armor and picking things up. This family has 16 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.MONSTER_BED_INTERRUPT)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.PLAYER))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Monster interrupts sleep](#monster-interrupts-sleep) | A zombie that attacks a sleeping player wakes them without skipping the night. | `MONSTER_BED_INTERRUPT` |
| [Void death](#void-death) | A player who walks below the world dies in the void and respawns in the Overworld. | `VOID_DEATH` |
| [Player death drops](#player-death-drops) | A player who dies drops every item in their hotbar. | `PLAYER_DEATH_DROPS` |
| [Bed sleep and night skip](#bed-sleep-and-night-skip) | A bed refuses sleep by day, accepts it at night, and the night skips to morning. | `BED_SLEEP_SKIP` |
| [Multiplayer sleep quorum](#multiplayer-sleep-quorum) | Night holds while one of two players sleeps, and skips to morning once both are in bed. | `MULTIPLAYER_SLEEP_QUORUM` |
| [Overworld respawn](#overworld-respawn) | A player who dies in the Overworld respawns there with full health and an empty inventory. | `SAME_DIMENSION_RESPAWN` |
| [Nether death respawn](#nether-death-respawn) | A player who dies in the Nether respawns in the Overworld. | `CROSS_DIMENSION_RESPAWN` |
| [Bed sets respawn](#bed-sets-respawn) | After sleeping in a bed, a player who dies respawns at the bed. | `BED_SPAWN_RESPAWN` |
| [Eating food](#eating-food) | Eating a held food heals the player and uses up the item, or leaves a bowl for stew. | `FOOD_CONSUMPTION` |
| [Eating cake](#eating-cake) | Each cake bite heals the player and advances the cake until the last slice removes it. | `CAKE_CONSUMPTION` |
| [Equipping armor](#equipping-armor) | Armor clicked into its armor slot is worn and shown to other players. | `ARMOR_EQUIPMENT` |
| [Armor damage reduction](#armor-damage-reduction) | Worn armor lowers the damage a zombie's hit deals to the player. | `ARMOR_REDUCTION` |
| [Fall damage](#fall-damage) | A longer fall takes more health than a shorter one. | `FALL_DAMAGE` |
| [Explosion damage to players](#explosion-damage-to-players) | TNT and creeper explosions near a player hurt them without killing them. | `EXPLOSION_PLAYER_DAMAGE` |
| [Environmental damage](#environmental-damage) | Cactus, fire, water, sand and lava hurt a player by their official amounts. | `ENVIRONMENTAL_DAMAGE` |
| [Picking up dropped items](#picking-up-dropped-items) | A player walks over a dropped item and it returns to their inventory. | `DROPPED_ITEM_COLLECTION` |

## Monster interrupts sleep

A zombie that attacks a sleeping player wakes them without skipping the night.

`Behaviors.MONSTER_BED_INTERRUPT`, id `monster-bed-interrupt`

**The scene.** A raised 7x7 grass platform inside a 24-block fence ring holds a bed and a mob spawner set to zombies. The time is set to 14000, which is night. The player lies down in the bed and the spawner releases a zombie that reaches and attacks the player.

**What must match the official game:**

- The bed head is marked occupied when the player lies down.
- The player gets the sleep notice for the bed head.
- The zombie's attack wakes the player and clears the occupied mark.
- The night is not skipped and the player ends up standing.
- The cleared bed survives a save and fresh login.

**Not checked:**

- Sleeping through to morning with monsters off.
- Beds exploding in the Nether.
- Other bed facings.
- Rain start and stop notices.

**Mods that can break it:** A mod that changes bed sleeping, how taking damage wakes a sleeper, or zombie spawning and attacks.

## Void death

A player who walks below the world dies in the void and respawns in the Overworld.

`Behaviors.VOID_DEATH`, id `void-death`

**The scene.** One player with an empty inventory logs in a few blocks below y 0. The player walks down in steps of at most 9 blocks until below y -64, the void kill plane. The player waits there until void damage kills them, then asks to respawn.

**What must match the official game:**

- Void damage takes health from 20 to 0.
- The respawn puts the player back in the Overworld.
- Health returns to 20 and the respawn point is at y 0 or above.
- Health 20 is saved.

**Not checked:**

- Respawn after death from mobs or lava.
- Fall damage above the void.
- Drowning, suffocation and lava damage.

**Mods that can break it:** A mod that changes the void kill plane, void damage, or respawn handling.

## Player death drops

A player who dies drops every item in their hotbar.

`Behaviors.PLAYER_DEATH_DROPS`, id `player-death-drops`

**The scene.** One player starts at y -80 with stone, cobblestone and dirt in the hotbar. Void damage takes the player from 20 health to 0.

**What must match the official game:**

- Health drops from 20 to 0.
- A dropped stone, cobblestone and dirt item each appear after the death.

**Not checked:**

- Where the drops land and how fast they move.
- Mob death drops.
- Respawn after death.
- Experience (Beta 1.7.3 has none).

**Mods that can break it:** A mod that changes what a player drops on death, keeps the inventory on death, or changes void damage.

## Bed sleep and night skip

A bed refuses sleep by day, accepts it at night, and the night skips to morning.

`Behaviors.BED_SLEEP_SKIP`, id `bed-sleep-skip`

**The scene.** The player places a bed on a raised stone column. The player tries to sleep during the day, then again at night (time 18000 in one scene). Monsters are off on the server, so the lone sleeper skips the night and wakes standing.

**What must match the official game:**

- The bed places as a foot and a head block with the official metadata.
- Sleeping in daytime is refused with the no-sleep message.
- At night the player sleeps and the bed head is marked occupied.
- The night skips to morning, the player wakes standing and the occupied mark clears.
- The bed and the wake state survive a save and fresh login.

**Not checked:**

- Beds exploding in the Nether.
- Rain start and stop notices.
- Where the player respawns after death.
- How the bed is drawn on the client.

**Mods that can break it:** A mod that changes bed placement, the day and night check, or the sleep and time skip rules.

## Multiplayer sleep quorum

Night holds while one of two players sleeps, and skips to morning once both are in bed.

`Behaviors.MULTIPLAYER_SLEEP_QUORUM`, id `multiplayer-sleep-quorum`

**The scene.** Two dirt pillars rise from the ocean floor at least three blocks apart, each with a bed. Monsters are off and the time is set to 18000. The first player sleeps and the night is held for 400 ticks, then the second player sleeps.

**What must match the official game:**

- Each sleeper's own client sees the sleep notice and the occupied bed head.
- The other player sees the first player go to sleep.
- With one of two players asleep, morning does not come during the 400-tick hold.
- When the second player sleeps, both wake and both see morning time, as does a fresh login.
- The saved level time stays at 18000, a vanilla quirk when the Nether is disabled.

**Not checked:**

- Monsters waking sleepers.
- Setting the respawn point at the bed.
- Beds exploding in the Nether.
- More than two players, and the exact tick of the skip.

**Mods that can break it:** A mod that changes how many players must sleep, how the server decides everyone is asleep, or how time skips.

## Overworld respawn

A player who dies in the Overworld respawns there with full health and an empty inventory.

`Behaviors.SAME_DIMENSION_RESPAWN`, id `same-dimension-respawn`

**The scene.** One player with an empty inventory starts at y -80 in the Overworld. Void damage kills the player, then the player asks to respawn.

**What must match the official game:**

- Health drops to zero or below.
- The respawn keeps the player in the Overworld.
- Health returns to 20.
- The chunk at the new position loads and has skylight.
- The inventory is empty, and health 20 and the empty inventory are saved.

**Not checked:**

- A fixed respawn position (the check follows wherever the server places the player).

**Mods that can break it:** A mod that changes death handling, respawn rules, or what a respawned player keeps.

## Nether death respawn

A player who dies in the Nether respawns in the Overworld.

`Behaviors.CROSS_DIMENSION_RESPAWN`, id `cross-dimension-respawn`

**The scene.** One player with an empty inventory starts at y -80 in the Nether. The client first confirms netherrack and no skylight around it. Void damage kills the player, who then asks to respawn from the Nether.

**What must match the official game:**

- Before death the area shows netherrack and no skylight.
- Health drops to zero or below.
- The respawn moves the player to the Overworld with health 20.
- The client drops its Nether chunks and only sees Overworld chunks with skylight.
- The player is saved in the Overworld with health 20 and an empty inventory.

**Mods that can break it:** A mod that changes where Nether deaths respawn, dimension switching, or which chunks are sent after a dimension change.

## Bed sets respawn

After sleeping in a bed, a player who dies respawns at the bed.

`Behaviors.BED_SPAWN_RESPAWN`, id `bed-spawn-respawn`

**The scene.** A raised 3x3 stone pad holds a bed. At time 18000 the player sleeps through the night and wakes. Sand and a cactus then go on the pad, and the player stays against the cactus until health reaches 0, then respawns.

**What must match the official game:**

- The bed head is marked occupied, then cleared when the player wakes standing.
- Cactus contact takes health from 20 to 0.
- The respawn is in the Overworld with health 20.
- The player respawns at the bed, not at the world spawn.
- The bed spawn survives a save and fresh login.

**Not checked:**

- Sleeping without dying afterward.
- Respawn at the world spawn after a void death.
- Daytime refusal and Nether bed explosions.
- Rain start and stop notices.

**Mods that can break it:** A mod that changes beds, where the spawn point is stored, or how the respawn position is chosen.

## Eating food

Eating a held food heals the player and uses up the item, or leaves a bowl for stew.

`Behaviors.FOOD_CONSUMPTION`, id `food-consumption`

**The scene.** One player below full health holds a food item and uses it in the air. Scenes cover bread, apple, golden apple, cookie, raw and cooked porkchop, raw and cooked fish, and mushroom stew, each from a set starting health.

**What must match the official game:**

- Health rises by the food's official amount, capped at 20 (bread 5, apple 4, cookie 1, cooked porkchop 8).
- A golden apple heals from 10 to full.
- The food item is used up.
- Mushroom stew leaves an empty bowl in the hand.
- Health and inventory survive a save and fresh login.

**Not checked:**

- Eating cake.
- Food crafting recipes.
- Hunger (Beta 1.7.3 has no hunger bar).

**Mods that can break it:** A mod that changes food heal amounts, what eating leaves in the hand, or adds hunger.

## Eating cake

Each cake bite heals the player and advances the cake until the last slice removes it.

`Behaviors.CAKE_CONSUMPTION`, id `cake-consumption`

**The scene.** The player places a cake on a raised stone support and, while below full health, eats it with an empty hand. Scenes take one bite, three bites, all six bites, and a full run from 1 health that also places a second cake and breaks the stone under it.

**What must match the official game:**

- Each bite advances the cake metadata from 0 up to 5, and the sixth bite turns it to air.
- Each bite heals 3 health.
- The first two cake shapes block movement and the last four let it through.
- A cake at metadata 3 stays for 200 ticks and survives a save and fresh login.
- A cake whose support is broken is removed.

**Not checked:**

- The client selection box and rendering.
- Cake crafting.
- Breaking the cake directly.

**Mods that can break it:** A mod that changes cake bites, cake healing, cake collision, or block support rules.

## Equipping armor

Armor clicked into its armor slot is worn and shown to other players.

`Behaviors.ARMOR_EQUIPMENT`, id `armor-equipment`

**The scene.** One player moves an undamaged armor piece from the hotbar into its armor slot with two left clicks in the inventory. Scenes cover an iron helmet, a gold chestplate, diamond leggings, chain boots and a full leather set. A second player watches, then both log in again or the server restarts.

**What must match the official game:**

- The server accepts both clicks and the cursor ends empty.
- The piece sits in its armor slot (helmet 5, chestplate 6, leggings 7, boots 8).
- The other player sees the piece in the matching equipment slot.
- The worn armor survives a save and fresh login, or a server restart.

**Not checked:**

- Damaged armor, and swapping or removing armor.
- Durability and damage reduction.
- Shift clicks, right clicks and rejected clicks.

**Mods that can break it:** A mod that changes armor slots, which items count as armor, or how worn equipment is shown to other players.

## Armor damage reduction

Worn armor lowers the damage a zombie's hit deals to the player.

`Behaviors.ARMOR_REDUCTION`, id `armor-reduction`

**The scene.** A raised 7x7 grass platform with a stone rim holds a spawner set to zombies, at time 14000 on Easy. The player takes a zombie hit unarmored, then wearing full leather, full iron and full diamond armor. Golden apples and cooked porkchop heal the player between hits.

**What must match the official game:**

- An unarmored hit takes 2 health (20 to 18).
- With leather, iron or diamond armor the hit takes 1 health (20 to 19).
- Every armored hit takes less than the unarmored hit.

**Not checked:**

- Armor crafting.
- Equipping armor without being hit.
- Player versus player damage.

**Mods that can break it:** A mod that changes armor values, the damage reduction math, or zombie attack damage.

## Fall damage

A longer fall takes more health than a shorter one.

`Behaviors.FALL_DAMAGE`, id `fall-damage`

**The scene.** A raised stone column with a pad below lets the player walk off two drops. The player falls 6 blocks, heals with a golden apple, then falls 10 blocks.

**What must match the official game:**

- The 6-block fall takes health from 20 to 17.
- The 10-block fall takes health from 20 to 13.
- Each fall plays the hurt status.
- Health 13 survives a save and fresh login.

**Not checked:**

- Drowning, suffocation and lava damage.
- Void death.

**Mods that can break it:** A mod that changes how fall distance is tracked or how much damage a fall deals.

## Explosion damage to players

TNT and creeper explosions near a player hurt them without killing them.

`Behaviors.EXPLOSION_PLAYER_DAMAGE`, id `explosion-player-damage`

**The scene.** A raised stone pad holds TNT, flint and steel, golden apples and a spawner set to creepers. At time 14000 a creeper lights its fuse near the player and explodes. After healing, in daylight, the player lights TNT and stands 3 blocks away.

**What must match the official game:**

- The creeper explosion has strength 3 and lowers the player's health.
- The TNT explosion has strength 4 and lowers the player's health again.
- The player survives both explosions.

**Not checked:**

- Which blocks the explosions destroy.
- Nether bed explosions.

**Mods that can break it:** A mod that changes explosion strength, explosion damage to entities, or creeper and TNT behaviour.

## Environmental damage

Cactus, fire, water, sand and lava hurt a player by their official amounts.

`Behaviors.ENVIRONMENTAL_DAMAGE`, id `environmental-damage`

**The scene.** A raised stone column hosts each hazard in turn: a cactus on sand, fire on netherrack, two-deep still water, falling sand over the head, and still lava. The player steps into each one. Another scene keeps the player in water, sand and lava until death, with one login per cause.

**What must match the official game:**

- Cactus and fire each take 1 health (20 to 19).
- Drowning takes 20 to 18, suffocation 19 to 18, and lava 19 to 15.
- The hurt status plays with each hit.
- Drowning, suffocation and lava each kill a player who starts at 20 health.
- Health after the hurt scenes survives a save and fresh login.

**Not checked:**

- Placing a cactus without touching it.
- Fall damage.
- Void death.

**Mods that can break it:** A mod that changes block contact damage, drowning, suffocation, fire, or lava.

## Picking up dropped items

A player walks over a dropped item and it returns to their inventory.

`Behaviors.DROPPED_ITEM_COLLECTION`, id `dropped-item-collection`

**The scene.** In one scene a player drops one stone while a second player watches from above, out of pickup range. In another a player fires an arrow, drops the remaining arrow and walks to it.

**What must match the official game:**

- The dropped item appears as an item entity.
- After the pickup delay the player collects it and the item entity is removed.
- The item returns to the player's inventory, and the watcher sees the player holding it again.
- The inventory survives a save and fresh login.

**Not checked:**

- Exact pickup timing.
- Picking up arrows stuck in the ground.
- Item ownership.

**Mods that can break it:** A mod that changes item pickup range, the pickup delay, or how picked up items enter the inventory.
