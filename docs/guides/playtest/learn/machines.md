---
title: "Machines: slots, tanks and energy"
description: Put items, fluids and energy into a machine by port name and check what comes out.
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
furnace.container().put(0, Blocks.IRON_ORE);
```

Prefer the slot's role:
it reads as the rule you check, and it survives a mod moving its slots around. Vanilla machines have typed
constants:

| Block | Constants |
| --- | --- |
| Furnace | `Furnace.INPUT`, `Furnace.FUEL`, `Furnace.OUTPUT` |
| Dispenser | `Dispenser.slot(0)` to `Dispenser.slot(8)` |
| Chest | `Chest.slot(0)` to `Chest.slot(26)` |

```java
test("coal smelts iron ore", game().run(ctx -> {
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);

    furnace.container().put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.IRON_ORE);

    expect(() -> furnace.container().get(Furnace.OUTPUT)).toBe(Items.IRON_INGOT).within(210);
}));
```

`get` returns the stack that is there now. To wait for one, pass a lambda, as here, so that each tick reads it again.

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
macerator.container().put(slot("input"), Blocks.IRON_ORE);
macerator.container().put(slot("upgrade", 1), item("examplemod:overclocker"));
```

A role with a list, like `upgrade`, takes an index from 0. A role that the block's map doesn't declare fails with
`examplemod:macerator has no slot "inpt"; slots: input, output, battery, upgrade`. Every key of the file is in the
[machine map reference](../../../reference/playtest/machine-map.md).

A mod's own Playtest [extension](../authoring/extensions.md) can ship the map together with typed constants, such as
`Macerator.INPUT`, so its users get completion in the IDE. Such a constant is an enum that implements `ContainerSlot`.

## Fill tanks and charge energy

Fluids, gases and energy are ports too. Name them in the machine map, then use them from the handle:

| Port | Write | Read |
| --- | --- | --- |
| Tank | `handle.tank("water").fill(Fluids.WATER, 1000)` | `handle.tank("water").amount()` |
| Gas tank | `handle.gas("hydrogen").fill(gas("examplemod:hydrogen"), 500)` | `handle.gas("hydrogen").amount()` |
| Energy | `handle.energy().charge(500)` | `handle.energy().stored()` |

Amounts are in the unit the mod uses: millibuckets for fluids, and the mod's own energy unit. `fill` and `charge` fail
when the machine has no room for all of it. A tank assertion reads like an inventory one:

```java
expect(boiler.tank("steam")).contains(fluid("examplemod:steam"), 500);
expect(boiler.tank("water")).isEmpty();
expect(boiler.energy()).hasStored(0);
```

`contains` passes with that amount or more, and `hasStored` needs the exact amount.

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
   or read the raw value with tileEntity().nbt(key).

 ❯ BoilerSpec.java:8
```

`tileEntity().nbt(key)` reads the block's saved data directly, and `tileEntity().put(key, value)` writes it. Both work
for any mod, but tie the test to the mod's field names.

### Write an adapter

An adapter for your own mod is a few lines over that saved data. Register it in an
[extension](../authoring/extensions.md):

```java title="src/playtest/java/example/ExampleEnergy.java"
package example;

import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.EnergyAdapter;
import org.lazuria.playtest.PlaytestExtension;
import org.lazuria.playtest.Registry;

public final class ExampleEnergy implements PlaytestExtension, EnergyAdapter {
    private static final int CAPACITY = 500;

    @Override public void register(Registry registry) {
        registry.energy(this);
    }

    @Override public boolean covers(BlockAt block) {
        return "ExampleMachine".equals(block.tileEntity().id());
    }

    @Override public int stored(BlockAt block, int port) {
        return (Integer) block.tileEntity().nbt("energy");
    }

    @Override public int charge(BlockAt block, int port, int amount) {
        int before = stored(block, port), taken = Math.min(amount, CAPACITY - before);
        block.tileEntity().put("energy", before + taken);
        return taken;
    }
}
```

`charge` returns how much went in. For tanks, implement `FluidAdapter` and register it with `registry.fluids(adapter)`
or, for gas tanks, `registry.gases(adapter)`.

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
            BlockAt boiler = ctx.place(block("examplemod:boiler")).at(8, 65, 8);
            boiler.tank("water").fill(Fluids.WATER, 1000);

            boiler.energy().charge(500);

            expect(boiler.tank("steam")).contains(fluid("examplemod:steam"), 500).within(200);
            expect(boiler.tank("water")).contains(Fluids.WATER, 500);
        }));
    }
}
```

When the steam never comes, the failure shows the tank and the tick it stopped at:

```playtest-output
 FAIL BoilerSpec > the boiler turns water into steam
 did not pass within 200 ticks: tank "steam" has too little examplemod:steam

 - Expected  at least 500 mB of examplemod:steam
 + Received  0 mB (water 1000 mB, energy 500)

 ❯ BoilerSpec.java:18

 Seed  173    Tick  200
```

## Next

- [Waiting for the game](ticking-the-game.md)
- [Machine map reference](../../../reference/playtest/machine-map.md)
