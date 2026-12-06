---
title: Custom matchers
description: Write your own assertion for your mod's content as a @Matcher method that returns pass or fail, call it from expect and given, and write a failure message that reads well.
status: draft
since: 2.0
order: 1
---

# Custom matchers

Write an assertion in your mod's own words, such as "this cell stores 500 EU", once, and use it in every test. A
custom matcher is a method that looks at a value and returns pass, or fail with a message you write.

## Write a matcher

Put matchers in a class that implements `PlaytestExtension`, and mark each one `@Matcher`:

```java title="src/playtest/java/example/EnergyMatchers.java"
package example;

import org.lazuria.playtest.MatchResult;
import org.lazuria.playtest.Matcher;
import org.lazuria.playtest.PlaytestExtension;

public final class EnergyMatchers implements PlaytestExtension {
    @Matcher
    public static MatchResult storesEnergy(EnergyCell cell, int expected) {
        if (cell.stored() == expected) return MatchResult.pass();
        return MatchResult.fail("energy cell at " + cell.pos() + " does not store " + expected + " EU")
            .expected(expected + " EU")
            .received(cell.stored() + " EU of " + cell.capacity());
    }
}
```

The first parameter is the value under test; the others are the matcher's arguments. A `@Matcher` method must be
`public static` and return `MatchResult`, or the run stops before any test with
`EnergyMatchers.storesEnergy: a @Matcher must be public static and return MatchResult`.

Playtest finds every `PlaytestExtension` in `src/playtest/java` on its own. To share matchers with other projects,
see [extensions](extensions.md).

## Use it in a test

Pass the matcher to `to`, followed by its arguments:

```java
test("a solar panel fills the cell", game().run(ctx -> {
    // Arrange
    ctx.setBlock(pos(8, 65, 8), block("examplemod:energy_cell"));
    ctx.setBlock(pos(8, 66, 8), block("examplemod:solar_panel"));

    // Act
    ctx.tick(100);

    // Assert
    expect(ctx.ext(Energy.class).at(pos(8, 65, 8))).to(EnergyMatchers::storesEnergy, 500);
}));
```

`ctx` is the [test context](test-context.md), your handle to the running game. `to` works everywhere a built-in
matcher does: with `given`, inside `softly`, after `because`, and with `within`, `atTick` and `throughout`:

```java
given(ctx.ext(Energy.class).at(cell)).to(EnergyMatchers::storesEnergy, 0);
expect(() -> ctx.ext(Energy.class).at(cell)).within(200).to(EnergyMatchers::storesEnergy, 500);
```

## Return pass or fail

| Call | Means |
| --- | --- |
| `MatchResult.pass()` | The value is right |
| `MatchResult.fail(message)` | The value is wrong; `message` is the first line of the failure |
| `.expected(text)` | Adds the `- Expected` line |
| `.received(text)` | Adds the `+ Received` line |
| `.at(pos)` | Marks the block in the report and in screenshots |

A matcher must not tick the game or change the world: it only reads. `within` and `throughout` call it after every
tick, so a matcher that writes would change the result it checks.

## Write a failure that reads well

The failure is the only thing a reader sees when the test breaks, often in a CI log. This matcher's failure:

```playtest-output
 FAIL EnergySpec > a solar panel fills the cell
 energy cell at (8, 65, 8) does not store 500 EU

 - Expected  500 EU
 + Received  320 EU of 500

 ❯ EnergySpec.java:11

 Seed  173    Tick  100
```

- **State the broken rule in the first line**, with the subject and where it is: "energy cell at (8, 65, 8) does not
  store 500 EU", not "assertion failed".
- **Use the same unit on both sides**, so the two lines compare at a glance.
- **Add the context that explains the gap**, such as the capacity, in the received line, not in a second sentence.
- **Keep each line short**: one line per fact, no stack of values joined with commas.

Compare a failure written without these rules:

```playtest-output
 FAIL EnergySpec > a solar panel fills the cell
 expected true but was false

 ❯ EnergySpec.java:11
```

The reader learns only that something is false, and has to rerun the test with prints to find out what.

## Next

- [Extensions](extensions.md)
- [Game assertions](../learn/game-assertions.md)
