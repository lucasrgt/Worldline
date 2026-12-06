---
title: Mods in Java specs
description: Load your mod with its loader, know what a test can do on each loader today, and keep mod tests stable.
status: draft
since: 2.0
order: 1
---

# Mods in Java specs

Run your specs against your mod as its loader loads it. How to write the tests themselves is in
[writing tests](../writing-tests/writing-tests.md); this page covers what changes with the loader.

## Load your mod

`./gradlew playtest` builds your mod and loads it before every test. Playtest picks the loader from your mod, and
`loader` in `playtest.toml` overrides it; see [loader](../getting-started/install.md#loader):

```toml title="playtest.toml"
loader = "modloader"
```

Every test still gets a fresh game with your mod loaded, so nothing a test does reaches the next one.

## Know what each loader can do today

| Loader | Loads your mod | A test can read | A test can write |
| --- | --- | --- | --- |
| `vanilla` | yes | the world, the player, entities, screens | blocks, items, input, screens |
| `modloader` | the first-party probe only | time, the player, its position | nothing yet |
| `forge` (Forge 1.0.6) | the first-party probe only | time, the player, its position | nothing yet |
| `stationapi` | the first-party probe only | time, the player, its position | nothing yet |
| `lazuli` | planned | planned | planned |

On ModLoader, Forge and StationAPI, specs are read-only today and run the first-party probe mod in place of yours.
Loading your archive and write access come with the first-party loader extensions; they are planned, not available.
A test that writes on a read-only loader fails at that call:

```playtest-output
 FAIL BootSpec > places a ruby block
 place is not available on loader stationapi yet: specs are read-only there

 ❯ BootSpec.java:6
```

## Check that your loader boots and ticks

What a read-only loader can already prove is that the game starts with it, ticks, and keeps the player alive:

```java
test("the game ticks with the loader", game().run(ctx -> {
    ctx.tick(20);

    expect(ctx.ticks()).toBe(20);
    expect(ctx.player()).hasHealth(20);
}));
```

To check that vanilla behaviour survives your mod, replay a recorded scene with
[`toMatchVanilla`](../learn/snapshots-and-vanilla.md#check-that-vanilla-is-untouched).

## Keep mod tests stable

- **Set the seed** of tests that read generated terrain with `game().seed(n)`, so a changed project default can't move
  them.
- **Don't hide a flaky test with `retry`.** A pass after a retry is reported as flaky, and flaky fails the run.
- **Don't mark game tests `concurrent`.** One game runs at a time on a machine, and the runner fails them.
- **Raise the timeout of long tests** with `game().timeout(ms)`; the default is 5,000 ms per attempt. See
  [long waits and timeouts](../learn/ticking-the-game.md#long-waits-and-timeouts).

## Next

- [Writing tests](../writing-tests/writing-tests.md)
- [Machines: slots, tanks and energy](../learn/machines.md)
