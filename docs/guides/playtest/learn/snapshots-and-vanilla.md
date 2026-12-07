---
title: Snapshots and vanilla
description: Save a large value once and compare later runs with it, and check that vanilla behaviour is untouched.
status: draft
since: 2.0
order: 20
---

# Snapshots and vanilla

Some results are too large to write out in an assertion: a whole drop table, a crafting grid, the blocks of a
structure. A snapshot saves that value once, and every later run compares with it.

## Your first snapshot

Give the snapshot a name, and Playtest saves the value under that name:

```java title="src/playtest/java/example/RubyOreSpec.java"
test("ruby ore drops stay the same", game().run(ctx -> {
    BlockAt ore = ctx.place(block("examplemod:ruby_ore")).at(8, 65, 8);

    ore.breakWith(Items.IRON_PICKAXE);

    expect(ctx.droppedItems()).toMatchSnapshot("ruby-ore-drops");
}));
```

The first time, write the snapshot on purpose:

```bash
./gradlew playtest --update-snapshots   # -u for short
```

Playtest writes the value to a file in `__snapshots__/`, next to your specs. Open it, check that it is what you
expect, and commit it with the spec.

A normal run never writes a snapshot. A test whose snapshot file is missing fails with
`snapshot is missing; rerun with --update-snapshots`, so a value nobody reviewed can't slip in.

## When a snapshot changes

When the value differs from the saved one, the test fails and shows both:

```playtest-output
 FAIL RubyOreSpec > ruby ore drops stay the same
 snapshot ruby-ore-drops does not match

 - Expected  2 examplemod:ruby
 + Received  1 examplemod:ruby

 ❯ RubyOreSpec.java:7

 Seed  173    Tick  1
```

If the change is a bug, fix the mod. If you changed the drops on purpose, write the new value:

```bash
./gradlew playtest --update-snapshots
```

Then read the snapshot's diff in Git before you commit.

> [!WARNING]
> `--update-snapshots` accepts every change in the run, the wrong ones too, so narrow the run to the spec you
> changed:
>
> ```bash
> ./gradlew playtest --update-snapshots --file=RubyOreSpec
> ```

## Snapshots never drift

A snapshot in a web project often holds a date or a random ID that differs on every run, and has to be masked. In
Playtest the game is deterministic: with the same seed, every run produces the same world, the same drops and the
same tick count. A snapshot that changes means the game, or your mod, really did something different.

## When to use a snapshot

| Use a snapshot for | Write the assertion for |
| --- | --- |
| A drop table, a recipe list, the blocks of a structure | One block, one item, one count |
| A value you check by reading it once | A value the test name promises |
| Catching any change at all | Catching one specific change |

> [!TIP]
> If a reader of the test can't tell what it promises without opening the snapshot, write the assertion instead.
> `expect(ctx.droppedItems()).toContainItem(item("examplemod:ruby"))` says more than a snapshot of the same list.

## Check that vanilla is untouched

A snapshot compares with a value you saved. `toMatchVanilla` compares with Beta 1.7.3 itself: Playtest carries a
record of how the official game behaves, and the assertion checks that your mod still behaves the same way.

```java
test("water still flows like vanilla", game().run(ctx ->
    expect(ctx.replay(Behaviors.FLUID_FLOW)).toMatchVanilla()));
```

`ctx.replay(behaviour)` plays a recorded scene in a world of its own, with your mod loaded, and `toMatchVanilla()`
compares what happened with the official game. To protect a whole family at once, declare
`vanilla(Behaviors.family(Family.NATURE))` in `define()`.

Use it for the parts of the game your mod must not change: a mod that adds ore shouldn't change how mobs spawn,
and a mod that adds a block shouldn't change how water flows. When it fails, the report names the first tick where
your game and Beta 1.7.3 differ.

Unlike a snapshot, there is nothing to write or update: the vanilla record ships with Playtest. The behaviours you
can check are listed in the [vanilla behaviours reference](../../../reference/playtest/vanilla-behaviours/index.md).

## Next

- [Game assertions](game-assertions.md)
- [Testing in practice](testing-in-practice.md)
