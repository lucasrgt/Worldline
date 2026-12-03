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
| `server-simulation` | The server's world, tick by tick | [27 cases](evidence/b1.7.3/vanilla/server-simulation/PIN) | [7 cases](evidence/1.2.5/vanilla/server-simulation/PIN) |
| `client-simulation` | The client's ticks, movement and events | [45 scripts](evidence/b1.7.3/vanilla/client-simulation/PIN) | [6 cases](evidence/1.2.5/vanilla/client-simulation/PIN) |
| `protocol` | Server scenarios played by a client, one result line each | [577 scenarios](evidence/b1.7.3/vanilla/protocol/suite.tsv) | none |
| `wire` | Full packet transcripts of a session | [one and two clients](evidence/b1.7.3/vanilla/wire/PIN) | [one and two clients](evidence/1.2.5/vanilla/wire/PIN) |
| `worldgen` | Chunk generation, population and lighting | [61 traces](evidence/b1.7.3/vanilla/worldgen/PIN) | [seed suites](evidence/1.2.5/vanilla/worldgen/PIN) |
| `saves` | Region, level and player files | [save cases](evidence/b1.7.3/vanilla/saves/PIN) | [save cases](evidence/1.2.5/vanilla/saves/PIN) |
| `rendering` | What the client draws | [recorded, not pinned yet](docs/STATUS.md) | none |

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
