---
title: Worlds and fixtures
description: Choose the seed, build the test world from a captured structure or from code, address blocks relative to it, run it in four rotations, seal it off and let it settle before the test.
status: draft
since: 2.0
order: 4
---

# Worlds and fixtures

Give each test the world it needs: a seed, and a fixture, which is a small structure Playtest builds before the test
starts. Fixtures turn a long list of `ctx.place` calls into one name you can review.

## Choose the seed

Every test gets a fresh world generated from its seed. Set it per test with `game().seed(n)`, or for the whole
project in `playtest.toml`:

```java
test("the village well is water", game().seed(42).run(ctx -> {
    expect(ctx.block(-120, 63, 88)).toBe(Blocks.WATER);
}));
```

```toml title="playtest.toml"
[runtime]
seed = 42
```

The default is 173. `ctx` is the [test context](../authoring/test-context.md), your handle to the running game. Write
the seed into tests that read generated terrain: the project default can change, the test should not.

## Capture a structure with playtest export

Build the structure in a normal Beta 1.7.3 world, note two opposite corners, and export it:

```bash
playtest export --world ~/.minecraft/saves/Lab --from 100 64 -20 --to 108 67 -16 --name pump_line
```

```text
 EXPORT  pump_line  9 x 4 x 5  180 blocks
 wrote src/playtest/fixtures/pump_line.fixture
```

The file is text: one line per block that is not air, with block entities such as chest contents. Commit it with your
specs and review its diff like code.

## Use a fixture

`game().fixture(name)` builds the fixture before the test. `ctx.rel(x, y, z)` returns the block handle that many
blocks from the fixture's lowest corner, so the test never depends on where Playtest placed it:

```java
test("the pump line fills the tank", game().fixture("pump_line").run(ctx -> {
    // Arrange
    BlockAt pump = ctx.rel(0, 1, 2);
    BlockAt tank = ctx.rel(8, 1, 2);
    given(pump).is(block("examplemod:pump"));

    // Act
    ctx.toggleLever(ctx.rel(0, 2, 1));

    // Assert
    expect(tank).toBe(block("examplemod:tank").meta(15)).within(200);
}));
```

Playtest places the fixture on flat ground at the same spot in every run. A missing file fails with
`fixture pump_line not found in src/playtest/fixtures`.

## Build a fixture in code

For a few blocks, write the fixture in Java instead of a file. `empty(x, y, z)` is an air box of that size, and
`place(…).at(handle)` places a block at a handle such as `ctx.rel(…)`:

```java
test("sand falls onto the floor", game().fixture(empty(3, 4, 3).floor(Blocks.STONE)).run(ctx -> {
    // Arrange
    BlockAt sand = ctx.place(Blocks.SAND).at(ctx.rel(1, 3, 1));

    // Act
    ctx.tick(10);

    // Assert
    expect(sand.offset(0, -2, 0)).toBe(Blocks.SAND);
}));
```

| Method | Builds |
| --- | --- |
| `empty(x, y, z)` | An air box of that size |
| `.floor(block)` | The bottom layer, at `rel(x, 0, z)` |
| `.walls(block)` | The four sides |
| `.set(x, y, z, block)` | One block, in relative coordinates |
| `.fill(x1, y1, z1, x2, y2, z2, block)` | A box, both corners included |

## Run every rotation

A machine that works facing north can break facing east. `rotations(ALL)` runs the test four times, with the fixture
turned 0, 90, 180 and 270 degrees, and `ctx.rel` turned with it. `ALL` is `Rotation.ALL`:

```java
test("the pump line fills the tank", game().fixture("pump_line").rotations(ALL).run(ctx -> {
    // ...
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

To check that every fixture test holds across seeds and rotations, run with `--verify`:

```bash
./gradlew playtest --verify=5   # each fixture test on 5 seeds x 4 rotations
```

A failure names the seed and the rotation that broke it, so you can rerun exactly that case.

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

## Let the fixture settle with setupTicks

Water flows, sand falls and redstone powers up in the first ticks after a structure is built. `setupTicks(n)` runs
`n` ticks before the test body, so the test starts from a settled world:

```java
test("the pump line is idle at rest", game().fixture("pump_line").setupTicks(40).run(ctx -> {
    expect(ctx.ticks()).toBe(0);
    expect(ctx.rel(8, 1, 2)).toBe(block("examplemod:tank"));
}));
```

`ctx.ticks()` counts from the end of the setup ticks, so time-aware assertions are not shifted by them.

## Next

- [Environments and batches](environments-and-batches.md)
- [World actions](world-actions.md)
