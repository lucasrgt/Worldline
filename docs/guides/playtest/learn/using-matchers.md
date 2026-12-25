---
title: Using matchers
description: Pick the matcher for each kind of value, collect every failure of a test in one run with softly, and print the reason for an assertion with because.
status: draft
since: 2.0
order: 0
---

# Using matchers

A matcher is the method after `expect(value)` that decides whether the value is right. Pick the one that says what
you mean, and the failure tells you what went wrong without a debugger.

## Find a matcher

| Matcher | Passes when the value |
| --- | --- |
| `toBe(expected)` | is the expected block, item or value |
| `toEqual(expected)` | equals the expected value |
| `toBeTrue()` | is `true` |
| `toBeFalse()` | is `false` |
| `toBeNull()` | is `null` |
| `toBeGreaterThan(n)` | is more than `n` |
| `toBeLessThan(n)` | is less than `n` |
| `toBeCloseTo(expected, delta)` | is within `delta` of a decimal number |
| `toContain(part)` | holds that text or element |
| `toStartWith(prefix)` | is text that starts with `prefix` |
| `toEndWith(suffix)` | is text that ends with `suffix` |
| `toHaveSize(n)` | has `n` elements or characters |
| `toBeEmpty()` | has nothing in it |
| `toContainExactly(a, b, …)` | holds those elements, in that order, and nothing else |
| `toAllMatch(predicate)` | has only elements that pass `predicate` |
| `toBeInstanceOf(type)` | is of that Java type |
| `toChange()` | becomes something else when an action runs |
| `toMatchSnapshot(name)` | is the same as the last stored run |

Negative checks start with `notTo`: `notToEqual`, `notToBeNull`, `notToContain`. The number bounds also come in
`OrEqual` forms, such as `toBeGreaterThanOrEqual(n)`.

## Find a game matcher

