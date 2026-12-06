---
title: Waiting for the game
description: Move the game forward with tick and tickTo, wait for values with within and throughout, check a sequence of block states, check at the end or on every tick, and chain waits with sequences.
status: draft
since: 2.0
order: 3
---

# Waiting for the game

Move the game forward one tick at a time and assert on things that take time: a sapling growing, a furnace
finishing, a machine that must never overheat. A tick is one step of the game loop, 1/20 of a second in normal play.

## The game moves only when you tick it

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. Between your calls,
the game is stopped, and only the Act step moves it. `ctx.tick()` runs one tick and `ctx.tick(n)` runs `n`:

```java
test("water flows one block in 5 ticks", game().run(ctx -> {
    // Arrange
    BlockAt source = ctx.place(Blocks.FLOWING_WATER).at(8, 65, 8);

    // Act
    ctx.tick(5);

    // Assert
    expect(source.east()).toBe(Blocks.FLOWING_WATER.meta(1));
}));
```

With the same seed and the same calls, every run reaches the same state on every machine. A test that passes once
passes every time. What makes this hold, and what breaks it, is on [determinism](../workflow/determinism.md).

`ctx.ticks()` returns how many ticks the test has run. It starts at 0 when the body starts.

## Go to an exact tick with tickTo

`ctx.tickTo(t)` runs ticks until `ctx.ticks()` is `t`. Use it in the Act step when the exact tick is the behaviour,
such as how long a fuel burns, then assert as usual:

```java
test("a stick burns for 100 ticks", game().run(ctx -> {
    // Arrange
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
    furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Items.IRON_ORE);

    // Act
    ctx.tickTo(100);

    // Assert
    expect(furnace).toBe(Blocks.LIT_FURNACE);

    // Act
    ctx.tick();

    // Assert
    expect(furnace).toBe(Blocks.FURNACE);
}));
```

A tick that has already passed fails at the Act step with `tickTo(100): the test is already at tick 120`.
Assertions never move time, so each check reads the game exactly where the Act step left it.

**Deprecated:** `expect(…).toBe(…).atTick(t)` ticked inside the assertion. Write `ctx.tickTo(t)` followed by a plain
`expect` instead.

## Wait for a value with within

Exact tick counts make a test brittle when the tick isn't the point: if a tree grows at tick 1,903 today, a change in
your mod can move it to tick 1,950 without anything being wrong. `within(n)` is an explicit, bounded wait: add it
after the matcher, and Playtest ticks until the assertion passes, up to `n` ticks:

```java
test("a sapling grows into a tree", game().seed(173).run(ctx -> {
    // Arrange
    BlockAt sapling = ctx.place(Blocks.SAPLING).at(8, 65, 8);

    // Assert
    expect(sapling).toBe(Blocks.LOG).within(2400);
}));
```

