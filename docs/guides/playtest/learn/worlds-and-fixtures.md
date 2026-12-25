---
title: Worlds and fixtures
description: Choose the seed and build the structure each test starts from.
status: draft
since: 2.0
order: 6
---

# Worlds and fixtures

Give each test the world it needs: a seed, and a fixture, which is a small structure Playtest builds before the test
starts. Fixtures turn a long list of `ctx.place` calls into one name you can review.

## Choose the world

Every test gets a fresh world. By default it is flat stone whose top layer is at `y = 64`, over bedrock, so a test
sees only the blocks it places. `game().worldgen()` starts in the terrain that Beta 1.7.3 generates from the seed,
with its trees, ores, caves and lakes:

```java
test("this chunk has coal", game().seed(42).worldgen().run(ctx -> {
    expect(ctx.chunk(0, 0)).toContain(Blocks.COAL_ORE, 50);
    expect(ctx.chunk(0, 0).count(Blocks.DIAMOND_ORE, 17, 127)).toBe(0);
    expect(ctx.block(8, 0, 8)).toBe(Blocks.BEDROCK);
}));
```

In generated terrain the player stands on the surface at x 0 and z 0. The game itself picks a random patch of sand,
which a test could not repeat. `ctx.chunk(x, z)` takes chunk coordinates, which are block coordinates divided by 16,
and loads the chunk with its neighbours, because trees and ores reach across the border:

| Method | Returns |
| --- | --- |
| `count(block)` | How many blocks of the kind the chunk holds |
| `count(block, lowest, highest)` | The same between two heights, both included |
| `blocks()` | Every kind and its count, by key; use it with `toMatchSnapshot` |
| `biome()` | The biome in the middle of the chunk, such as `Forest` |

Generating the terrain takes a few seconds, so such a test has 60,000 ms unless `timeout(ms)` says otherwise.

## Choose the seed

Set the seed per test with `game().seed(n)`, or for the whole project in `playtest.toml`:

```toml title="playtest.toml"
[runtime]
seed = 42             # a number
# seed = "gargamel"   # text needs quotes
```

A text seed works like the Create World screen in Beta 1.7.3: text that isn't a number becomes the seed through
Java's `String.hashCode()`, so `"gargamel"` gives the same world as typing it in the game. Quoted text that is a
whole number is read as that number, so `"42"` equals `42`:

```java
test("the gargamel world has a bedrock floor", game().seed("gargamel").worldgen().run(ctx -> {
    expect(ctx.block(8, 0, 8)).toBe(Blocks.BEDROCK);
}));
```

The default is 173.

> [!TIP]
> Write the seed into tests that read generated terrain: the project default can change, the test should not.

## Capture a structure with playtest export

Build the structure in a normal Beta 1.7.3 world, note two opposite corners, and export it:

```bash
playtest export --world ~/.minecraft/saves/Lab --from 100 64 -20 --to 108 67 -16 --name pump_line \
    --block 200=examplemod:pump --block 201=examplemod:tank
```

```playtest-output
 EXPORT  pump_line  9 x 4 x 5  61 blocks
 wrote src/playtest/fixtures/pump_line.fixture
```

Beta 1.7.3 saves a block as a number and nothing else, so name each mod block in the box with `--block ID=KEY`. A block
that has no name stops the export with its number and position, and nothing is written. The export only reads the world,
and it writes over a fixture of the same name. Leave the world in the game first, so that all of it is saved.

The file is text, one line per block that is not air: its position from the lowest corner, the block, and the block
entity data such as chest contents. Commit it with your specs and review its diff like code:

```playtest-fixture title="src/playtest/fixtures/pump_line.fixture"
# pump_line 9 x 4 x 5
0 0 0  b1.7.3:stone
0 1 2  examplemod:pump
0 2 1  b1.7.3:lever:1
3 1 0  b1.7.3:chest  {Items: [{Slot: 0, id: 263, Count: 16}]}
8 1 2  examplemod:tank
```

### Read a fixture line

Each line after the header is one block. Take the chest line:

```playtest-fixture
3 1 0  b1.7.3:chest  {Items: [{Slot: 0, id: 263, Count: 16}]}
```

