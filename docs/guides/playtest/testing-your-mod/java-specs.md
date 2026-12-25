---
title: Mods in Java specs
description: Run Java specs in the official client with your mod on ModLoader, Ornithe or StationAPI, and keep them stable.
status: draft
since: 2.0
order: 1
---

# Mods in Java specs

Run your specs in the official client with your mod, as its loader loads it. How to write the tests themselves is in
[writing tests](../writing-tests/writing-tests.md); this page covers what changes with the loader.

## Run your specs in the official client

Compile your specs, build your mod, and give both to `worldline test run` with `--official`:

```bash
worldline test run build/spec-classes --official --mod=build/libs/my-mod.jar
```

Playtest installs the mod in the official Beta 1.7.3 client the way a player does, with its loader, and starts that
client without a window. It finds the loader in the archive; `--loader` overrides it. When the loader finished
without loading your mod, the run stops with an error instead of testing the game without it.

| `--loader` | The client starts with |
| --- | --- |
| `vanilla` | no loader; the default when there is no `--mod` |
| `modloader` | ModLoader and ModLoaderMP |
| `ornithe` | Ornithe on Fabric Loader |
| `stationapi` | StationAPI on Fabric Loader; needs `gcc` and the EGL headers |

Give `--mod` once for each archive your mod needs, and `--mod-config=DIR` for the files of its `config` folder. The
official JARs and the loader archives must be under `local/`; see [getting started](../../getting-started.md).

The client starts once for the run. Every test gets a new flat world with the same seeds, whose top layer is at
`y = 64`, and the player stands at `8.5, 66, 8.5`, so nothing a test does reaches the next one.

## Name your blocks and items

`block(key)` and `item(key)` take `namespace:name`. Playtest reads the names from the game after your mod registered
them, so the same key works on every loader:

```java
public final class ProbeSpec extends PlaytestSpec {
    @Override protected void define() {
        test("the probe adds one to its metadata every ten ticks", game().run(ctx -> {
            BlockAt probe = ctx.place(block("worldline:probe_block")).at(8, 65, 10);

            ctx.tick(25);

            expect(probe.state().metadata()).toBe(2);
        }));
    }
}
```

StationAPI and Ornithe mods register that name themselves. A ModLoader mod has only the name it gave to the block,
such as `probeBlock`, so write it as `probe_block`; the namespace is used only when two mods share a name. A key that
no mod has fails with `WLTEST E2101` and lists the names that the installed mods have.

## Know what a test can do in it

| In the official client | Status |
| --- | --- |
| Place and read blocks, items, entities and the player | works on every loader |
| Keyboard and mouse, vanilla screens and containers | works on every loader |
| `ctx.snapshot()` and restoring one | not available; every test starts from a new world instead |
| Pictures of the screen | not available; the client draws nothing |
| A dedicated server | not available; see the [server matrix](../../../reference/playtest/server-matrix.md) |

When a run fails, `official-client/game.log` and `official-client/loader.log` in the artifacts folder hold what the
game and the loader printed.

`./gradlew playtest` does not start this client yet: it uses the providers in
[runtimes](../overview/runtimes.md#know-what-a-test-can-do-today).

To see which official behavior your mod changes without writing a spec, run the
[frozen situations](../../../reference/playtest/frozen-situations.md#install-your-mod-in-the-official-game) with it.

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
