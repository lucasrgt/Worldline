---
title: Evidence manifest and PIN format
description: How evidence files are listed, hashed and bound to the official JARs.
status: stable
since: 2.0
---

# Evidence manifest and PIN format

## Manifest

`evidence/manifest.properties` lists every `(game, variant, domain)` entry across registered game
versions (`b1.7.3`, `1.2.5`).

```properties
schema=2
games=b1.7.3,1.2.5
game=b1.7.3
entries=vanilla/server-simulation,vanilla/protocol,...
vanilla/protocol.title=Protocol and dedicated-server suite
vanilla/protocol.pin=evidence/b1.7.3/vanilla/protocol/PIN
vanilla/protocol.evidence=evidence/b1.7.3/vanilla/protocol/suite.tsv
1.2.5.entries=
```

| Key | Meaning |
| --- | --- |
| `schema` | Manifest format version, `2` (multi-game; `1` remains accepted for single-game manifests) |
| `games` | Comma-separated registered game versions; each must have `artifacts/minecraft-<game>-*.properties` |
| `game` | Default game version for unqualified `<variant>/<domain>` entries |
| `entries` | Comma-separated `<variant>/<domain>` (default game) or `<game>/<variant>/<domain>` keys |
| `<game>.entries` | Optional comma-separated `<variant>/<domain>` keys belonging to `<game>` (keyed `<game>/<variant>/<domain>.*`) |
| `<entry>.title` | One-line name |
| `<entry>.pin` | Path of the entry's PIN; must equal `evidence/<game>/<variant>/<domain>/PIN` |
| `<entry>.evidence` | Comma-separated evidence files the PIN binds |
| `<entry>.cases`, `<entry>.case.<name>` | Named cases and the path stem of their files |

Case names are semantic. Until Lazuli reads the manifest, `server-simulation` maps its cases to
the published lockstep files: `world-only` to `tools/harness/lockstep/evidence/m1-world.*` and
`generated-inputs` to `tools/harness/lockstep/evidence/m2-inputs.*`.

## PIN

A PIN is a `.properties` file, `schema=2`.

| Field | Meaning |
| --- | --- |
| `game`, `variant`, `domain` | The entry this PIN belongs to; must match the manifest key |
| `official.server.sha256`, `official.client.sha256` | Must equal `expected.sha256` in `artifacts/minecraft-<game>-*.properties` |
| `mapped.twin` | The mapped twin used, or `none` |
| `jdk` | The JDK the evidence was produced with |
| `evidence.sha256` | SHA-256 of the sorted `path<TAB>sha256<LF>` lines of the entry's evidence files |
| `inputs` | What drives the evidence, in words |
| `twins` | Twins that produced matching output, for example `official,mapped` |
| `divergence` | Number of unexplained mismatches; must be `0` |
| `coverage.<metric>` | Measured coverage as `covered/total` |
| `coverage.floor.<metric>` | Minimum percentage for that metric |
| `qualified.commit` | Informational: the commit the evidence was produced at |

`EvidencePin verify` runs in the default gate. After a reviewed evidence change, rewrite the hash
with `java -cp .worldline/gate/classes EvidencePin seal [game/]<variant>/<domain>` and commit the
PIN with an `Evidence-Change:` trailer.

## Protocol suite

`evidence/b1.7.3/vanilla/protocol/suite.tsv` has one row per frozen server scenario:
`smoke`, `runner`, `signature`, `signal`, separated by tabs, after two `#` comment lines and a
header line. `--qualify protocol` replays the `DataDrivenCycle` rows and writes
`receipt.properties` beside the suite.
