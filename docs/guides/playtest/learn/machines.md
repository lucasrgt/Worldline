---
title: "Machines: slots, tanks and energy"
description: Fill and read a machine's item slots by number or by role, name a mod machine's slots in a machine map, fill tanks, charge energy, and know which adapter reads a mod's ports.
status: draft
since: 2.0
order: 2
---

# Machines: slots, tanks and energy

Put items, fluids and energy into a machine and check what comes out. Every port has a name, so a test says "the input
slot" and "the steam tank" instead of slot 0 and tank 1.

## Use slots by number or by role

`container()` on a block handle gives the machine's item slots. A slot number always works:

```java
BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
furnace.container().put(0, Items.IRON_ORE);
```

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. Prefer the slot's role:
it reads as the rule you check, and it survives a mod moving its slots around. Vanilla machines have typed
constants:

| Block | Constants |
| --- | --- |
| Furnace | `Furnace.INPUT`, `Furnace.FUEL`, `Furnace.OUTPUT` |
| Dispenser | `Dispenser.slot(0)` to `Dispenser.slot(8)` |
| Chest | `Chest.slot(0)` to `Chest.slot(26)` |

```java
test("a stick smelts iron ore", game().run(ctx -> {
    // Arrange
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);

    // Act
    furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Items.IRON_ORE);

    // Assert
    expect(furnace.container().get(Furnace.OUTPUT)).toBe(Items.IRON_INGOT).within(400);
}));
```

## Name a mod's slots

A mod machine's slots get their roles from a machine map: one TOML file per machine in `src/playtest/machines/`, named
`<mod>-<machine>.toml`:

```toml title="src/playtest/machines/examplemod-macerator.toml"
block = "examplemod:macerator"

[slots]
input = 0
output = 1
battery = 2
upgrade = [3, 4, 5]
```

`slot("input")` then names the role in any test:

```java
BlockAt macerator = ctx.place(block("examplemod:macerator")).at(8, 65, 8);
macerator.container().put(slot("input"), Items.IRON_ORE);
macerator.container().put(slot("upgrade", 1), item("examplemod:overclocker"));
```

A role with a list, like `upgrade`, takes an index from 0. A role that the block's map doesn't declare fails with
`examplemod:macerator has no slot "inpt"; slots: input, output, battery, upgrade`. Every key of the file is in the
[machine map reference](../../../reference/playtest/machine-map.md).

A mod's own Playtest [extension](../authoring/extensions.md) can ship the map together with typed constants, such as
`Macerator.INPUT`, so its users get completion in the IDE.

## Fill tanks and charge energy

Fluids, gases and energy are ports too. Name them in the machine map, then use them from the handle:

| Port | Write | Read |
| --- | --- | --- |
| Tank | `handle.tank("water").fill(Fluids.WATER, 1000)` | `handle.tank("water").amount()` |
| Gas tank | `handle.gas("hydrogen").fill(gas("examplemod:hydrogen"), 500)` | `handle.gas("hydrogen").amount()` |
| Energy | `handle.energy().charge(500)` | `handle.energy().stored()` |

Amounts are in the unit the mod uses: millibuckets for fluids, and the mod's own energy unit. A tank assertion reads
like an inventory one:

```java
expect(boiler.tank("steam")).contains(fluid("examplemod:steam"), 500);
expect(boiler.energy()).hasStored(0);
```

## Know which adapter reads the ports

Beta 1.7.3 has no standard fluid or energy API: each mod brings its own. Playtest reads tanks and energy through an
adapter for that API, published as an [extension](../authoring/extensions.md) and listed in `playtest.toml`:

```toml title="playtest.toml"
extensions = [
  "org.example:energy-api-adapter:1.0.0",
  "org.example:liquids-api-adapter:1.0.0",
]
```

An adapter knows one mod's energy API or liquids API, and works for every machine built on it. When no adapter
covers a block, the port fails with the way out:

```playtest-output
 FAIL BoilerSpec > the boiler turns water into steam
 no energy adapter for examplemod:boiler

   Add an adapter for its energy API to extensions in playtest.toml,
   or read the raw value with boiler.tileEntity().nbt("Energy").

 ❯ BoilerSpec.java:8
```

`tileEntity().nbt(key)` reads the block's saved data directly. It works for any mod, but ties the test to the mod's
field names.

## A complete example: a boiler

The `examplemod` boiler takes water and energy and makes steam. Its machine map:

```toml title="src/playtest/machines/examplemod-boiler.toml"
block = "examplemod:boiler"

[tanks]
water = 0
steam = 1

[energy]
port = 0
```

The test fills it, charges it and waits for steam:

```java title="src/playtest/java/example/BoilerSpec.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.PlaytestSpec;
import org.lazuria.playtest.vanilla.Fluids;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class BoilerSpec extends PlaytestSpec {
    @Override protected void define() {
        test("the boiler turns water into steam", game().run(ctx -> {
            // Arrange
            BlockAt boiler = ctx.place(block("examplemod:boiler")).at(8, 65, 8);
            boiler.tank("water").fill(Fluids.WATER, 1000);

            // Act
            boiler.energy().charge(500);

            // Assert
            expect(boiler.tank("steam")).contains(fluid("examplemod:steam"), 500).within(200);
            expect(boiler.tank("water")).contains(Fluids.WATER, 500);
        }));
    }
}
```

When the steam never comes, the failure shows the tank and the tick it stopped at:

```playtest-output
 FAIL BoilerSpec > the boiler turns water into steam
 did not pass within 200 ticks

 - Expected  at least 500 mB of examplemod:steam in tank "steam"
 + Received  0 mB at tick 200 (water 1000 mB, energy 500)

 ❯ BoilerSpec.java:18

 Seed  173    Tick  200
```

## Next

- [Waiting for the game](ticking-the-game.md)
- [Machine map reference](../../../reference/playtest/machine-map.md)
