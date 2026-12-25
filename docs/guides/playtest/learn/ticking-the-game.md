---
title: Waiting for the game
description: Move the game forward tick by tick and wait, with a bound, for things that take time.
status: draft
since: 2.0
order: 3
---

# Waiting for the game

Move the game forward one tick at a time and assert on things that take time: a sapling growing, a furnace
finishing, a machine that must never overheat. A tick is one step of the game loop, 1/20 of a second in normal play.

## Run ticks

### The game moves only when you tick it

Between two lines of a test the game is stopped. `ctx.tick()` runs one tick and `ctx.tick(n)` runs `n`:

```java
test("water flows one block in 5 ticks", game().run(ctx -> {
    BlockAt source = ctx.place(Blocks.FLOWING_WATER).at(8, 65, 8);

    ctx.tick(5);

    expect(source.east()).toBe(Blocks.FLOWING_WATER.meta(1));
}));
```

<!-- figure -->
![Tick 0: a water source on a stone floor](/media/playtest/ticking-water-tick-0.png "Tick 0")
![Tick 5: water on the blocks around the source, east included](/media/playtest/ticking-water-tick-5.png "Tick 5")

_Tick 0 and tick 5: the water reached the next block._

`source.east()` is the block next to `source` on the east side. `ctx.ticks()` returns how many ticks the test has
run, starting at 0.

> [!NOTE]
> The game's clock is always simulated: it moves 50 milliseconds per tick, never with the wall clock.

### Tick before you check

An action changes the world now, but what follows from it, such as water spreading or a machine starting, happens
on later ticks. Checking right after the action reads the world before any of that:

```java
BlockAt source = ctx.place(Blocks.FLOWING_WATER).at(8, 65, 8);

expect(source.east()).toBe(Blocks.FLOWING_WATER.meta(1));              // fails: no tick has run
expect(source.east()).toBe(Blocks.FLOWING_WATER.meta(1)).within(5);    // passes when the water arrives
```

