---
title: "Vanilla behaviours: Mobs"
description: Hostile and passive mobs: how they spawn, move, attack, react and die.
status: draft
since: 2.0
order: 1
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# Mobs

Hostile and passive mobs: how they spawn, move, attack, react and die. This family has 24 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.CREEPER_FUSE)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.MOBS))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Creeper fuse](#creeper-fuse) | A creeper near a player lights its fuse and explodes. | `CREEPER_FUSE` |
| [Creeper fuse cancel](#creeper-fuse-cancel) | A lit creeper stops its fuse and does not explode when the player walks away. | `CREEPER_CANCEL` |
| [Zombie and skeleton pursuit](#zombie-and-skeleton-pursuit) | Zombies and skeletons move toward a nearby player at night. | `MELEE_PURSUIT` |
| [Zombie hit knockback and cooldown](#zombie-hit-knockback-and-cooldown) | A zombie hit takes health, knocks the player back and starts a short hurt cooldown. | `KNOCKBACK_COOLDOWN` |
| [Spider leap](#spider-leap) | A spider leaps at a nearby player and hurts them on touch. | `SPIDER_LEAP` |
| [Slime contact damage](#slime-contact-damage) | Slimes spawn in several sizes and the larger ones hurt a player on contact. | `SLIME_TOUCH` |
| [Ghast fireball hit](#ghast-fireball-hit) | A ghast's fireball explodes on impact and hurts the player or breaks blocks. | `GHAST_FIREBALL_HIT` |
| [Zombie pigman group anger](#zombie-pigman-group-anger) | Hitting one zombie pigman makes the nearby pigmen hostile too. | `PIGMAN_ANGER` |
| [Skeleton arrows](#skeleton-arrows) | A skeleton shoots arrows at a nearby player. | `SKELETON_RANGED_AI` |
| [Pig spawner](#pig-spawner) | A default mob spawner spawns a pig that every player sees the same way. | `PIG_SPAWN` |
| [Pig wandering](#pig-wandering) | A spawned pig moves on its own and every player sees the same move. | `PIG_AI_MOVEMENT` |
| [Pig death](#pig-death) | A pig hit with a diamond sword dies and every player sees it. | `PIG_DEATH` |
| [Hostile spawner mobs](#hostile-spawner-mobs) | Mob spawners set to hostile mobs spawn exactly those mobs. | `HOSTILE_SPAWNER_IDENTITY` |
| [Natural hostile spawning](#natural-hostile-spawning) | Hostile mobs spawn on their own at night without a spawner. | `NATURAL_HOSTILE_SPAWN` |
| [Ghast fireball](#ghast-fireball) | A ghast in the Nether shoots a fireball whose thrower is the ghast. | `GHAST_FIREBALL_SPAWN` |
| [Slime split](#slime-split) | Killing a larger slime spawns smaller child slimes. | `SLIME_SPLIT` |
| [Spider wall climb](#spider-wall-climb) | A spider climbs up walls of cobblestone and oak planks. | `SPIDER_CLIMB` |
| [Wild wolf anger](#wild-wolf-anger) | A wild wolf hit by a player stays wild and fights back. | `WOLF_ANGER` |
| [Squid on land](#squid-on-land) | A squid spawned on dry land can be killed there. | `SQUID_LAND_DEATH` |
| [Tamed wolf assist](#tamed-wolf-assist) | A tamed wolf attacks a mob its owner hits. | `TAMED_WOLF_ASSIST` |
| [Wolf taming](#wolf-taming) | Feeding bones to a wild wolf tames it with an owner and a collar. | `WOLF_TAME` |
| [Spawner range and delay](#spawner-range-and-delay) | A mob spawner stays idle while the player is far and spawns once they come close. | `SPAWNER_DELAY` |
| [Peaceful despawn](#peaceful-despawn) | Hostile mobs stay on Easy and are absent or removed on Peaceful. | `PEACEFUL_DESPAWN` |
| [Difficulty and zombie damage](#difficulty-and-zombie-damage) | Zombie melee damage on a server set to Easy and then to Hard. | `DIFFICULTY_DAMAGE` |

## Creeper fuse

A creeper near a player lights its fuse and explodes.

`Behaviors.CREEPER_FUSE`, id `creeper-fuse`

**The scene.** A raised pad of dirt and wool holds a mob spawner set to creepers, and the time is set to 14000 (night). A creeper spawns, the player stays within 3 blocks of it, and the replay waits for the explosion. A second scene uses a 7x7 checkerboard of dirt and wool and reloads the world after the blast.

**What must match the official game:**

- A creeper spawns from the spawner.
- The creeper's fuse state turns on when the player is within 3 blocks.
- The explosion comes after the fuse, in that order.
- The explosion has strength 3 and destroys both dirt and wool, which stay air after a reload.

**Not checked:**

- Charged creepers and gunpowder drops.
- Player death.
- The fuse canceling when the player walks away.
- The exact fuse length in ticks and the exact blast rays.

**Mods that can break it:** A mod that changes creeper AI, the fuse range or timing, explosion strength, or how explosions destroy blocks.

## Creeper fuse cancel

A lit creeper stops its fuse and does not explode when the player walks away.

`Behaviors.CREEPER_CANCEL`, id `creeper-cancel`

**The scene.** A raised 7x7 grass platform holds a mob spawner set to creepers, at time 14000 (night). The player walks within 3 blocks so the creeper lights its fuse. The player then walks out of the creeper's 7-block range and the replay watches for an explosion.

**What must match the official game:**

- The creeper's fuse state turns on when the player comes within 3 blocks.
- Leaving the 7-block range turns the fuse state off.
- No explosion happens.

**Not checked:**

- The explosion and crater when the player stays.
- Gunpowder drops.
- Charged creepers.

**Mods that can break it:** A mod that changes creeper AI, the fuse or follow range, or the fuse countdown.

## Zombie and skeleton pursuit

Zombies and skeletons move toward a nearby player at night.

`Behaviors.MELEE_PURSUIT`, id `melee-pursuit`

**The scene.** A raised 7x7 grass platform holds two mob spawners, one set to zombies and one to skeletons, at time 14000 (night). The player stands on the platform and eats a golden apple to stay alive. The replay follows a zombie and a skeleton that spawned over the platform.

**What must match the official game:**

- A zombie and a skeleton spawn.
- Each one makes a move whose horizontal direction points toward the player.
- The player does not die.

**Not checked:**

- Skeleton shooting.
- Zombie and skeleton drops.
- Zombies breaking doors.

**Mods that can break it:** A mod that changes hostile mob AI, pathfinding, target selection or mob movement speed.

## Zombie hit knockback and cooldown

A zombie hit takes health, knocks the player back and starts a short hurt cooldown.

`Behaviors.KNOCKBACK_COOLDOWN`, id `knockback-cooldown`

**The scene.** A raised 7x7 grass platform holds a mob spawner set to zombies, at time 14000 (night), on Easy difficulty. A zombie spawns and the player stays within its melee range (less than 2 blocks) until it hits.

**What must match the official game:**

- The zombie hit takes 2 health (20 to 18) on Easy.
- The player's hurt status arrives before the health change.
- Knockback pushes the player up and away from the zombie.
- During the hurt cooldown, a second contact takes no more health.

**Not checked:**

- Damage from blocks and the environment.
- Player versus player hits.
- Sword damage to mobs.

**Mods that can break it:** A mod that changes mob melee damage, knockback, the hurt cooldown or difficulty scaling.

## Spider leap

A spider leaps at a nearby player and hurts them on touch.

`Behaviors.SPIDER_LEAP`, id `spider-leap`

**The scene.** A raised, flat 7x7 grass platform holds a mob spawner set to spiders, at time 14000 (night). The player stands on the platform and a golden apple keeps them healed. The pad is flat, so any rise is a leap, not a climb.

**What must match the official game:**

- A spider spawns.
- The spider leaps toward the player: it rises and closes the horizontal distance.
- The spider's touch shows the player's hurt status, then health loss.

**Not checked:**

- Spider wall climbing.
- String drops.
- Other hostile mobs.

**Mods that can break it:** A mod that changes spider AI, the leap, mob contact damage or mob movement.

## Slime contact damage

Slimes spawn in several sizes and the larger ones hurt a player on contact.

`Behaviors.SLIME_TOUCH`, id `slime-touch`

**The scene.** With seed 17320110707 the player digs into slime chunk (-2,-2) below y=16 and places a mob spawner set to slimes in a small cave room. The replay waits for slimes of size 1 and of a larger size. The player then moves into a larger slime.

**What must match the official game:**

- Slimes spawn below y=16 in the slime chunk.
- Both size 1 and larger slimes appear, read from the slime's size metadata.
- Touching a larger slime shows the hurt status, then health loss.

**Not checked:**

- Slimes splitting when killed.
- Slimeball drops.
- The cave shape itself.

**Mods that can break it:** A mod that changes slime spawning, slime sizes, slime chunks or slime contact damage.

## Ghast fireball hit

A ghast's fireball explodes on impact and hurts the player or breaks blocks.

`Behaviors.GHAST_FIREBALL_HIT`, id `ghast-fireball-hit`

**The scene.** The player starts in the Nether on a netherrack platform with a cobblestone pad and a mob spawner set to ghasts, with monsters on. A ghast spawns, sees the player and shoots a fireball.

**What must match the official game:**

- A ghast spawns in the Nether.
- A fireball appears whose thrower is a ghast.
- The impact makes an explosion of strength 1.
- The hit either hurts the player or destroys netherrack or cobblestone.

**Not checked:**

- Zombie pigman drops.
- TNT, creeper and Nether bed explosions.

**Mods that can break it:** A mod that changes ghast AI, fireballs, explosion strength or Nether mob spawning.

## Zombie pigman group anger

Hitting one zombie pigman makes the nearby pigmen hostile too.

`Behaviors.PIGMAN_ANGER`, id `pigman-anger`

**The scene.** The player starts in the Nether on netherrack with two mob spawners set to zombie pigmen. The pigmen leave the player alone until one is hit. The player strikes one pigman with a diamond sword.

**What must match the official game:**

- Two zombie pigmen spawn.
- The struck pigman shows the hurt status.
- The other pigman then chases or hurts the player.
- The struck pigman does not die.

**Not checked:**

- Cooked porkchop drops.
- Rare gold sword drops.
- Pigs turning into pigmen by lightning, and weather.

**Mods that can break it:** A mod that changes zombie pigman anger, group aggro range or Nether mob AI.

## Skeleton arrows

A skeleton shoots arrows at a nearby player.

`Behaviors.SKELETON_RANGED_AI`, id `skeleton-ranged-ai`

**The scene.** A raised 7x7 grass platform is fenced in on all sides and holds a mob spawner set to skeletons, at time 14000 (night). The player wears full diamond armor and watches a skeleton inside the fence.

**What must match the official game:**

- A skeleton spawns inside the fence.
- It fires two arrows.
- Each arrow's thrower is that skeleton.

**Not checked:**

- Player bow shots.
- Bone and arrow drops.
- Arrow hit damage.

**Mods that can break it:** A mod that changes skeleton AI, ranged attacks or arrow entities.

## Pig spawner

A default mob spawner spawns a pig that every player sees the same way.

`Behaviors.PIG_SPAWN`, id `pig-spawn`

**The scene.** A raised 7x7 platform of 48 grass blocks around a stone center gets a default mob spawner, which spawns pigs with a first delay of 20 ticks. Two players are connected.

**What must match the official game:**

- Both players see the same pig spawn.
- The pig is a mob, not a player.
- The pig's spawn metadata matches, with its flags at zero.
- The pig appears inside the spawner's spawn area.

**Mods that can break it:** A mod that changes mob spawners, pig spawning or the mob data sent to players.

## Pig wandering

A spawned pig moves on its own and every player sees the same move.

`Behaviors.PIG_AI_MOVEMENT`, id `pig-ai-movement`

**The scene.** A raised 7x7 grass platform holds a default mob spawner. A pig spawns and two players watch it until it moves.

**What must match the official game:**

- Both players see the same first horizontal move of the same pig.
- The move is not zero and stays within 8 blocks sideways and 3 blocks up or down.

**Mods that can break it:** A mod that changes animal AI, pig movement or how mob positions are sent to players.

## Pig death

A pig hit with a diamond sword dies and every player sees it.

`Behaviors.PIG_DEATH`, id `pig-death`

**The scene.** A raised 7x7 grass platform holds a default mob spawner. A pig spawns, and the player hits it with a diamond sword while a second player watches.

**What must match the official game:**

- Both players see the pig's hurt status.
- Both players see the pig's death status.
- Both players see the pig removed from the world.

**Mods that can break it:** A mod that changes pig health, sword damage or how mob death is sent to players.

## Hostile spawner mobs

Mob spawners set to hostile mobs spawn exactly those mobs.

`Behaviors.HOSTILE_SPAWNER_IDENTITY`, id `hostile-spawner-identity`

**The scene.** A raised 7x7 grass platform holds two mob spawners set to other mobs, at time 14000 (night). One scene uses zombie and skeleton, another creeper and spider. A third uses a pig spawner in the Overworld and a spawner set to zombie pigmen in the Nether.

**What must match the official game:**

- Each spawner spawns the mob it is set to.
- Zombie, skeleton, creeper, spider, pig and zombie pigman each arrive with their own entity type.
- The mobs in one scene have distinct entity IDs.

**Not checked:**

- Combat, drops and mob pathing.
- Natural spawning without a spawner.
- Pigs turning into pigmen by lightning, and weather.

**Mods that can break it:** A mod that changes mob spawners, the entity type list or which mobs can spawn at night.

## Natural hostile spawning

Hostile mobs spawn on their own at night without a spawner.

`Behaviors.NATURAL_HOSTILE_SPAWN`, id `natural-hostile-spawn`

**The scene.** The player climbs a dry stone column out of the seed's water so they do not drown. Monsters are on and the time is set to 14000 (night). No spawner is placed and no world data is changed.

**What must match the official game:**

- Hostile mobs spawn naturally.
- At least two of creeper, skeleton, spider and zombie appear.

**Not checked:**

- Exact spawn positions.
- Drops, combat and pathing.
- Spawner spawning.

**Mods that can break it:** A mod that changes natural mob spawning, spawn light rules or the hostile spawn list.

## Ghast fireball

A ghast in the Nether shoots a fireball whose thrower is the ghast.

`Behaviors.GHAST_FIREBALL_SPAWN`, id `ghast-fireball-spawn`

**The scene.** The player starts in the Nether on a netherrack platform with a mob spawner set to ghasts, with monsters on. A ghast spawns and sees the player.

**What must match the official game:**

- A ghast spawns.
- A fireball object appears.
- The fireball's thrower is the ghast.

**Not checked:**

- The fireball's impact and explosion.
- Zombie pigmen.
- Combat and gunpowder drops.

**Mods that can break it:** A mod that changes ghast AI, fireball entities or Nether mob spawning.

## Slime split

Killing a larger slime spawns smaller child slimes.

`Behaviors.SLIME_SPLIT`, id `slime-split`

**The scene.** The player digs into slime chunk (-2,-2) below y=16, carves a room and places a mob spawner set to slimes. Wearing full diamond armor, the player kills slimes with a wooden sword, which deals 4 damage, until a slime larger than size 1 dies.

**What must match the official game:**

- The parent slime dies and is removed.
- A larger parent gives four child slimes.

**Not checked:**

- Slimeball drops.
- Other hostile mobs.

**Mods that can break it:** A mod that changes slime death, slime sizes or slime health.

## Spider wall climb

A spider climbs up walls of cobblestone and oak planks.

`Behaviors.SPIDER_CLIMB`, id `spider-climb`

**The scene.** A raised, fenced 7x7 grass platform has a tall cobblestone wall and a tall oak plank wall one block from the center, plus a mob spawner set to spiders, at time 14000 (night). The replay watches a spider inside the fence as it chases the player.

**What must match the official game:**

- The spider moves upward next to the cobblestone wall.
- The spider moves upward next to the oak plank wall.
- Both climbs happen in the same session.

**Not checked:**

- String drops.
- Spider leap and touch damage.
- Natural spider spawns.

**Mods that can break it:** A mod that changes spider climbing, wall collision or spider AI.

## Wild wolf anger

A wild wolf hit by a player stays wild and fights back.

`Behaviors.WOLF_ANGER`, id `wolf-anger`

**The scene.** A raised, fenced 7x7 grass platform holds a mob spawner set to wolves. The player holds a wooden sword, not a bone, and hits a wild wolf once without killing it.

**What must match the official game:**

- The wolf stays wild: no taming hearts or failed-taming puffs.
- The player then loses health to the wolves.
- The struck wolf stays alive.

**Not checked:**

- Taming and collars.
- Breeding and sitting.
- Which nearby wolf hurt the player.

**Mods that can break it:** A mod that changes wolf AI, wolf anger or wolf damage.

## Squid on land

A squid spawned on dry land can be killed there.

`Behaviors.SQUID_LAND_DEATH`, id `squid-land-death`

**The scene.** Next to the seed's water, a 7x7 stone floor holds a dry, open 5x5 pen below sea level with a mob spawner set to squid. A squid spawns on dry land within reach and the player hits it with a diamond sword.

**What must match the official game:**

- A squid spawns on land.
- The sword hit kills it: death status, then removal.

**Not checked:**

- Ink sac drops.
- Damage caused by being out of water.
- Other water mobs.

**Mods that can break it:** A mod that changes squid spawning, squid health or how squid behave out of water.

## Tamed wolf assist

A tamed wolf attacks a mob its owner hits.

`Behaviors.TAMED_WOLF_ASSIST`, id `tamed-wolf-assist`

**The scene.** A raised 7x7 grass platform holds one mob spawner set to sheep and one set to wolves. The player feeds a wolf bones until it is tamed and makes it stand up. The player then hits a sheep once with a diamond sword.

**What must match the official game:**

- The wolf shows the tamed hearts status.
- The sheep shows the hurt status.
- The sheep dies without a second hit from the player.

**Not checked:**

- Collar dyeing.
- Wild wolf anger.
- Sheep wool color and breeding.

**Mods that can break it:** A mod that changes tamed wolf AI, wolf targeting or wolf damage.

## Wolf taming

Feeding bones to a wild wolf tames it with an owner and a collar.

`Behaviors.WOLF_TAME`, id `wolf-tame`

**The scene.** A raised 7x7 grass platform holds a mob spawner set to wolves. The player feeds a wild wolf bones until it is tamed, with at most 64 bones. One scene then uses lapis dye on the tamed wolf; the other saves the world.

**What must match the official game:**

- Failed tries show the failed-taming puff and success shows hearts.
- The tamed wolf wears the red collar and its metadata shows it as tamed.
- After a save, the wolf's owner is the player's name.
- The wolf does not die.

**Not checked:**

- How many bones the taming takes.
- Wild wolf anger and tamed wolf assist.
- Sitting and standing.
- Breeding.

**Mods that can break it:** A mod that changes wolf taming, taming items or wolf owner data.

## Spawner range and delay

A mob spawner stays idle while the player is far and spawns once they come close.

`Behaviors.SPAWNER_DELAY`, id `spawner-delay`

**The scene.** A raised 7x7 grass platform holds a mob spawner set to zombies with its delay set to 1, at time 14000 (night). The player first stays 24 blocks above the spawner, outside its 16-block activation range, for 40 ticks. The player then stands beside it.

**What must match the official game:**

- No zombie spawns while the player is 24 blocks away.
- A zombie spawns once the player is near.
- The zombie appears inside the spawner's 4x1x4 spawn area.

**Not checked:**

- Light level limits on spawning.
- Spawners set to other mobs.

**Mods that can break it:** A mod that changes mob spawner range, delay or spawn area.

## Peaceful despawn

Hostile mobs stay on Easy and are absent or removed on Peaceful.

`Behaviors.PEACEFUL_DESPAWN`, id `peaceful-despawn`

**The scene.** A raised 7x7 grass platform holds two mob spawners set to creepers and zombies, at time 14000 (night). The server first runs on Easy. The same world then boots again on Peaceful.

**What must match the official game:**

- On Easy, creepers and zombies spawn and stay.
- On Peaceful, creepers, skeletons and zombies are absent or despawn.

**Not checked:**

- Natural spawning.
- Loot and combat.
- Spiders.

**Mods that can break it:** A mod that changes difficulty handling, hostile despawning or spawner rules.

## Difficulty and zombie damage

Zombie melee damage on a server set to Easy and then to Hard.

`Behaviors.DIFFICULTY_DAMAGE`, id `difficulty-damage`

**The scene.** A raised 7x7 grass platform holds a mob spawner set to zombies, at time 14000 (night). The player has no armor and stands in melee range. The world boots with difficulty Easy, then again with difficulty Hard, and health is reset to 20 between boots.

**What must match the official game:**

- Each zombie hit shows the hurt status, then health loss.
- The first hit takes 2 health (20 to 18) on the Easy boot.
- The first hit also takes 2 health on the Hard boot, because a server with monsters on stores Easy.

**Not checked:**

- Armor damage reduction.
- Peaceful despawning.
- Zombies breaking doors.
- Hard difficulty damage scaling.

**Mods that can break it:** A mod that changes difficulty handling, server settings or mob melee damage.
