# Worldline

Worldline runs the official Minecraft and records exactly what happens, so you can compare
anything against it.

It starts the untouched client and server of Minecraft Beta 1.7.3 and 1.2.5 without a window,
plays scripted players and inputs, and keeps what the game did: the world after every tick, the
packets of a session, generated chunks, saved files. A reimplementation such as
[Lazuli](https://github.com/lucasrgt/lazuli-mc), or a mod's own tests, runs the same script and
compares its output with that record.

## What it records

| Domain | What is recorded | Beta 1.7.3 | 1.2.5 |
| --- | --- | --- | --- |
| `server-simulation` | The server's world, tick by tick | [<!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->59<!-- /worldline:value --> cases](evidence/b1.7.3/vanilla/server-simulation/PIN) | [<!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> cases](evidence/1.2.5/vanilla/server-simulation/PIN) |
| `client-simulation` | The client's ticks, movement and events | [<!-- worldline:value manifest.b173.vanilla.client-simulation.cases -->75<!-- /worldline:value --> cases](evidence/b1.7.3/vanilla/client-simulation/PIN) | [<!-- worldline:value manifest.125.vanilla.client-simulation.cases -->33<!-- /worldline:value --> cases](evidence/1.2.5/vanilla/client-simulation/PIN) |
| `protocol` | Server scenarios played by a client, one result line each | [<!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> scenarios](evidence/b1.7.3/vanilla/protocol/suite.tsv) | [<!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> scenarios](evidence/1.2.5/vanilla/protocol/suite.tsv) |
| `wire` | Full packet transcripts of a session | [one and two clients](evidence/b1.7.3/vanilla/wire/PIN) | [one and two clients](evidence/1.2.5/vanilla/wire/PIN) |
| `worldgen` | Chunk generation, population and lighting | [<!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> traces](evidence/b1.7.3/vanilla/worldgen/PIN) | [<!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> traces](evidence/1.2.5/vanilla/worldgen/PIN) |
| `saves` | Region, level and player files | [<!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases](evidence/b1.7.3/vanilla/saves/PIN) | [<!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases](evidence/1.2.5/vanilla/saves/PIN) |
| `rendering` | What the client draws | [<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> scenes, not pinned yet](docs/STATUS.md) | none |

`protocol` keeps one result line per scenario; `wire` keeps every packet. Mods are recorded the
same way, on their real loader. What each domain covers today and what is missing is in
[status](docs/STATUS.md); how a record is made and checked is in
[evidence domains](docs/reference/domains.md).

## Quick start

```text
java tools/harness/Gate.java                 # checks the repository, no game needed
java tools/harness/Gate.java install-hooks   # versioned git hooks
```

Running the game needs the official JARs in the ignored `local/` tree; see
[running the oracle](docs/guides/running-the-oracle.md). The [docs index](docs/README.md) lists
every page.

## Legal

Worldline never distributes Mojang JARs, assets or decompiled sources. It commits only its own
code, mappings and records. See [LICENSE](LICENSE) and [security](SECURITY.md).

## Credits and licenses

Worldline stands on many open projects: see [credits](docs/reference/credits.md) and
[third-party notices](THIRD_PARTY_NOTICES.md).