A block handle reads the world each time it is checked, so the same `sapling` is read again after every tick. The
check runs before the first tick and after each one, and the test goes on from the tick where it passed. `within`,
`throughout` and `toPassThrough` are the only assertions that tick, and their names say so. `toChange().when(action)`
is the one assertion that runs an action, written in the call; see
[check that an action changes a value](using-matchers.md#check-that-an-action-changes-a-value). Every other
assertion checks once, at once. When it never passes, the failure shows the last value:

```playtest-output
 FAIL SaplingSpec > a sapling grows into a tree
 did not pass within 2400 ticks

 - Expected  b1.7.3:log [17:0]
 + Received  b1.7.3:sapling [6:8] at tick 2400

 ❯ SaplingSpec.java:7

 Seed  173    Tick  2400
```

## Check every tick with throughout

`throughout(n)` ticks `n` times and checks after every tick. The failure names the first tick that broke the rule,
which is where to start looking:

```java
test("the reactor never melts its casing", game().run(ctx -> {
    // Arrange
    BlockAt reactor = ctx.place(block("examplemod:reactor")).at(8, 65, 8);

    // Assert
    expect(reactor.above()).toBe(block("examplemod:casing")).throughout(1200);
}));
```

```playtest-output
 FAIL ReactorSpec > the reactor never melts its casing
 broke at tick 731 of 1200

 - Expected  examplemod:casing
 + Received  b1.7.3:lava [10:0]

 ❯ ReactorSpec.java:7

 Seed  173    Tick  731
```

## Check a sequence of states

In Beta 1.7.3, some blocks change their id when their state changes: a furnace is block 61 when cold and 62 while it
burns, and goes back to 61 when the fuel runs out. Redstone ore, redstone torches and repeaters work the same way.
`toPassThrough` checks that a block shows each state in order:

```java
test("a stick burns out", game().run(ctx -> {
    // Arrange
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);

    // Act
    furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Items.IRON_ORE);

    // Assert
    expect(furnace).toPassThrough(Blocks.FURNACE, Blocks.LIT_FURNACE, Blocks.FURNACE).within(200);
}));
```

A state may last any number of ticks, and the check passes on the tick the last state appears. A block that is none
of the listed states in between fails at once. When the block gets stuck, the failure lists the tick each state was
reached and where it stopped:

```playtest-output
 FAIL FurnaceSpec > a stick burns out
 did not pass through every state within 200 ticks

   b1.7.3:furnace [61:0]      tick 0
   b1.7.3:lit_furnace [62:0]  tick 1
   b1.7.3:furnace [61:0]      stayed b1.7.3:lit_furnace from tick 1 to 200, expected b1.7.3:furnace

 ❯ FurnaceSpec.java:10

 Seed  173    Tick  200
```

## Check at the end or on every tick

`expectAtEnd` checks once, when the test body returns, however many ticks it ran. A value that is not a handle, such
as this list of item entities, goes in a lambda so it is read at the end:

```java
test("the vacuum leaves no items on the ground", game().run(ctx -> {
    expectAtEnd(() -> ctx.entities(Entities.ITEM)).toBeEmpty();
    BlockAt vacuum = ctx.place(block("examplemod:vacuum")).at(8, 65, 8);
    ctx.spawnItem(Items.COAL, 3, vacuum.offset(2, 0, 0));
    ctx.tick(100);
}));
```

`ctx.onEachTick` runs a check after every tick from then on, including the ticks that `tickTo`, `within` and
`throughout` run. Use it for rules that hold for the whole test:

```java
ctx.onEachTick(() -> expect(ctx.player()).hasHealth(20));
```

A failure in either names the tick, like `throughout`.

## Chain waits with a sequence

A sequence is a list of steps that run in order, each one after the last has finished. It suits machines that move
through stages:

```java
test("the door opens and closes", game().run(ctx -> {
    // Arrange
    BlockAt door = ctx.place(Blocks.IRON_DOOR).at(8, 65, 8);
    BlockAt lever = ctx.place(Blocks.LEVER).meta(1).at(7, 65, 8);

    // Act
    ctx.sequence()
        .run(() -> ctx.toggleLever(lever))
        .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR.meta(4)), 5)
        .idle(20)
        .run(() -> ctx.toggleLever(lever))
        .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR), 5);
}));
```

| Step | Does |
| --- | --- |
| `run(action)` | Runs the action without ticking |
| `idle(n)` | Ticks `n` times |
| `waitUntil(check, max)` | Ticks until the check passes, up to `max` ticks |
| `thenExpect(check)` | Checks once, without ticking |

Each step runs as soon as you chain it. When one fails, the failure names it:

```playtest-output
 FAIL DoorSpec > the door opens and closes
 step 5 of 5 (waitUntil) did not pass within 5 ticks

 - Expected  b1.7.3:iron_door [71:0]
 + Received  b1.7.3:iron_door [71:4] at tick 27

 ❯ DoorSpec.java:16
```

## Next

- [State machines and model testing](state-machines.md)
- [Determinism](../workflow/determinism.md)
