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
| `<entry>.title` | One-line name; informational, no code reads it |
| `<entry>.pin` | Path of the entry's PIN; must equal `evidence/<game>/<variant>/<domain>/PIN` |
| `<entry>.evidence` | Comma-separated evidence files the PIN binds |
| `<entry>.evidence.legacy-prefix` | Optional `NEW\|OLD` pairs for files moved since the seal (see [Moving evidence without a reseal](#moving-evidence-without-a-reseal)) |
| `<entry>.producers` | Comma-separated path prefixes whose content decides the evidence; a change under one selects the entry in `--qualify-changed` and `--changed` |
| `<entry>.qualify` | The command that replays the entry (`--qualify-changed` runs it; `--changed` runs it with `--fast`) |
| `<entry>.scoped` | Optional prefix, such as `evidence/b1.7.3/vanilla/protocol/smokes/`, whose next path segment names one scenario; a change only under it replays those scenarios (`WORLDLINE_QUALIFY_ONLY`) |
| `<entry>.cases`, `<entry>.case.<name>` | Named cases and the path stem of their files |

Case names are semantic. Until Lazuli reads the manifest, `server-simulation` maps its cases to
the published lockstep files: `world-only` to `evidence/b1.7.3/vanilla/server-simulation/m1-world.*` and
`generated-inputs` to `evidence/b1.7.3/vanilla/server-simulation/m2-inputs.*`.

## PIN

A PIN is a `.properties` file: `schema=2` for the `vanilla` variant, `schema=3` for any other
(see [Schema 3](#schema-3-a-loader-or-mod-set)).

| Field | Meaning |
| --- | --- |
| `game`, `variant`, `domain` | The entry this PIN belongs to; must match the manifest key |
| `official.server.sha256`, `official.client.sha256` | Must equal `expected.sha256` in `artifacts/minecraft-<game>-*.properties` |
| `mapped.twin` | The mapped twin used, or `none` |
| `jdk` | The game JDK the twins of the evidence ran on, `temurin-VERSION`: the canonical Temurin 8 or JDK 21 ([game JDK](game-jdk.md)) |
| `jdk.secondary` | Only on an entry that stays on JDK 21: why |
| `evidence.sha256` | SHA-256 of the sorted `path<TAB>sha256<LF>` lines of the entry's evidence files |
| `inputs` | What drives the evidence, in words |
| `twins` | Twins that produced matching output, for example `official,mapped` |
| `divergence` | Number of unexplained mismatches; must be `0` |
| `coverage.<metric>` | Measured coverage as `covered/total` |
| `coverage.floor.<metric>` | Minimum percentage for that metric |
| `qualified.commit` | The commit the evidence was last qualified at. `--qualify-changed` (`ChangedDomains`) replays the entry when a producer changed since it; a commit git cannot resolve replays the whole domain |

### Schema 3: a loader or mod set

A PIN whose `variant` is not `vanilla` is `schema=3`, and only such a PIN is. It keeps every
schema-2 field and adds the loader and mod set the evidence ran with. `EvidencePin.modSetKeys` is
the one rule for these keys: the PIN verify (`EvidencePin.modSet`) and the server-simulation run
(`ServerLockstepVariant`) both call it, so neither accepts a PIN the other refuses.

| Field | Meaning |
| --- | --- |
| `claim` | Required: `loader-neutral` (the vanilla cases under the loader) or `native-era` (the mod's own scripts) |
| `loader.launch` | Required: `jar-mod` (the loader on the server JAR's classpath) or `knot` (Fabric Knot) |
| `loader.hooks` | Required: the agent's loader hook family, such as `none`, `modloadermp`, `stationapi` or `forge125` |
| `loader.N`, `library.N`, `mod.N` | `id@sha256` of a descriptor under `artifacts/loaders` (loaders and libraries) or `artifacts/mods`; `loader.1` is required |
| `mod.config.dir`, `mod.config.pins` | One of them: a first-party config directory (or `-`), or a `key=value` file the `.cfg` files are generated from |
| `mod.config.sha256` | Required: SHA-256 of the sorted `path<TAB>sha256<LF>` lines of the configuration files |
| `hazard.N`, `hazard.N.reason` | Each nondeterminism hazard the agent may meet, with its reason |
| `loader.jvm.N`, `loader.main`, `loader.mappings`, `loader.remapped`, `loader.remapped.sha256`, `loader.mod-seed` | Launch details of a Knot or seeded run |
| `loader.derived.N` | `ID CONTENT-SHA256 PATH`: an archive a loader writes at run time (the lazuli-loader's remapped mods), pinned by the content hash of its entries; `ID` owns its classes |
| `loader.bridge`, `loader.bridge.mappings`, `loader.bridged.N`, `bridge.native` | A knot variant whose Babric-built mods reach the Ornithe host through the Lazuli loader's StationAPI bridge: the bridge archive, the Babric mappings it reads off the class path, the bytes it must write per mod, and the native variant whose traces each case must equal in Babric names ([the bridge](babric-vs-ornithe.md#11-stationapi-on-ornithe-through-the-lazuli-loader-bridge)) |
| `neutral.mask`, `neutral.difference.<case>`, `neutral.divergence.<case>`, `neutral.divergence.<case>.tick` | How a loader-neutral case may differ from frozen vanilla |
| `equivalent.variant`, `equivalent.<case>.sha256` | Cross-loader equivalence: the reference variant, and for a native-era case the masked hash of its trace ([equivalence](server-simulation.md#cross-loader-equivalence)) |
| `mod.descriptors.dir`, `mod.scripts.dir`, `baseline.variant` | Optional, for local-only variants; no committed PIN has `baseline.variant` |
| `build.reproducible`, `neutral.differences`, `neutral.divergences` | Informational: the probe's reproducible build command (or `-`) and the counts of `neutral.difference.<case>` and `neutral.divergence.<case>` keys. No code reads them |

[Mod variants](server-simulation.md#mod-variants) describes how a run uses them, and
`contracts/formats/evidence-pin.format` lists every key with its type.

`EvidencePin verify` runs in the default gate. After a reviewed evidence change, rewrite the hash
with `java -cp .worldline/gate/classes EvidencePin seal [game/]<variant>/<domain>` and commit the
PIN with an `Evidence-Change:` trailer.

## Moving evidence without a reseal

`evidence.sha256` hashes each file's path as well as its bytes, so moving a file changes the hash
even when its bytes stay the same. To move files without a reseal, add a legacy-prefix to the
entry in the manifest:

```properties
vanilla/wire.evidence=evidence/b1.7.3/vanilla/wire/session.trace,evidence/b1.7.3/vanilla/wire/multi/session.trace,...
vanilla/wire.evidence.legacy-prefix=evidence/b1.7.3/vanilla/wire/|tools/harness/wire/evidence/,evidence/b1.7.3/vanilla/wire/multi/|tools/harness/wire/evidence/b1.7.3-multi/
```

| Rule | Meaning |
| --- | --- |
| `<entry>.evidence.legacy-prefix` | Comma-separated `NEW\|OLD` pairs. It says the PIN was sealed while these files lived under `OLD` |
| Hashing | `<entry>.evidence` lists the real, current paths. When a listed path starts with `NEW` (the longest matching `NEW` wins), EvidencePin and VerifyReceipt hash it as `OLD` plus the rest of the path |
| Pairs | Both prefixes are relative directories that end in `/`, differ from each other, and contain no `..` or `//`. A `NEW` appears at most once |
| Fails | A pair that matches no listed file (a stale mapping), a key for an entry the manifest does not list, a wrong `OLD` (the hash drifts), a moved file without a pair (the hash drifts), and two files hashed under the same path |
| Removal | `EvidencePin seal` hashes the real paths and deletes the entry's key from the manifest. Reseals and new PINs never carry one |

Only a PIN sealed before the move gets a legacy-prefix. The key stays until that entry's next
reseal. That reseal is the only way to remove it, because deleting the key alone makes the hash
drift. The PIN file itself does not change in the move.

The gate self-test `EvidencePinLegacyTest` copies the real b1.7.3 worldgen and wire entries into
a temp tree. It moves their files, then checks two things: that both hashes and a new receipt
still match, and that each failure case above fails.

`java -cp .worldline/gate/classes EvidenceMoveDryRun [OUT_DIR]` rehearses the restructure's moves
on a temp copy of the tracked tree and runs `EvidencePin verify` on it. The real tree is never
written. It writes three files:

- `phase2-moves.tsv`: every old and new path, and the entries that hash each one;
- `phase2-manifest.properties`: the rewritten manifest;
- `phase2-immovable.tsv`: every repository path that a hashed file names in its own bytes. Those
  bytes cannot change, so a named path such as `tools/harness/Gate.java` or
  `docs/history/1.x/REMOVED.md` has to keep existing.

## Protocol suite

`evidence/b1.7.3/vanilla/protocol/suite.tsv` has one row per frozen server scenario:
`smoke`, `runner`, `signature`, `signal`, separated by tabs, after two `#` comment lines and a
header line. `--qualify protocol` replays all qualified suite runners and writes
`receipt.properties` beside the suite.

Every scenario boots its own official server in a fresh workspace. This is the isolation
contract: a scenario may share a server with others only if its descriptor says
`isolation=shared` and a replay shows the same signal and signature in shared and fresh mode.
No scenario says so today. Of the <!-- worldline:value protocol.b173.replayable -->577<!-- /worldline:value --> replayable rows (<!-- worldline:value protocol.b173.replayable_m -->520<!-- /worldline:value --> legacy/redstone/atlas rows and <!-- worldline:value protocol.b173.replayable_b173 -->57<!-- /worldline:value --> `b173-*` conformance cycles, <!-- worldline:value protocol.b173.replayable_provider -->24<!-- /worldline:value --> with TestKit `provider=` fields), each restarts its server, sends console commands, writes world files before boot, builds fixtures at fixed coordinates that appear in signals, runs inside a TestKit provider / fresh-world spawn session (m21 to m30, m65), or runs a twin differential / bootstrap / atlas check.

A frozen value is replayed, never edited to make a replay pass. When the official server cannot
produce a frozen value after a faithful repair, the value was frozen wrong: it is refrozen to the
official output with an `Evidence-Change:` reason that names the commit that wrote it.
