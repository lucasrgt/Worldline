---
title: Mods in Java specs
description: Test your mod's logic in Java specs on each runtime, pick what to assert, and keep tests stable across runs.
status: stable
since: 2.0
order: 1
---

# Mods in Java specs

A Java spec drives the game tick by tick and asserts on what it reads. Use it for the logic of
your mod: what a block does when placed, what a tick changes, what a screen shows. To run your
real loader archive on the official server, see [mods on their real loader](loader-variants.md).

## Pick the runtime

### b1.7.3

Your mod implements `worldline.b173.B173Mod` and ships a `META-INF/worldline-mod.properties`
descriptor (see [run a spec on the game](../getting-started/first-game-run.md)).
runtime loads it into the controlled client and calls `onLoad` once, `onTick` every tick and
`onDispose` at the end.

```java title="tests/src/test/java/example/MyModSpec.java"
test("places glass on the first tick", worldline()
        .runtime("b1.7.3")
        .mod("../my-mod-1.0.0.jar")
        .run(context -> {
            expect(context.block(pos(8, 65, 8))).toEqual(block("b1.7.3:air"));
            context.tick();
            expect(context.block(pos(8, 65, 8))).toEqual(block("b1.7.3:glass"));
        }));
```

Inside the mod, `B173ModContext` gives `clientTick()`, `blockAt`, `setBlock`, `world()`,
`player()` and `at(tick, action)`, which schedules work for a later tick. A mod that registers its
own blocks or items in `onLoad` names them with `nameBlock("modid:name", id)` and
`nameItem("modid:name", id)`, so specs can select them with `block("modid:name")` and
`item("modid:name")` inside a `game().run` body. `mods/probes/examplemod` is the reference.

### ModLoader and Forge 1.0.6

`modloader-b1.7.3` and `forge-b1.7.3` start a prepared client with the loader and the
first-party probe. Specs read lifecycle, world time, player identity, health, selected slot and
position; they cannot write or click. Use them to check that the loader boots and ticks, and to
draw the progress HUD with `--overlay`. The prepared client does not load `--mod`.
`tools/smoke/M767ModloaderForgeTestkitProviderCycle.java` runs both providers with the
HUD on and is the reference setup.

### StationAPI

`stationapi-b1.7.3` starts a fresh official server and a StationAPI client with the first-party
probe for every test, and exposes the same read-only state. The client does not load `--mod`.
`tools/smoke/M620StationapiTestkitDriverCycle.java` builds its settings and runs two isolated
cases; use it as the reference setup.

## What to assert

Assert on what a player or another mod can observe, not on your mod's private fields.

| You changed | Assert |
| --- | --- |
| A block's behavior | `context.block(pos)` before and after `context.tick(n)` |
| Something time-based | `expect(() -> value).toChangeFromTo(before, after, () -> context.tick(n))` |
| The player | `context.health()`, `context.position()`, `context.selectedHotbarSlot()`, `context.player().items()` |
| Entities | `context.runtime().world().entities()` |
| A screen | the UI tree; see [driving a UI](../scripts-and-inputs/driving-a-ui.md) |
| A large value that rarely changes | `expect(value).toMatchSnapshot("name")` |
| That vanilla behavior is untouched | `expect(context.replay(Behaviors.X)).toMatchVanilla()`; see [vanilla behaviours](../../../reference/playtest/vanilla-behaviours/index.md) |

Read the game through `context` rather than `context.runtime()` where both work: `context.block`,
`context.health` and the others record the tick and field that a failing assertion reports as its
[first divergence](../reports/reading-results.md#the-first-divergence).

## Writing blocks

`context.setBlock` accepts only states built by `block(String)` from a promoted selector (today
`b1.7.3:air` and `b1.7.3:glass`). For any other block, including your mod's, write through the
world:

```java
context.runtime().world().setBlock(pos(8, 65, 8), new worldline.api.BlockState(1, 0));
```

## Keep tests stable

- Give every test the seed it needs with `worldline().seed(n)`, or pass `--seed`.
- Do the work in named steps (`context.step("place", step -> ...)`) so `worldline test
  minimize` can shrink a failure.
- Do not use `retry` to hide a flaky test: a pass after a retry is `FLAKY`, which fails the run.
- Do not mark runtime tests `concurrent`: each needs the runtime lock, and the runner fails them.
- Raise `timeout` for long tests; the default is 5 seconds per attempt.
