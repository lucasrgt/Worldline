# Worldline

Worldline runs the official Minecraft Beta 1.7.3 client and dedicated-server JARs headless,
records what they do, and freezes that behavior as evidence. Reimplementations such as
[Lazuli](https://github.com/lucasrgt/lazuli-mc) test themselves against it.

Every recorder runs two twins of the game: the untouched official JAR and a RetroMCP-mapped build.
Evidence is frozen only when they match, and each (variant, domain) entry is pinned to the content
hash of its evidence and to the official JAR hashes.

## Domains

| Domain | Evidence |
| --- | --- |
| `server-simulation` | Tick-by-tick lockstep traces of the dedicated server |
| `client-simulation` | Controlled client ticks and movement traces |
| `protocol` | 587 frozen dedicated-server scenarios over Protocol 14 |
| `worldgen` | Per-chunk generation, population and lighting digests |
| `saves` | Region, level and player file digests and NBT schemas |
| `rendering` | Not yet evidenced |

Mods are a variant of each domain, recorded on their real loader. See [status](docs/STATUS.md)
for what each entry covers today.

## Quick start

```text
java tools/harness/Gate.java                 # static gate, no game needed
java tools/harness/Gate.java install-hooks   # versioned git hooks
```

Running the game needs the official JARs in the ignored `local/` tree; see
[running the oracle](docs/guides/running-the-oracle.md).

## Layout

`evidence/` holds the manifest and PINs, `smokes/` the frozen scenarios, `tools/harness/` the gate
and recorders, `adapters/` the game drivers, `modules/` Worldline's libraries and `testkit/` the
TestKit product. The [architecture](docs/concepts/architecture.md) page has the full map and the
[docs index](docs/README.md) lists every page.

## Legal

Worldline never distributes Mojang JARs, assets or decompiled sources. It commits only its own
code, mappings and evidence. See [LICENSE](LICENSE).

## Credits and licenses

Worldline stands on many open projects: see [credits](docs/reference/credits.md) and
[third-party notices](THIRD_PARTY_NOTICES.md).