| Matcher | Passes when the value |
| --- | --- |
| `toContainItem(item)` | is the items on the ground, and that item is among them |
| `toPassThrough(a, b, …)` | is a block that shows those states in order; see [waiting for the game](ticking-the-game.md#check-a-sequence-of-states) |
| `toMatchVanilla()` | is a `ctx.replay(behaviour)` that behaves like the official game; see [snapshots and vanilla](snapshots-and-vanilla.md#check-that-vanilla-is-untouched) |
| `hasHealth(n)` | is a player with `n` health |
| `holds(item)` | is a player holding that item |
| `contains(item, count)` | is an inventory that holds at least `count` of that item |
| `isAll(block)` | is a region made only of that block |
| `isAt(block)` | is a player or entity standing at that block |
| `toHaveItem(item, count)` | is a UI slot holding that stack; see [driving a UI](../scripts-and-inputs/driving-a-ui.md) |

```java
test("mining a ruby block keeps the player safe", game().run(ctx -> {
    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
    BlockAt furnace = ctx.place(Blocks.FURNACE).at(10, 65, 8);
    furnace.container().put(Furnace.FUEL, Items.COAL).put(Furnace.INPUT, Blocks.IRON_ORE);

    ruby.breakWith(Items.IRON_PICKAXE);

    expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"));
    expect(ctx.player()).hasHealth(20);
    expect(furnace).toBe(Blocks.LIT_FURNACE).within(20);
}));
```

`.within(n)` and `.throughout(n)` follow most matchers, to wait for a value or check it on every tick. See also:
[waiting for the game](ticking-the-game.md#wait-for-a-condition), [game assertions](game-assertions.md#find-an-assertion)
and the [vanilla behaviours](../../../reference/playtest/vanilla-behaviours/index.md) `toMatchVanilla` compares with.

## Compare values with toEqual and toBe

`toEqual` passes when the two values are equal, element by element for arrays. `toBe` is the same matcher under a
shorter name; use it for blocks, items and other game values, where it reads better:

```java
test("glass is block 20", () -> {
    expect(Blocks.GLASS.legacyId()).toEqual(20);
});

test("glass can be placed", game().run(ctx -> {
    BlockAt glass = ctx.place(Blocks.GLASS).at(8, 65, 8);
    expect(glass).toBe(Blocks.GLASS);
}));
```

`Blocks.WOOL` is wool of any colour, and `Blocks.WOOL.meta(14)` only the red one:

```playtest-output
 × dyes wool red
   org.lazuria.playtest.WorldlineAssertionError: block at (8, 65, 8) is not b1.7.3:wool [35:14] at tick 0
   Expected  b1.7.3:wool [35:14]
   Received  b1.7.3:wool [35:0]
   Source  WoolSpec.java:12
```

## Check true, false and null

Java has no truthy values, so these matchers pass only on the exact value: `toBeTrue()` on `Boolean.TRUE`,
`toBeNull()` on `null`.

```java
test("glass is see-through", () -> {
    expect(Blocks.GLASS.isTransparent()).toBeTrue();
});
```

## Compare numbers

Bounds compare whole numbers. Use them when the exact value is not the point:

```java
test("the player survives the fall", game().run(ctx -> {
    ctx.player().moveTo(8, 75, 8);
    ctx.tick(40);
    expect(ctx.player().health()).toBeGreaterThan(0);
}));
```

For a `float` or a `double` that may round, give the largest difference you accept:

```java
expect(ctx.player().position().y()).toBeCloseTo(65.62, 0.01);
```

```playtest-output
 × lands on the slab
   org.lazuria.playtest.WorldlineAssertionError: numbers are not close
   Expected  65.62 ± 0.01
   Received  66.12 (off by 0.5)
   Source  PlayerSpec.java:18
```

## Check strings

```java
test("ruby keys use the mod id", () -> {
    expect(block("examplemod:ruby_block").key()).toStartWith("examplemod:");
});
```

`toContain`, `toStartWith` and `toEndWith` compare characters exactly, case included.

## Check collections

`toContain` passes when one element is present, and `toContainExactly` when the collection holds those elements and
no others, in that order. `toAllMatch` checks every element, and `extracting` turns each element into the value you
want to compare:

```java
test("breaking a ruby block drops rubies only", game().run(ctx -> {
    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);
    ruby.breakWith(Items.IRON_PICKAXE);
    expect(ctx.droppedItems())
        .toAllMatch(stack -> stack.is(item("examplemod:ruby")))
        .extracting(stack -> stack.count())
        .toContainExactly(1);
}));
```

A failure names the first element that broke the rule:

```playtest-output
 × breaking a ruby block drops rubies only
   org.lazuria.playtest.WorldlineAssertionError: not every element matches
   Expected  a match
   Received  element 1 of 2: 1 b1.7.3:cobblestone
   Source  RubySpec.java:22
```

## Check that an action changes a value

`toChange()` is the one assertion that runs an action, and the action is right there in the call, in `when`:

```java
test("using a wooden door opens it", game().run(ctx -> {
    BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 8);
    expect(door).toChange()
        .from(Blocks.WOODEN_DOOR.meta(0))
        .to(Blocks.WOODEN_DOOR.meta(4))
        .when(() -> ctx.useBlock(door));
}));
```

`from` and `to` are optional: `toChange().when(…)` alone passes when the value becomes anything else. A door's open
state is bit 4 of its metadata, so `meta(4)` is the closed-to-open change. For a value that isn't a handle, pass a
lambda: `expect(() -> ctx.player().position().y()).toChange().when(…)`.

## Match a snapshot

`toMatchSnapshot(name)` stores the value on the first run and compares every later run with it. Use it for values
too large to write by hand, such as a drop table:

```java
test("ruby ore drops stay the same", () -> {
    expect(block("examplemod:ruby_ore").drops()).toMatchSnapshot("ruby-ore-drops");
});
```

> [!TIP]
> Write or update snapshots with `./gradlew playtest --update-snapshots`, then review the change in Git. The store
> and the file names are in
> [freezing and verifying](../cases-and-fixtures/freezing-and-verifying.md#snapshots-in-specs).

## Report every failure with softly

A test stops at its first failed assertion. To check several things and see all that are wrong, put them inside
`softly`:

```java
test("a fresh player", game().run(ctx -> {
    softly(s -> {
        s.expect(ctx.player().health()).toBe(20);
        s.expect(ctx.player().selectedSlot()).toBe(0);
        s.expect(ctx.player().inventory()).isEmpty();
    });
}));
```

Every assertion runs, and the test fails once, at the end, with the whole list:

```playtest-output
 × a fresh player
   org.lazuria.playtest.WorldlineAssertionError: 2 of 3 soft assertions failed
   1) values are not equal
      Expected  20
      Received  10
      Source  PlayerSpec.java:8
   2) the inventory is not empty
      Expected  no items
      Received  1 b1.7.3:torch
      Source  PlayerSpec.java:10
```

## Say why with because

`because` adds the reason to the failure. Write it as the rule the value breaks. Here `pump` is the handle of the
pump block, and `below()` the block under it:

```java
expect(pump.below())
    .because("the pump must never remove the block under it")
    .toBe(Blocks.STONE);
```

```playtest-output
 × keeps its floor
   org.lazuria.playtest.WorldlineAssertionError: block at (8, 64, 8) is not b1.7.3:stone at tick 0, because the
   pump must never remove the block under it
   Expected  b1.7.3:stone
   Received  b1.7.3:air [0:0]
   Source  PumpSpec.java:15
```

## Write your own matcher

When your mod has its own kind of value, such as stored energy, write the check once as a matcher and call it with
`to`:

```java
expect(cell).to(EnergyMatchers::storesEnergy, 500);
```

The failure reads in your mod's words, with your expected and received values. See
[custom matchers](../authoring/custom-matchers.md).

> [!NOTE]
> To check simple world state without Java, such as "after 200 ticks this block is a full tank", write a few lines
> of TOML instead; see [declarative checks](../authoring/declarative-checks.md).

## Next

- [Game assertions](game-assertions.md)
- [Waiting for the game](ticking-the-game.md)
