---
title: Rotations and sealed areas
description: Run a fixture test in four rotations, check it across seeds, and run it alone in an empty world.
status: draft
since: 2.0
order: 20
---

# Rotations and sealed areas

Catch the bugs a single fixture run hides: a machine that only works facing north, or one that touches blocks outside
its own area. Both build on [fixtures](worlds-and-fixtures.md).

## Run every rotation

`rotations(ALL)` runs the test four times, with the fixture turned 0, 90, 180 and 270 degrees, and `ctx.rel` turned
with it. `ALL` is `Rotation.ALL`:

```java
test("the pump line fills the tank", game().fixture("pump_line").rotations(ALL).run(ctx -> {
    ctx.toggleLever(ctx.rel(0, 2, 1));

    expect(ctx.rel(8, 1, 2)).toBe(block("examplemod:tank").meta(15)).within(200);
}));
```

```playtest-output
 ✓ PumpLineSpec > the pump line fills the tank [rot 0] 1.1s
 ✓ PumpLineSpec > the pump line fills the tank [rot 90] 1.1s
 × PumpLineSpec > the pump line fills the tank [rot 180] 1.3s
 ✓ PumpLineSpec > the pump line fills the tank [rot 270] 1.0s
```

Vanilla blocks that face a direction in their metadata, such as stairs, torches, doors and repeaters, are turned with
the fixture. A mod block is turned only when its mod ships a rotation table; see
[extensions](../authoring/extensions.md#ship-rotation-tables). What the test itself places is not turned:
`ctx.place(block).facing(...)` keeps its compass direction in every rotation. For chosen turns, name them:
`rotations(Rotation.NONE, Rotation.HALF)`.

## Check across seeds with --verify

`--verify=n` runs every fixture test on `n` seeds and in all four rotations, whether or not the test asks for
`rotations(ALL)`:

```bash
./gradlew playtest --verify=5   # each fixture test on 5 seeds x 4 rotations
```

The first seed is the run's own, and the others are drawn from it, so the same command checks the same seeds. A sealed
test ignores the seed and a test that sets its own keeps it, so both run once per rotation. A failure names the seed and
the rotation that broke it:

```playtest-output
 × PumpLineSpec > the pump line fills the tank [seed 9031] [rot 180] 1.3s
```

Rerun only that case with its seed and its name:

```bash
./gradlew playtest --seed=9031 --name="fills the tank \[seed 9031\] \[rot 180\]" --verify=1
```

`--name` is a regular expression, so the brackets need a backslash.

## Seal the area

By default the fixture stands on flat stone, which it can spill onto, burn or push. `sealed()` places it in an empty
world instead: besides the fixture there is only the block the player stands on, and a block that appears outside the
fixture's box fails the test:

```java
test("the pump never touches its neighbours", game().fixture("pump_line").sealed().run(ctx -> {
    ctx.tick(600);

    expect(ctx.rel(4, 1, 2)).toBe(block("examplemod:pipe"));
}));
```

```playtest-output
 FAIL PumpLineSpec > the pump never touches its neighbours
 write outside the sealed area: b1.7.3:flowing_water [8:1] at rel(9, 0, 2), at tick 412

 - Expected  nothing outside 9 x 4 x 5
 + Received  rel(9, 0, 2)

 ❯ PumpLineSpec.java:3
```

The check runs after every tick, so the message has the tick the block appeared in. Worlds are peaceful unless the test
sets a difficulty, so no monster lives long enough to matter.

## Next

- [Environments and batches](environments-and-batches.md)
- [Extensions](../authoring/extensions.md#ship-rotation-tables)
