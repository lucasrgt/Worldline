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
[extensions](../authoring/extensions.md#ship-rotation-tables).

## Check across seeds with --verify

`--verify=n` runs every fixture test on `n` seeds and in all four rotations, whether or not the test asks for
`rotations(ALL)`:

```bash
./gradlew playtest --verify=5   # each fixture test on 5 seeds x 4 rotations
```

A sealed test ignores the seed, so it runs once per rotation. A failure names the seed and the rotation that broke
it:

```playtest-output
 × PumpLineSpec > the pump line fills the tank [seed 9031] [rot 180] 1.3s
```

Rerun only that case with its seed and its name:

```bash
./gradlew playtest --seed=9031 --name="fills the tank \[seed 9031\] \[rot 180\]" --verify=1
```

`--name` is a regular expression, so the brackets need a backslash.

## Seal the area

By default the fixture sits in the generated world, and nearby terrain, water and mobs can reach it. `sealed()`
places it in an empty world instead: only the fixture's blocks exist, no mob spawns on its own, and a write outside
the fixture's box fails the test:

```java
test("the pump never touches its neighbours", game().fixture("pump_line").sealed().run(ctx -> {
    ctx.tick(600);

    expect(ctx.rel(4, 1, 2)).toBe(block("examplemod:pipe"));
}));
```

```playtest-output
 FAIL PumpLineSpec > the pump never touches its neighbours
 write outside the sealed area

   examplemod:pump set b1.7.3:air at rel(9, 0, 2), outside 9 x 4 x 5
   at tick 412

 ❯ PumpLineSpec.java:3
```

## Next

- [Environments and batches](environments-and-batches.md)
- [Extensions](../authoring/extensions.md#ship-rotation-tables)
