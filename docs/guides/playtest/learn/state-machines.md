---
title: State machines and model testing
description: Describe a machine as a model of states, actions and invariants, let Playtest run thousands of action sequences on the real game, and get the shortest failing sequence back as a test you can paste.
status: draft
since: 2.0
order: 4
---

# State machines and model testing

Find the bug no one thought to test: the duplication that needs ore, then fuel, then 17 ticks, then a broken block.
You describe what a player can do to a machine and what must always stay true, and Playtest tries the combinations
for you.

## How a model test works

A model test has three parts, written once in a Java class:

| Part | Is | Example |
| --- | --- | --- |
| State | What the game should hold, tracked by your class | 12 iron ore and ingots in total |
| Actions | What a player can do, each with an optional precondition | put ore, put fuel, take the output, break the block |
| Invariants | Rules that hold after every action | no item is lost or made; the output stack is 64 or fewer |

```text
generate actions ──▶ run them on the game ──▶ check invariants ──▶ fail? ──▶ shrink ──▶ print a test
```

Playtest builds random sequences of actions from a seed, runs each sequence in a fresh game, and checks every
invariant after every action. When one breaks, it shrinks the sequence: it drops and simplifies actions while the
failure still happens, and prints the shortest sequence it found.

## Describe the model

Each action is a method marked `@Action`; `when` names the method that says whether the action is allowed now.
Invariants are methods marked `@Invariant`:

```java title="src/playtest/java/example/IronFurnaceModel.java"
package example;

import org.lazuria.playtest.Action;
import org.lazuria.playtest.Between;
import org.lazuria.playtest.BlockAt;
import org.lazuria.playtest.Invariant;
import org.lazuria.playtest.Model;
import org.lazuria.playtest.TestContext;
import org.lazuria.playtest.vanilla.Blocks;
import org.lazuria.playtest.vanilla.Items;
import static org.lazuria.playtest.Expect.expect;
import static org.lazuria.playtest.Playtest.*;

public final class IronFurnaceModel implements Model {
    private static final int ORE = 12;
    private final TestContext ctx;
    private final BlockAt furnace;

    public IronFurnaceModel(TestContext ctx) {
        this.ctx = ctx;
        this.furnace = ctx.place(block("examplemod:iron_furnace")).at(8, 65, 8);
        ctx.player().give(Items.IRON_ORE, ORE);
        ctx.player().give(Items.COAL, 8);
    }

    public boolean isPlaced() { return !furnace.is(Blocks.AIR); }
    public boolean hasOre() { return isPlaced() && ctx.player().inventory().count(Items.IRON_ORE) > 0; }
    public boolean hasCoal() { return isPlaced() && ctx.player().inventory().count(Items.COAL) > 0; }

    @Action(when = "hasOre")
    public void putOre(@Between(min = 1, max = 4) int count) {
        ctx.player().moveTo(furnace.container(), slot("input"), Items.IRON_ORE, count);
    }

    @Action(when = "hasCoal")
    public void putFuel(@Between(min = 1, max = 2) int count) {
        ctx.player().moveTo(furnace.container(), slot("fuel"), Items.COAL, count);
    }

    @Action(when = "isPlaced")
    public void takeOutput() {
        ctx.player().takeAll(furnace.container(), slot("output"));
    }

    @Action(when = "isPlaced")
    public void breakBlock() {
        ctx.breakBlock(furnace, Items.IRON_PICKAXE);
    }

    @Invariant("no item is lost or made")
    public void itemsBalance() {
        expect(ctx.countEverywhere(Items.IRON_ORE) + ctx.countEverywhere(Items.IRON_INGOT)).toBe(ORE);
    }

    @Invariant("the output stack is 64 or fewer")
    public void outputFits() {
        if (isPlaced()) expect(furnace.container().get(slot("output")).count()).toBeLessThanOrEqual(64);
    }
}
```

`ctx` is the [test context](../authoring/test-context.md), your handle to the running game. `slot("input")` names a
slot from the furnace's [machine map](machines.md#name-a-mods-slots). `countEverywhere(item)` adds up the item in
every inventory, container and item entity of the world, so an item that drops on the ground still counts.

Besides your actions, Playtest adds a wait between them, from 0 to 40 ticks, so time-dependent bugs can show up.

## Run it

Declare the model test in a spec with `stateful`:

```java title="src/playtest/java/example/IronFurnaceSpec.java"
package example;

import org.lazuria.playtest.Model;
import org.lazuria.playtest.PlaytestSpec;
import static org.lazuria.playtest.Playtest.*;

public final class IronFurnaceSpec extends PlaytestSpec {
    @Override protected void define() {
        stateful("the iron furnace never loses items", Model.of(IronFurnaceModel::new)).actions(30);
    }
}
```

`actions(30)` caps each sequence at 30 actions. Choose how many sequences to try, and the seed that picks them:

```bash
./gradlew playtest --runs=500 --seed=173
```

The default is 100 runs and the project seed. The same seed always tries the same sequences, so a failure in CI
replays on your machine.

## Read the failure

```playtest-output
 FAIL IronFurnaceSpec > the iron furnace never loses items
 invariant "no item is lost or made" broke after action 4 (run 37 of 500, seed 1738821)

 - Expected  12 iron ore and ingots
 + Received  13 iron ore and ingots

 Shrunk from 23 actions to 4. Paste this test to replay it:

   test("the iron furnace never loses items, run 37", game().seed(1738821).run(ctx -> {
       IronFurnaceModel model = new IronFurnaceModel(ctx);
       model.putOre(3);
       model.putFuel(1);
       ctx.tick(17);
       model.breakBlock();
       model.itemsBalance();
   }));

 ❯ IronFurnaceModel.java:52
```

Read the shrunk sequence as the bug report: three ore, one coal, 17 ticks, then breaking the furnace makes one
extra item. The 19 other actions of the original run had nothing to do with it.

## Keep the failure as a regular test

Paste the printed test into a spec. It calls your model's methods directly, with the seed it failed on, so it fails
the same way every run and doesn't depend on the generator:

```java
test("the iron furnace never loses items, run 37", game().seed(1738821).run(ctx -> {
    // Arrange
    IronFurnaceModel model = new IronFurnaceModel(ctx);

    // Act
    model.putOre(3);
    model.putFuel(1);
    ctx.tick(17);
    model.breakBlock();

    // Assert
    model.itemsBalance();
}));
```

Fix the bug until this test passes, then run the model test again to look for the next one.

## Write a useful model

- **Count what a player could steal or lose.** Duplication bugs show up as a total that changes, so make the item
  total an invariant.
- **Keep preconditions honest.** An action that a real player can't do, such as taking from an empty slot, finds
  bugs that don't exist.
- **Add the destructive actions.** Breaking the block, closing the screen mid-transfer and saving the world find
  more bugs than the normal path.
- **Keep invariants read-only.** An invariant that changes the world changes the sequence it checks.

## Next

- [Setup and teardown](setup-and-teardown.md)
- [Worlds and fixtures](worlds-and-fixtures.md)
