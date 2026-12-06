---
title: "Vanilla behaviours: Redstone"
description: Power and the blocks it moves: wire, torches, repeaters, doors, pistons, dispensers and TNT.
status: draft
since: 2.0
order: 5
---

<!-- Generated from playtest/catalog/vanilla-behaviors.json. Edit the catalog, not this page. -->

# Redstone

Power and the blocks it moves: wire, torches, repeaters, doors, pistons, dispensers and TNT. This family has 22 behaviours. Check one with:

```java
expect(ctx.replay(Behaviors.NOTE_BLOCK_CLICK)).toMatchVanilla();
```

Or every behaviour in the family, one test each, with `vanilla(Behaviors.family(Family.REDSTONE))`. See
[how vanilla behaviours work](index.md).

## All behaviours

| Behaviour | What it checks | Constant |
| --- | --- | --- |
| [Note block click](#note-block-click) | Right-clicking a note block with an empty hand tunes it and plays a note. | `NOTE_BLOCK_CLICK` |
| [Note block instruments](#note-block-instruments) | The block under a note block chooses the instrument it plays. | `NOTE_BLOCK_INSTRUMENT` |
| [Redstone wire power](#redstone-wire-power) | A lever powers adjacent redstone wire to full strength, and turning it off removes the power. | `REDSTONE_WIRE_POWER` |
| [Lever-powered iron door](#lever-powered-iron-door) | A lever opens both halves of an iron door, and turning it off closes them. | `REDSTONE_IRON_DOOR` |
| [Piston motion](#piston-motion) | Pistons extend and retract with a lever, and sticky pistons pull their block back. | `PISTON_MOTION` |
| [Piston push limits](#piston-push-limits) | Pistons push at most 12 blocks and refuse to move obsidian, chests, furnaces and spawners. | `PISTON_PUSH_LIMITS` |
| [Piston quasi-connectivity](#piston-quasi-connectivity) | A piston extends when the block above it is powered, with no power touching the piston itself. | `PISTON_QUASI_CONNECTIVITY` |
| [Piston block update pulse](#piston-block-update-pulse) | Placing a redstone torch next to an unpowered piston starts one extension that leaves the pushed block behind. | `PISTON_BUD_UPDATE` |
| [Breaking an extended piston](#breaking-an-extended-piston) | Breaking an extended piston base removes its head and drops one piston item. | `PISTON_HEAD_BREAK` |
| [Wooden door toggle](#wooden-door-toggle) | Clicking a wooden door with an empty hand opens and closes both halves. | `WOODEN_DOOR_TOGGLE` |
| [Trapdoor toggle](#trapdoor-toggle) | Clicking a trapdoor opens and closes it while keeping its facing. | `TRAPDOOR_TOGGLE` |
| [Pressure plates](#pressure-plates) | Standing on a stone or wooden pressure plate powers it, and stepping off releases it. | `PRESSURE_PLATE` |
| [Lever and button states](#lever-and-button-states) | A lever toggles on and off, and a stone button stays on for 20 ticks. | `REDSTONE_INPUT_STATE` |
| [Repeater state](#repeater-state) | A repeater keeps its facing, steps its delay on each click, and switches state from a lever. | `REPEATER_STATE` |
| [Powered and detector rails](#powered-and-detector-rails) | A redstone torch powers a powered rail, and a minecart on a detector rail turns it on. | `RAIL_POWER` |
| [Redstone torch inversion](#redstone-torch-inversion) | Powering a redstone torch's block turns the torch off, and it relights once the power is gone. | `REDSTONE_TORCH_INVERSION` |
| [Dispenser quasi-connectivity](#dispenser-quasi-connectivity) | A dispenser fires when the block above it is powered, with no power next to it. | `DISPENSER_QUASI_CONNECTIVITY` |
| [TNT priming](#tnt-priming) | Flint and steel turns TNT into a primed entity that explodes with strength 4. | `TNT_PRIMING` |
| [Dispenser projectiles](#dispenser-projectiles) | A powered dispenser shoots loaded snowballs and eggs as thrown projectiles. | `DISPENSER_PROJECTILE` |
| [Door and trapdoor toggle](#door-and-trapdoor-toggle) | A wooden door and a trapdoor both open and close by hand and keep their closed state. | `CLOSABLE_BLOCK_TOGGLE` |
| [Dispenser item eject](#dispenser-item-eject) | A powered dispenser throws out ordinary items as dropped items. | `DISPENSER_ITEM_EJECT` |
| [RS-NOR latch](#rs-nor-latch) | Two cross-coupled redstone torches hold their set or reset state after the input turns off. | `REDSTONE_LATCH` |

## Note block click

Right-clicking a note block with an empty hand tunes it and plays a note.

`Behaviors.NOTE_BLOCK_CLICK`, id `note-block-click`

**The scene.** A note block sits on a raised stone column. The player right-clicks it once with an empty hand. The server saves and a new login reads the block.

**What must match the official game:**

- The note event the server sends: stone instrument (1) at pitch 1.
- The note block stays at metadata 0, since pitch is stored with the block and carried on the event.
- The note block after a fresh login.

**Mods that can break it:** A mod that changes note block tuning, the note event, or how pitch is stored.

## Note block instruments

The block under a note block chooses the instrument it plays.

`Behaviors.NOTE_BLOCK_INSTRUMENT`, id `note-block-instrument`

**The scene.** Note blocks are placed on five bases: stone, oak planks, sand, glass and a gold block. The player hits each note block with an empty hand, which plays it without tuning. The server saves and a new login reads the blocks.

**What must match the official game:**

- Stone plays instrument 1, oak planks 4 and sand 2.
- Glass plays instrument 3 and a gold block plays 0.
- The note blocks stay at metadata 0 and persist after a fresh login.

**Not checked:**

- Tuning the pitch by right-clicking.

**Mods that can break it:** A mod that changes block materials or how a note block picks its instrument.

## Redstone wire power

A lever powers adjacent redstone wire to full strength, and turning it off removes the power.

`Behaviors.REDSTONE_WIRE_POWER`, id `redstone-wire-power`

**The scene.** Redstone dust lies on top of a small stone column with a lever on the column's side. The player flips the lever on with an empty hand. In a second scene the powered setup is built first and the player flips the lever off. Each scene saves and a new login reads the cells.

**What must match the official game:**

- Turning on: the lever goes from metadata 1 to 9 and the wire from power 0 to 15.
- Turning off: the lever returns to 1 and the wire to 0.
- No other block in the chunk changes.
- Both states after a fresh login.

**Mods that can break it:** A mod that changes redstone wire power levels, lever output, or redstone update order.

## Lever-powered iron door

A lever opens both halves of an iron door, and turning it off closes them.

`Behaviors.REDSTONE_IRON_DOOR`, id `redstone-iron-door`

**The scene.** An iron door stands on a raised stone support with a lever on the support's east face. The player flips the lever on with an empty hand, then off. The server saves and a new login reads the cells.

**What must match the official game:**

- The lever goes 69:1 to 69:9 and back.
- The lower half goes 71:0 to 71:4 and back, the upper half 71:8 to 71:12 and back.
- No other block changes.
- The closed door and unpowered lever after a fresh login.

**Mods that can break it:** A mod that changes iron door behaviour, lever power, or how doors react to redstone.

## Piston motion

Pistons extend and retract with a lever, and sticky pistons pull their block back.

`Behaviors.PISTON_MOTION`, id `piston-motion`

**The scene.** A raised stone column holds a west-facing piston with stone in front and a side lever, and a sticky piston with stone in front and its own lever. The player flips each lever on, then off. The server saves and a new login reads both arms.

**What must match the official game:**

- The piston goes from 33:4 to 33:12, a head (34:4) appears and the stone moves one block.
- On retract the head becomes air and the pushed stone stays.
- The sticky piston extends to 29:12 with head 34:12 and pulls the stone back on retract.
- Both final arms after a fresh login.

**Mods that can break it:** A mod that changes piston extension, retraction, sticky pulling, or which blocks pistons move.

## Piston push limits

Pistons push at most 12 blocks and refuse to move obsidian, chests, furnaces and spawners.

`Behaviors.PISTON_PUSH_LIMITS`, id `piston-push-limits`

**The scene.** Several piston arms are each powered by a lever. One upward piston has a chain of 12 alternating stone and cobblestone blocks and another has 13. West-facing pistons face obsidian, a chest, a furnace and a mob spawner, with air behind each.

**What must match the official game:**

- A 12-block chain moves: every chain cell changes and the piston extends.
- A 13-block chain does not move and the piston stays retracted, though the lever still turns on.
- Obsidian, chest, furnace and spawner stay in place, the piston stays at 33:4 and the cell beyond stays air.
- The final states after a fresh login.

**Mods that can break it:** A mod that changes the piston push limit or which blocks are immovable.

## Piston quasi-connectivity

A piston extends when the block above it is powered, with no power touching the piston itself.

`Behaviors.PISTON_QUASI_CONNECTIVITY`, id `piston-quasi-connectivity`

**The scene.** A west-facing piston sits on a raised stone column with a stone block on top of it. A lever is attached to that upper block and does not touch the piston. The player flips the lever on, then off. A second scene repeats this with a sticky piston pushing a stone block.

**What must match the official game:**

- The piston extends (33:4 to 33:12, head 34:4) without direct power and retracts when the lever turns off.
- The sticky piston extends and pulls its stone back.
- The final arm after a fresh login.

**Mods that can break it:** A mod that changes how pistons check for power, or that removes quasi-connectivity.

## Piston block update pulse

Placing a redstone torch next to an unpowered piston starts one extension that leaves the pushed block behind.

`Behaviors.PISTON_BUD_UPDATE`, id `piston-bud-update`

**The scene.** A west-facing piston sits on a raised stone column with a stone block in front and no lever. The player places a redstone torch on top of that stone block. The piston starts to extend and then clears itself. The server saves and a new login reads the cells.

**What must match the official game:**

- The piston becomes a moving piston (36:4) and then a retracted piston (33:4) again.
- The head cell ends as air.
- The stone ends one block further west.
- The torch is gone.
- The result after a fresh login.

**Mods that can break it:** A mod that changes piston power checks, neighbor block updates, or moving piston blocks.

## Breaking an extended piston

Breaking an extended piston base removes its head and drops one piston item.

`Behaviors.PISTON_HEAD_BREAK`, id `piston-head-break`

**The scene.** A west-facing piston has stone in front and a side lever. The player extends it with the lever, then breaks the extended base with an iron pickaxe. The server saves and a new login reads the cells.

**What must match the official game:**

- The base cell becomes air.
- The head (34) becomes air.
- One piston item drops.
- The lever stays powered and the cells stay the same after a fresh login.

**Mods that can break it:** A mod that changes piston drops or the cleanup of a piston head when its base breaks.

## Wooden door toggle

Clicking a wooden door with an empty hand opens and closes both halves.

`Behaviors.WOODEN_DOOR_TOGGLE`, id `wooden-door-toggle`

**The scene.** A wooden door is placed on a raised stone support. The player clicks the lower half with an empty hand to open it, then again to close it. The server saves and a new login reads the door.

**What must match the official game:**

- Placement writes lower 64:0 and upper 64:8.
- Opening sets 64:4 and 64:12.
- Closing returns both halves to the placed metadata.
- The door after a fresh login.

**Not checked:**

- Iron doors, which do not open by hand.

**Mods that can break it:** A mod that changes door placement, door opening, or door metadata.

## Trapdoor toggle

Clicking a trapdoor opens and closes it while keeping its facing.

`Behaviors.TRAPDOOR_TOGGLE`, id `trapdoor-toggle`

**The scene.** Trapdoors are placed against the four side faces of a raised stone support. The player opens each one with an empty hand, then closes it. The server saves and a new login reads them.

**What must match the official game:**

- Each face gives its own closed metadata: south 1, north 0, east 3, west 2.
- Opening adds 4 (for example east 3 to 7).
- Closing returns to the placed value.
- The trapdoors after a fresh login.

**Mods that can break it:** A mod that changes trapdoor placement, opening, or metadata.

## Pressure plates

Standing on a stone or wooden pressure plate powers it, and stepping off releases it.

`Behaviors.PRESSURE_PLATE`, id `pressure-plate`

**The scene.** A wooden plate and a stone plate sit on neighboring raised stone supports. The player walks onto each plate, then off it. The server saves and a new login reads both plates.

**What must match the official game:**

- The wooden plate goes 72:0 to 72:1 and back.
- The stone plate goes 70:0 to 70:1 and back.
- Both plates are unpowered after a fresh login.

**Not checked:**

- Detector rails.
- Entities other than the player.
- Redstone devices the plate powers.

**Mods that can break it:** A mod that changes pressure plate detection, power state, or release timing.

## Lever and button states

A lever toggles on and off, and a stone button stays on for 20 ticks.

`Behaviors.REDSTONE_INPUT_STATE`, id `redstone-input-state`

**The scene.** A lever is on the east face of a raised stone column and a stone button on the east face of a pad to the south. The player flips the lever on and off with an empty hand, then presses the button and waits for it to release. The server saves and a new login reads both.

**What must match the official game:**

- The lever goes 69:1 to 69:9 to 69:1.
- The button goes 77:1 to 77:9 and back to 77:1 after the 20-tick stone button delay.
- Both are unpowered after a fresh login.

**Not checked:**

- Pressure plates.
- Redstone devices the inputs power.
- Wooden buttons.

**Mods that can break it:** A mod that changes lever or button behaviour, metadata, or the button delay.

## Repeater state

A repeater keeps its facing, steps its delay on each click, and switches state from a lever.

`Behaviors.REPEATER_STATE`, id `repeater-state`

**The scene.** A repeater is placed on a raised stone line while the player faces yaw 90. In one scene the player clicks it three times with an empty hand. In another, a floor lever at its input turns on, then off. Each scene saves and a new login reads the repeater.

**What must match the official game:**

- Placement gives facing metadata 3 (93:3).
- Each click steps the delay from 1 to 4 ticks, as metadata 3, 7, 11 and 15.
- The repeater becomes powered (94:3) while the lever is on and returns to 93:3 when it is off.
- The states after a fresh login.

**Mods that can break it:** A mod that changes repeater placement, delay steps, or repeater power.

## Powered and detector rails

A redstone torch powers a powered rail, and a minecart on a detector rail turns it on.

`Behaviors.RAIL_POWER`, id `rail-power`

**The scene.** A raised stone column holds a powered rail with a floor torch on a pad beside it. Two pads to the west hold a detector rail, out of the powered rail's reach. The player places a minecart on the detector rail. The server saves and a new login reads the rails.

**What must match the official game:**

- The powered rail gets its powered bit (27:0 to 27:8) next to the torch.
- A minecart entity spawns on the detector rail.
- The detector rail turns from 28:0 to 28:8 with the cart on it.
- The rails after a fresh login.

**Not checked:**

- Minecart speed-up on powered rails.

**Mods that can break it:** A mod that changes rail power, detector rail sensing, or minecart placement.

## Redstone torch inversion

Powering a redstone torch's block turns the torch off, and it relights once the power is gone.

`Behaviors.REDSTONE_TORCH_INVERSION`, id `redstone-torch-inversion`

**The scene.** A redstone torch is placed on the north face of a raised stone block, and a repeater powers that block. In a second scene a lever powers the block eight times within 100 ticks, then the world waits 400 ticks and a neighbor block update follows.

**What must match the official game:**

- The lit wall torch (76:4) becomes unlit (75:4) when its block is powered.
- After eight quick power cycles the torch burns out and stays unlit.
- After the 400-tick wait a neighbor update relights it.
- The final torch after a fresh login.

**Mods that can break it:** A mod that changes redstone torch inversion, burnout rules, or neighbor updates.

## Dispenser quasi-connectivity

A dispenser fires when the block above it is powered, with no power next to it.

`Behaviors.DISPENSER_QUASI_CONNECTIVITY`, id `dispenser-quasi-connectivity`

**The scene.** A west-facing dispenser on a raised stone column holds one cobblestone. A stone block sits on top of the dispenser with a floor lever on it, and nothing powers the dispenser's sides. The player flips the lever on.

**What must match the official game:**

- One power-on ejects the cobblestone as a dropped item.
- The dispenser ends empty.
- The lever's powered bit turns on.

**Not checked:**

- The lever's facing.

**Mods that can break it:** A mod that changes how dispensers check for power, or that removes quasi-connectivity.

## TNT priming

Flint and steel turns TNT into a primed entity that explodes with strength 4.

`Behaviors.TNT_PRIMING`, id `tnt-priming`

**The scene.** TNT sits on a raised stone column. The player uses flint and steel on it. After the fuse, it explodes. The server saves and a new login reads the area.

**What must match the official game:**

- The TNT block becomes a primed TNT entity.
- The explosion has strength 4 and destroys the stone support.
- The TNT cell and support stay air after a fresh login.

**Not checked:**

- The exact blast rays and number of destroyed cells.

**Mods that can break it:** A mod that changes TNT priming, the fuse, explosion strength, or which blocks explosions destroy.

## Dispenser projectiles

A powered dispenser shoots loaded snowballs and eggs as thrown projectiles.

`Behaviors.DISPENSER_PROJECTILE`, id `dispenser-projectile`

**The scene.** A west-facing dispenser on a raised stone column is loaded with a snowball, then an egg. A side lever is turned on twice.

**What must match the official game:**

- The snowball leaves as a snowball entity.
- The egg leaves as an egg entity.
- The dispenser ends empty.

**Mods that can break it:** A mod that changes what dispensers do with snowballs or eggs, or the projectile entities.

## Door and trapdoor toggle

A wooden door and a trapdoor both open and close by hand and keep their closed state.

`Behaviors.CLOSABLE_BLOCK_TOGGLE`, id `closable-block-toggle`

**The scene.** A wooden door stands on a raised stone support and a trapdoor sits on the support's east face. The player opens and closes each with an empty hand. The server saves and a new login reads both.

**What must match the official game:**

- The door halves go 64:0 and 64:8 to 64:4 and 64:12, then back.
- The trapdoor goes 96:3 to 96:7, then back.
- Both are closed after a fresh login.

**Mods that can break it:** A mod that changes door or trapdoor opening, or their metadata.

## Dispenser item eject

A powered dispenser throws out ordinary items as dropped items.

`Behaviors.DISPENSER_ITEM_EJECT`, id `dispenser-item-eject`

**The scene.** A west-facing dispenser on a raised stone column is loaded with cobblestone, then oak planks. A side lever is turned on twice.

**What must match the official game:**

- Each power-on ejects one stack as a dropped item: cobblestone first, then planks.
- The dispenser ends empty.

**Mods that can break it:** A mod that changes dispenser output, item selection, or the dispenser inventory.

## RS-NOR latch

Two cross-coupled redstone torches hold their set or reset state after the input turns off.

`Behaviors.REDSTONE_LATCH`, id `redstone-latch`

**The scene.** Two wall redstone torches on two stone blocks feed each other through a repeater and a dust line. One floor lever sets the latch and another resets it. The player turns SET on and off, logs in again, then turns RESET on and off.

**What must match the official game:**

- After SET, torch A is lit and torch B is unlit, and they stay that way when SET turns off.
- After RESET, torch A is unlit (75:4) and torch B is lit (76:3), and they stay that way.
- The reset pair after a fresh login.

**Mods that can break it:** A mod that changes redstone torch, repeater or wire timing, or update order.
