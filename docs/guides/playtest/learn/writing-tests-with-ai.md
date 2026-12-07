---
title: Writing tests with AI
description: Give an AI assistant what it needs to write Playtest specs, review what it writes, and avoid the mistakes it makes most often.
status: draft
since: 2.0
order: 32
---

# Writing tests with AI

An AI assistant can write a spec in seconds, but it has seen far more modern Minecraft code than Beta 1.7.3 code,
and far more JUnit than Playtest. What it writes is only as good as what you give it, and what you check.

## Give it context

The assistant needs three things before it writes a test:

- **Your mod's code:** the block, item or machine you want tested, with its registry names, such as
  `examplemod:ruby_block`.
- **One spec that already works:** a passing spec from your project shows the imports, `game().run(ctx -> …)` and
  the Arrange, Act, Assert shape better than any description.
- **These docs:** point it at [Writing tests](../writing-tests/writing-tests.md) and
  [Using matchers](using-matchers.md), or paste them in.

If your project has an `AGENTS.md` or a similar file for assistants, add a line to it:

```markdown title="AGENTS.md"
Tests are Playtest specs in src/playtest/java, extending org.lazuria.playtest.PlaytestSpec.
Run them with ./gradlew playtest --reporter=agent. The game is Minecraft Beta 1.7.3.
```

> [!TIP]
> The `agent` reporter prints only failures, as plain `key=value` lines that an assistant reads without guessing.

## Ask for behaviour, not for tests

| Vague | Better |
| --- | --- |
| "Write tests for my mod." | "Write a Playtest spec for RubyBlock: it can be placed, it drops one ruby when broken with an iron pickaxe, and nothing with a stone one." |
| "Test the furnace." | "Test that RubyFurnace smelts ruby ore into a ruby within 200 ticks, and stops when it runs out of coal." |

A good prompt names:

- the behaviour, the way a player would describe it;
- the edges you care about: the wrong tool, an empty slot, a full stack;
- what must not change, such as "and vanilla mob spawning stays the same".

## Review what it writes

Read every test before you keep it. Ask four questions.

### Does it assert something real?

`expect(ctx.droppedItems()).notToBeNull()` passes when the list is empty. The test should check the thing its name
promises: `toContainItem(item("examplemod:ruby"))`.

### Does it test the game, not the mod's internals?

A test that reads a private field through reflection breaks every time you rename it. Ask for tests that place,
break, use and tick, the way a player would.

### Does it fail when the mod is wrong?

Break the behaviour on purpose, for example by making the block drop itself, and run the test. If it still passes,
it tests nothing.

### Does it run?

Run `./gradlew playtest` before you read the rest. A test that doesn't compile tells you the assistant guessed an
API.

## Correct it and run again

Paste the failure back. The output says what was expected, what was received and on which line, which is usually
enough for the assistant to fix its own mistake:

```bash
./gradlew playtest --reporter=agent
```

Fix one failure at a time, and keep the tests that pass.

## Common mistakes

### Modern Minecraft names and features

An assistant reaches for names from newer versions: `Blocks.DEEPSLATE`, `ItemStack.EMPTY`, `BlockPos`,
`world.setBlockState`. Beta 1.7.3 has none of them. Point it at `Blocks` and `Items` in
`org.lazuria.playtest.vanilla`, and at `ctx.place(block).at(x, y, z)`.

It also tests features the game doesn't have yet: villages, strongholds, hunger, sprinting, experience, endermen,
the End and hoppers all came later. A test built on one of them can't pass.

### Other test frameworks

`@Test` methods, `assertEquals` and Fabric's `GameTest` don't run in Playtest. Tests are declared in `define()` with
`test(…)`, and checked with `expect(…)`.

### Mixing `test` and `it`

`it` is the same function as `test`, so a spec that uses both only reads less evenly. Ask the assistant to use
`test` everywhere, as these docs do.

### Checking before a tick

An assistant often checks right after an action, before the game has run a tick, and the check reads the old world.
See [tick before you check](ticking-the-game.md#tick-before-you-check).
[Auto-tick](ticking-the-game.md#let-playtest-tick-for-you), planned for 2.0, avoids this mistake: each check waits
for the result.

### Counting ticks

`ctx.tick(100)` followed by an assertion breaks when the timing moves by one tick. Ask for `within(n)` unless the
exact tick is the behaviour. See [waiting for the game](ticking-the-game.md).

### Leaving `only()` in

An assistant focusing on one test marks it `only()` and forgets it. A CI run fails on it, so it can't reach your
main branch, but it's quicker to ask the assistant to remove it before you commit.

## Next

- [Testing in practice](testing-in-practice.md)
- [Common errors](../troubleshooting/common-errors.md)