With [auto-tick](#let-playtest-tick-for-you) on, the first check waits for the water too.

### Go to an exact tick with tickTo

`ctx.tickTo(t)` runs ticks until `ctx.ticks()` is `t`. Use it when the exact tick is the behaviour, such as how
long a fuel burns:

```java
test("a stick burns for 100 ticks", game().run(ctx -> {
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
    furnace.container().put(Furnace.FUEL, Items.STICK).put(Furnace.INPUT, Blocks.IRON_ORE);

    ctx.tickTo(100);
    expect(furnace).toBe(Blocks.LIT_FURNACE);

    ctx.tick();
    expect(furnace).toBe(Blocks.FURNACE);
}));
```

<!-- figure -->
![Tick 0: a cold furnace](/media/playtest/ticking-furnace-tick-0.png "Tick 0")
![Tick 1: the furnace lit](/media/playtest/ticking-furnace-tick-1.png "Tick 1")
![Tick 120: the furnace cold again](/media/playtest/ticking-furnace-tick-120.png "Tick 120")

_Cold at tick 0, lit from tick 1, and cold again once the stick burns out after tick 100. The frame is from tick
120, which shows the same blocks as tick 101._

A tick that has already passed fails with `tick 100 is in the past; the test is at tick 120`.

### What moves the game

Only these calls run ticks. Everything else, every other assertion included, reads the game once, where it is now:

| Call | Ticks |
| --- | --- |
| `ctx.tick(n)` | `n` times |
| `ctx.tickTo(t)` | until the test is at tick `t` |
| `.within(n)` | until the assertion passes, up to `n` |
| `.throughout(n)` | `n` times, checking after each |
| `ctx.sequence()` | each step ticks as it says |
| `ctx.input()` | key, mouse and screen waits tick as listed in [Client input](client-input.md) |

## Let Playtest tick for you

In auto mode, a game assertion ticks until it passes, as if it ended in `.within(n)`, so a test can say what should
happen without counting ticks. It is off by default. The settings for a test, a block, an action and one assertion
work today; the ones for a project and a group are planned for 2.0, when `playtestInit` turns auto-tick on for new
projects with `auto_tick = 200`.

### Choose where auto-tick applies

The innermost setting wins:

| Level | How | Use |
| --- | --- | --- |
| Project | `auto_tick = 200` | In `playtest.toml`: the default bound, in ticks, for every assertion |
| Group | `describe("…", game().autoTick(), …)` | One whole feature in auto mode |
| Test | `game().autoTick()` | One test, up to 200 ticks; `autoTick(n)` sets its bound, `manualTick()` turns it off |
| Block | `ctx.autoTick(() -> { … })` | Only part of a test |
| Action | `ctx.settle()` | Ticks until the world stops changing |
| Assertion | `.now()` | One line checks at once; `.within(n)` sets its own wait |

```java
test("a sapling grows", game().seed(173).autoTick(2400).run(ctx -> {
    BlockAt sapling = ctx.place(Blocks.SAPLING).at(8, 65, 8);

    expect(sapling).toBe(Blocks.LOG);
}));
```

The ticks are the same on every run, so the test stays deterministic. An assertion that never passes fails after the
bound, with the same failure as `within`.

`notTo…` assertions never wait: they check once, because waiting until something is not there would hide the bug.
For "this never happens", use [`throughout`](#check-every-tick-with-throughout).

### Settle the world

`ctx.settle()` ticks until the world stops changing: no scheduled block ticks pending, fluids still, no piston
moving and no block falling. It returns the number of ticks it took. Random ticks, such as crops growing or fire spreading, don't count, or nothing would
ever settle:

```java
test("the lever opens the door", game().run(ctx -> {
    BlockAt door = ctx.place(Blocks.IRON_DOOR).at(8, 65, 8);
    BlockAt lever = ctx.place(Blocks.LEVER).meta(5).at(7, 65, 8);

    ctx.toggleLever(lever);
    ctx.settle();

    expect(door).toBe(Blocks.IRON_DOOR.meta(4));
}));
```

`settle` waits up to the auto-tick bound, or 200 ticks; `settle(n)` sets it. A world still moving after the bound
fails the test and names what was moving. A machine that works in its tile entity, such as a furnace, doesn't count as
moving: wait for its result with `within`.

## Wait for a condition

### Wait for a value with within

Exact tick counts make a test brittle when the tick isn't the point: a change in your mod can move a tree from tick
1,903 to tick 1,950 without anything being wrong. Add `within(n)` after the matcher, and Playtest ticks until the
assertion passes, up to `n` ticks:

```java
test("a sapling grows into a tree", game().seed(173).run(ctx -> {
    BlockAt sapling = ctx.place(Blocks.SAPLING).at(8, 65, 8);

    expect(sapling).toBe(Blocks.LOG).within(2400);
}));
```

The check runs before the first tick and after each one, and the test goes on from the tick where it passed. When
it never passes, the failure shows the last value:

```playtest-output
 × a sapling grows into a tree
   org.lazuria.playtest.WorldlineAssertionError: did not pass within 2400 ticks: block at (8, 65, 8) is not
   b1.7.3:log at tick 2400
   Expected  b1.7.3:log
   Received  b1.7.3:sapling [6:8]
   Source  SaplingSpec.java:7
   Seed  173
```

### Wait on a handle or a lambda

`within` reads its value again after every tick. A block handle such as `sapling` does that on its own. Any other
value is read once, so wrap it in a lambda:

```java
expect(ctx.entities(Entities.ITEM)).toBeEmpty();                     // read once: within does not compile here
expect(() -> ctx.entities(Entities.ITEM)).toBeEmpty().within(100);   // read after every tick
```

Blocks, regions, the player, the inventory, entities, `ctx.droppedItems()`, `ctx.sounds()` and `ctx.chunk(x, z)` are
handles.

> [!TIP]
> `notTo…` matchers can't take `within`: they fail with `a check that something is not there cannot wait: use
> throughout(100)`.

### Check every tick with throughout

`throughout(n)` checks before the first tick and after each of the `n` ticks. The failure names the first tick that
broke the rule, which is where to start looking:

```java
test("the reactor never melts its casing", game().run(ctx -> {
    BlockAt reactor = ctx.place(block("examplemod:reactor")).at(8, 65, 8);

    expect(reactor.above()).toBe(block("examplemod:casing")).throughout(1200);
}));
```

```playtest-output
 × the reactor never melts its casing
   org.lazuria.playtest.WorldlineAssertionError: broke at tick 731 of 1200: block at (8, 66, 8) is not
   examplemod:casing at tick 731
   Expected  examplemod:casing
   Received  b1.7.3:lava [10:0]
   Source  ReactorSpec.java:7
   Seed  173
```

### Check a sequence of states

In Beta 1.7.3, some blocks change their id when their state changes: a furnace is block 61 when cold and 62 while it
burns. Redstone ore, redstone torches and repeaters work the same way. `toPassThrough` checks that a block shows each
state in order:

```java
test("peat burns out", game().run(ctx -> {
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(8, 65, 8);
    furnace.container().put(Furnace.FUEL, item("examplemod:peat")).put(Furnace.INPUT, Blocks.IRON_ORE);

    expect(furnace).toPassThrough(Blocks.FURNACE, Blocks.LIT_FURNACE, Blocks.FURNACE).within(400);
}));
```

The first state is the one the block is in now. A state may last any number of ticks, and the check passes on the tick
the last state appears. A block that is none
of the listed states in between fails at once. When the block gets stuck, the failure lists the tick each state was
reached:

```playtest-output
 × peat burns out
   org.lazuria.playtest.WorldlineAssertionError: did not pass within 400 ticks: block at (8, 65, 8) did not pass
   through every state
   Expected  b1.7.3:furnace at tick 0, b1.7.3:lit_furnace at tick 1, b1.7.3:furnace
   Received  b1.7.3:furnace at tick 0, b1.7.3:lit_furnace at tick 1, then not b1.7.3:furnace
   Source  FurnaceSpec.java:10
   Seed  173
```

## Check across the whole test

### Check once at the end

`expectAtEnd` checks once, when the test body returns, however many ticks it ran. Give it a lambda so the value is
read at the end:

```java
test("the vacuum leaves no items on the ground", game().run(ctx -> {
    expectAtEnd(() -> ctx.entities(Entities.ITEM)).toBeEmpty();
    BlockAt vacuum = ctx.place(block("examplemod:vacuum")).at(8, 65, 8);
    ctx.spawnItem(Items.COAL).count(3).at(vacuum.offset(2, 0, 0));
    ctx.tick(100);
}));
```

### Check a rule on every tick

`ctx.onEachTick` runs a check after every tick until the test ends, including the ticks that `tickTo`, `within` and
`throughout` run:

```java
ctx.onEachTick(() -> expect(ctx.player()).hasHealth(20));
ctx.tick(300);
```

```playtest-output
 × the player takes no damage
   org.lazuria.playtest.WorldlineAssertionError: onEachTick broke at tick 212: player has another health
   Expected  health 20
   Received  health 17
   Source  PlayerSpec.java:5
   Seed  173
```

## Chain waits with a sequence

A sequence numbers its steps, so a failure says which stage of a machine broke. For one or two waits, plain `tick`
and `within` calls are enough:

```java
test("the door opens and closes", game().run(ctx -> {
    BlockAt door = ctx.place(Blocks.IRON_DOOR).at(8, 65, 8);
    BlockAt lever = ctx.place(Blocks.LEVER).meta(5).at(7, 65, 8);

    ctx.sequence()
        .run(() -> ctx.toggleLever(lever))
        .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR.meta(4)), 5)
        .idle(20)
        .run(() -> ctx.toggleLever(lever))
        .waitUntil(() -> expect(door).toBe(Blocks.IRON_DOOR.meta(0)), 5);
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
 × the door opens and closes
   org.lazuria.playtest.WorldlineAssertionError: step 5 (waitUntil) did not pass within 5 ticks: block at
   (8, 65, 8) is not b1.7.3:iron_door [71:0] at tick 25
   Expected  b1.7.3:iron_door [71:0]
   Received  b1.7.3:iron_door [71:4]
   Source  DoorSpec.java:16
```

## Long waits and timeouts

Every wait has a tick bound, and every test also has a real-time limit: 5,000 ms per attempt by default. Ticks run
as fast as the machine allows, not 20 per second, but a wait of many thousands of ticks can pass the limit. Raise it
for that test:

```java
test("an oak forest grows", game().seed(173).timeout(30_000).run(ctx -> {
    // ...
}));
```

A test that runs out of time fails with:

```playtest-output
 FAIL ForestSpec > an oak forest grows
 test timed out after 30000ms
```

## Next

- [State machines and model testing](state-machines.md)
- [Determinism](../workflow/determinism.md)
