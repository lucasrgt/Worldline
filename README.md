# Worldline

Worldline runs the official Minecraft Beta 1.7.3 and 1.2.5 JARs without a window and freezes
what they do as evidence, so reimplementations and mods can verify against the original game.

## What it proves

Worldline runs each scripted world, player, session or save in fresh JVMs: twice on the untouched
official JAR and twice on a readable recompile of it ([twins](docs/concepts/twins.md)). A result is
frozen only when all four outputs are byte-identical. `protocol` and `wire` run the official server
only, twice. `realtime` freezes tolerance bands, because time never repeats to the byte.

Each frozen entry has a `PIN` file. It binds the hash of the result to the hash of the official JARs
([evidence policy](docs/concepts/evidence-policy.md)). [The manifest](evidence/manifest.properties)
lists <!-- worldline:value manifest.entries -->51<!-- /worldline:value --> entries: <!-- worldline:value manifest.b173.entries -->37<!-- /worldline:value --> for Beta 1.7.3 and <!-- worldline:value manifest.125.entries -->14<!-- /worldline:value --> for 1.2.5, loader variants included.
Reimplementations such as [Lazuli](https://github.com/lucasrgt/lazuli-mc) and
[mod tests](docs/guides/use-it-for-your-mod.md) replay the same scripts and compare.

## Evidence domains

| Domain | What is recorded | Beta 1.7.3 | 1.2.5 |
| --- | --- | --- | --- |
| `server-simulation` | The dedicated server, tick by tick | <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> cases | <!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> cases |
| `client-simulation` | The client: tick, movement, physics and events | <!-- worldline:value manifest.b173.vanilla.client-simulation.cases -->186<!-- /worldline:value --> cases | <!-- worldline:value manifest.125.vanilla.client-simulation.cases -->35<!-- /worldline:value --> cases |
| `protocol` | Server behavior as a connected client sees it | <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> scenarios | <!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> scenarios |
| `wire` | Every packet of a session, in both directions | recorded | recorded |
| `lighting` | Sky and block light between two updates | <!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> cases | none |
| `worldgen` | Chunk generation, population and lighting | <!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> traces | <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> traces |
| `saves` | Region files, level data and player data | <!-- worldline:value saves.b173.cases -->28<!-- /worldline:value --> cases | <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases |
| `realtime` | Timing of the server and client by the clock | 18 properties | none |
| `rendering` | What the client draws (recorded, not pinned) | <!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> scenes | none |

[Evidence domains](docs/reference/domains.md) links each number to its files and lists the coverage.

Frozen cases run <!-- worldline:value account.b173.server.tested_pct -->100.0%<!-- /worldline:value --> of the reachable branches of the Beta 1.7.3 server and <!-- worldline:value account.b173.client.tested_pct -->100.0%<!-- /worldline:value --> of the
client's game code. Every other branch is proved dead. The
[branch account](docs/reference/unreachable-code.md#branch-account-tested-dead-or-listed-beta-173) says how many
of them only a [forced state](docs/reference/forced-states.md) reaches. It also lists the bundled libraries, which have no tests of their own.

[Status](docs/STATUS.md) lists the mod variants and the open items.

## Run `verify-fast` in five minutes

1. Check the repository without game JARs (needs JDK 21, `python3` and `tokei` on `PATH`;
   `java gate/Prerequisites.java` lists what a machine still lacks):

```text
java -Xmx1g contracts/tools/Contracts.java check
java -Xmx1g gate/Gate.java
java gate/Gate.java install-hooks
```

2. Supply official JARs, toolchain checkouts, mappings and loader archives in gitignored `local/`,
then verify runtime descriptors (full `local/` inventory in
[getting started](docs/guides/getting-started.md)):

```text
java toolchains/acquire/Acquire.java b1.7.3 all
java toolchains/acquire/Acquire.java 1.2.5 all
java toolchains/Bootstrap.java workspace
java -Xmx1g gate/Gate.java --runtime
```

3. Run `verify-fast` (official JAR once per case against frozen SHA-256 hashes, preceded by a
fail-closed canary; see [verifying changes quickly](docs/guides/verifying-changes-quickly.md)):

```text
WORLDLINE_LOCKSTEP_PARALLEL=2 WORLDLINE_EXTERNAL_JOBS=2 \
  java -Xmx1g gate/Gate.java --changed
WORLDLINE_VERIFY=fast WORLDLINE_LOCKSTEP_CASE=world-only \
  java -Xmx1g gate/Gate.java --server-lockstep verify
```

Mod and pack authors can start with [using Worldline for your mod](docs/guides/use-it-for-your-mod.md).
The [docs index](docs/README.md) lists every page, and [CHANGELOG](CHANGELOG.md) records the 2.0 release.

## Where things are

| Folder | What it holds |
| --- | --- |
| `evidence/` | Frozen results, one folder per game, variant and domain ([format](docs/reference/evidence.md)) |
| `oracles/` | The recorders that run the game |
| `games/`, `loaders/` | What is specific to one game version or one mod loader |
| `platform/`, `playtest/` | The product: engine, command line and the test kit for mods |
| `census/` | Counts of what the game holds and what is not reached |
| `gate/` | The checks of the repository |
| `docs/` | The documentation |

## Legal

Worldline never distributes Mojang JARs, assets, decompiled sources or third-party mod archives. It
commits only its own code, descriptors, hashes and records. See [LICENSE](LICENSE) and
[security](SECURITY.md).

## Credits and licenses

Worldline stands on many open projects: see [credits](docs/reference/credits.md) and
[third-party notices](THIRD_PARTY_NOTICES.md).
