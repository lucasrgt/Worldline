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

| You check | Matcher |
| --- | --- |
| Two values are the same | `toEqual(expected)`, `toBe(expected)`, `notToEqual(expected)` |
| A boolean or a null | `toBeTrue()`, `toBeFalse()`, `toBeNull()`, `notToBeNull()` |
| A number against a bound | `toBeGreaterThan(n)`, `toBeGreaterThanOrEqual(n)`, `toBeLessThan(n)`, `toBeLessThanOrEqual(n)` |
| A float that may round | `toBeCloseTo(expected, delta)` |
| Text | `toContain(part)`, `notToContain(part)`, `toStartWith(prefix)`, `toEndWith(suffix)` |
| Size | `toHaveSize(n)`, `toBeEmpty()` |
| A list or a set | `toContain(element)`, `toContainExactly(elements...)`, `toAllMatch(predicate)`, `extracting(function)` |
| A type | `toBeInstanceOf(type)` |
| A value that an action changes | `toChange().from(a).to(b).when(action)` |
| A large value that rarely changes | `toMatchSnapshot(name)` |

Blocks, items, players and regions have their own assertions; see [game assertions](game-assertions.md).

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

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. `ctx.place(…).at(8, 65, 8)`
places a block and returns a handle to it, and `expect` reads the block there now. A test that doesn't use the game takes no `ctx`.

A block compares by id and metadata, so `Blocks.WOOL` and `Blocks.WOOL.meta(14)` are different values:

```playtest-output
 FAIL WoolSpec > dyes wool red
 values are not equal

 - Expected  b1.7.3:wool [35:14]
 + Received  b1.7.3:wool [35:0]

 ❯ WoolSpec.java:12
```

## Check true, false and null

Java has no truthy values, so these matchers pass only on the exact value: `toBeTrue()` on `Boolean.TRUE`,
`toBeNull()` on `null`.

```java
test("glass drops nothing", () -> {
    expect(Blocks.GLASS.drops().isEmpty()).toBeTrue();
});
```

## Compare numbers

Bounds compare whole numbers. Use them when the exact value is not the point:

```java
test("the player survives the fall", game().run(ctx -> {
    // Arrange
    ctx.player().teleport(pos(8, 75, 8));

    // Act
    ctx.tick(40);

    // Assert
    expect(ctx.player().health()).toBeGreaterThan(0);
}));
```

For a `float` or a `double` that may round, give the largest difference you accept:

```java
expect(ctx.player().position().y()).toBeCloseTo(65.62, 0.01);
```

```playtest-output
 FAIL PlayerSpec > lands on the slab
 numbers are not close

 - Expected  65.62 ± 0.01
 + Received  66.12 (off by 0.50)

 ❯ PlayerSpec.java:18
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
    // Arrange
    BlockAt ruby = ctx.place(block("examplemod:ruby_block")).at(8, 65, 8);

    // Act
    ctx.breakBlock(ruby, Items.IRON_PICKAXE);

    // Assert
    expect(ctx.droppedItems())
        .extracting(stack -> stack.item())
        .toAllMatch(drop -> drop.equals(item("examplemod:ruby")));
}));
```

A failure names the first element that broke the rule:

```playtest-output
 FAIL RubySpec > breaking a ruby block drops rubies only
 not every element matches

   element 1 of 2: b1.7.3:cobblestone

 ❯ RubySpec.java:22
```

## Check that an action changes a value

`toChange()` is the one assertion that runs an action, and the action is right there in the call, in `when`:

```java
test("using a wooden door opens it", game().run(ctx -> {
    // Arrange
    BlockAt door = ctx.place(Blocks.WOODEN_DOOR).at(8, 65, 8);

    // Assert
    expect(door).toChange()
        .from(Blocks.WOODEN_DOOR)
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

Write or update snapshots with `./gradlew playtest --update-snapshots`, then review the change in Git. The store and
the file names are described in [freezing and verifying](../cases-and-fixtures/freezing-and-verifying.md#snapshots-in-specs).

## Report every failure with softly

A test stops at its first failed assertion. To check several things and see all that are wrong, put them inside
`softly`:

```java
test("a fresh player", game().run(ctx -> {
    softly(s -> {
        s.expect(ctx.player().health()).toBe(20);
        s.expect(ctx.player().selectedHotbarSlot()).toBe(0);
        s.expect(ctx.player().inventory().isEmpty()).toBeTrue();
    });
}));
```

Every assertion runs, and the test fails once, at the end, with the whole list:

```playtest-output
 FAIL PlayerSpec > a fresh player
 2 of 3 soft assertions failed

 1) values are not equal
    - Expected  20
    + Received  10
    ❯ PlayerSpec.java:8

 2) expected true
    - Expected  true
    + Received  false
    ❯ PlayerSpec.java:10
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
 FAIL PumpSpec > keeps its floor
 values are not equal, because the pump must never remove the block under it

 - Expected  b1.7.3:stone [1:0]
 + Received  b1.7.3:air [0:0]

 ❯ PumpSpec.java:15
```

## Next

- [Game assertions](game-assertions.md)
- [Waiting for the game](ticking-the-game.md)