| Part | Example | Meaning |
| --- | --- | --- |
| `x y z` | `3 1 0` | Position from the fixture's lowest corner, y up |
| `namespace:block` | `b1.7.3:chest` | The block: `b1.7.3:` for vanilla, your mod id for yours |
| `:meta` | `:1` | Optional, 0 when left out; its meaning depends on the block, such as a lever's direction or a wool colour |
| `{…}` | `{Items: [...]}` | Optional block entity data written like the game's NBT: chest items, furnace contents and burn time, sign text |

The first line, `# pump_line 9 x 4 x 5`, names the fixture and gives its size along x, y and z. Air is never written:
a position with no line is air. A fixture holds blocks only, so `playtest export` leaves mobs, dropped items and
minecarts out; spawn them in the test with `ctx.spawn` and `ctx.spawnItem`. Every rule and block entity key is in
the [fixture file reference](../../../reference/playtest/api-reference/file-formats.md#fixture-files).

## Use a fixture

`game().fixture(name)` builds the fixture before the test. `ctx.rel(x, y, z)` returns the block handle that many
blocks from the fixture's lowest corner:

```java
test("the pump line fills the tank", game().fixture("pump_line").run(ctx -> {
    BlockAt pump = ctx.rel(0, 1, 2);
    BlockAt tank = ctx.rel(8, 1, 2);
    given(pump).is(block("examplemod:pump"));

    ctx.toggleLever(ctx.rel(0, 2, 1));

    expect(tank).toBe(block("examplemod:tank").meta(15)).within(200);
}));
```

<!-- diagram: fixture-rel -->

_Positions count from the fixture's lowest corner, wherever the fixture is placed in the world._

Playtest places the fixture on flat ground at the same spot in every run, in front of the player. All of its blocks
stand before any of them reacts, as if the world had been saved with it. A missing file fails with
`fixture pump_line not found in src/playtest/fixtures`, and a wrong line with its number, such as `pump_line.fixture:4`.
A fixture needs flat ground, so it can't be combined with `worldgen()`.

> [!WARNING]
> Address a fixture only through `ctx.rel`, never with world coordinates: a rotated or sealed fixture lands
> elsewhere.

Nothing needs tearing down after a fixture: the next test gets a fresh world.

## Build a fixture in code

For a few blocks, write the fixture in Java instead of a file. `empty(x, y, z)` is an air box of that size:

```java
test("sand falls onto the floor", game().fixture(empty(3, 4, 3).floor(Blocks.STONE)).run(ctx -> {
    BlockAt sand = ctx.place(Blocks.SAND).at(ctx.rel(1, 3, 1));

    ctx.tick(10);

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
| `.contents(x, y, z, c -> …)` | Fills the container at that position, with the same `put` calls as `container()` |

```java
empty(3, 2, 3)
    .set(1, 0, 1, Blocks.FURNACE)
    .contents(1, 0, 1, c -> c.put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.IRON_ORE));
```

## Name a fixture once

A fixture built in code and used by several tests gets a name. Declare it once in `define()`, like an
[environment](environments-and-batches.md#declare-an-environment), then use the name as you would a file's:

```java
@Override protected void define() {
    fixture("pump_on_water", empty(1, 2, 1).set(0, 0, 0, Blocks.WATER).set(0, 1, 0, block("examplemod:pump")));

    test("fills a bucket", game().fixture("pump_on_water").run(ctx -> {
        ctx.useBlock(ctx.rel(0, 1, 0), Items.BUCKET);

        expect(ctx.player()).holds(Items.WATER_BUCKET);
    }));
}
```

A name declared in Java and as a file fails with `fixture pump_on_water is declared twice`.

## Give a whole group the same world

`describe` takes a game as its second argument, so every test in it starts from the same seed and fixture. Its tests
take `ctx -> { … }` without `game().run`, and each still gets a fresh world:

```java
describe("pump", game().fixture("pump_on_water"), () -> {
    test("fills a bucket", ctx -> {
        ctx.useBlock(ctx.rel(0, 1, 0), Items.BUCKET);

        expect(ctx.player()).holds(Items.WATER_BUCKET);
    });

    test("keeps a full bucket full", ctx -> {
        ctx.useBlock(ctx.rel(0, 1, 0), Items.WATER_BUCKET);

        expect(ctx.player()).holds(Items.WATER_BUCKET);
    });
});
```

> [!NOTE]
> To share one world between tests instead, use a [batch](environments-and-batches.md#share-a-world-with-a-batch).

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

- [Rotations and sealed areas](rotations-and-sealed-areas.md): run a fixture in four rotations, or alone in an empty
  world
- [Test context](../authoring/test-context.md)
