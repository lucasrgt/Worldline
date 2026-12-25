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
| `games` | Comma-separated registered game versions; each must have `games/<game>/artifacts/minecraft-<game>-*.properties` |
| `game` | Default game version for unqualified `<variant>/<domain>` entries |
| `entries` | Comma-separated `<variant>/<domain>` (default game) or `<game>/<variant>/<domain>` keys |
| `<game>.entries` | Optional comma-separated `<variant>/<domain>` keys belonging to `<game>` (keyed `<game>/<variant>/<domain>.*`) |
| `<entry>.title` | One-line name; informational, no code reads it |
| `<entry>.pin` | Path of the entry's PIN; must equal `evidence/<game>/<variant>/<domain>/PIN` |
| `<entry>.evidence` | Comma-separated evidence files the PIN binds |
| `<entry>.evidence.legacy-prefix` | Optional `NEW\|OLD` pairs for files moved since the seal (see [Moving evidence without a reseal](#moving-evidence-without-a-reseal)) |
| `<entry>.producers` | Comma-separated path prefixes whose content decides the evidence; a change under one selects the entry in `--qualify-changed` and `--changed` |
| `<entry>.qualify` | The command that replays the entry (`--qualify-changed` runs it; `--changed` runs it with `--fast`) |
| `<entry>.scoped` | Optional comma-separated prefixes, such as `evidence/b1.7.3/vanilla/protocol/smokes/` and `oracles/protocol/scenarios/`, whose next path segment names one scenario; a change only under it replays those scenarios (`WORLDLINE_QUALIFY_ONLY`) |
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
| `official.server.sha256`, `official.client.sha256` | Must equal `expected.sha256` in `games/<game>/artifacts/minecraft-<game>-*.properties` |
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
| `loader.N`, `library.N`, `mod.N` | `id@sha256` of a descriptor under `loaders/artifacts` (loaders and libraries) or `loaders/mods`; `loader.1` is required |
| `mod.config.dir`, `mod.config.pins` | One of them: a first-party config directory (or `-`), or a `key=value` file the `.cfg` files are generated from |
| `mod.config.sha256` | Required: SHA-256 of the sorted `path<TAB>sha256<LF>` lines of the configuration files |
| `hazard.N`, `hazard.N.reason` | Each nondeterminism hazard the agent may meet, with its reason |
| `loader.jvm.N`, `loader.main`, `loader.mappings`, `loader.remapped`, `loader.remapped.sha256`, `loader.mod-seed` | Launch details of a Knot or seeded run |
| `loader.derived.N` | `ID CONTENT-SHA256 PATH`: an archive a loader writes at run time (the lazuli-loader's remapped mods), pinned by the content hash of its entries; `ID` owns its classes |
| `loader.bridge`, `loader.bridge.mappings`, `loader.bridged.N`, `bridge.native` | A knot variant whose Babric-built mods reach the Ornithe host through the Lazuli loader's StationAPI bridge: the bridge archive, the Babric mappings it reads off the class path, the bytes it must write per mod, and the native variant whose traces each case must equal in Babric names ([the bridge](babric-vs-ornithe.md#11-stationapi-on-ornithe-through-the-lazuli-loader-bridge)) |
| `neutral.mask`, `neutral.difference.<case>`, `neutral.divergence.<case>`, `neutral.divergence.<case>.tick` | How a loader-neutral case may differ from frozen vanilla |
| `equivalent.variant`, `equivalent.<case>.sha256` | Cross-loader equivalence: the reference variant, and for a native-era case the masked hash of its trace ([equivalence](server-simulation/variants.md#cross-loader-equivalence)) |
| `mod.descriptors.dir`, `mod.scripts.dir`, `baseline.variant` | Optional, for local-only variants; no committed PIN has `baseline.variant` |
| `build.reproducible`, `neutral.differences`, `neutral.divergences` | Informational: the probe's reproducible build command (or `-`) and the counts of `neutral.difference.<case>` and `neutral.divergence.<case>` keys. No code reads them |

[Mod variants](server-simulation/variants.md#mod-variants) describes how a run uses them, and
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

The restructure moved every b1.7.3 recorder's evidence under `evidence/` this way: the six moved
entries (server and client simulation, wire for both games, worldgen, saves) carry a
legacy-prefix until their next reseal. Their old spellings are the recorder folders
(`tools/harness/<recorder>/evidence/`) and `smokes/` (now `evidence/b1.7.3/vanilla/protocol/smokes/`) for the controlled-client-tick files.

## Protocol suite

`evidence/b1.7.3/vanilla/protocol/suite.tsv` has one row per frozen server scenario:
`smoke`, `runner`, `signature`, `signal`, separated by tabs, after two `#` comment lines and a
header line. `--qualify protocol` replays the suite rows against the official server JAR, records
each row in `ledger.tsv` and writes `receipt.properties` beside the suite.

## Protocol ledger

`evidence/b1.7.3/vanilla/protocol/ledger.tsv` holds the latest result of each suite row:
`row`, `result`, `key`, `commit`, `game.jdk`, `time`, `attempts`, `detail`, separated by tabs,
after two `#` comment lines and a header line. It is committed but sits outside the PIN, so a run
never changes a frozen hash.

- **Input key.** A row's key is a SHA-256 over its `evidence/b1.7.3/vanilla/protocol/smokes/<id>/`
  and `oracles/protocol/scenarios/<id>/` files, the shared inputs, the official server JAR hash from
  `games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties` and the game JDK. The shared inputs
  are the entry's `producers` without `suite.tsv`, `oracles/protocol/runners/`, `toolchains/`,
  `oracles/protocol/adapters/`, the b1.7.3 client and RetroMCP descriptors in
  `games/b1.7.3/artifacts/`, `games/b1.7.3/mappings/`, `gate/architecture/layers.properties`, and
  every top-level harness source (in `gate/`, `oracles/harness/`, `oracles/server-simulation/` or
  `oracles/protocol/`) that `ExternalConformance.java` reaches by class name. Files enter by path
  and git blob id. The ledger and receipt classes are left out: they record results and never produce them.
- **Replay.** `--qualify protocol` skips a row whose entry is `PASS` under its current key and
  replays every missing, failed, flaky or stale row. `WORLDLINE_QUALIFY_FORCE=1` replays all
  selected rows. A stopped run keeps every row it finished, so the next run resumes.
- **Record.** Each row is written the moment it finishes. A row that fails is replayed alone up to
  `WORLDLINE_QUALIFY_RETRIES` more times (default 2). A first-attempt pass is `PASS`, a later pass
  is `FLAKY`, no pass is `FAIL`; `attempts` lists every attempt and `detail` the last failure.
- **Seal.** `receipt.properties` is derived from the whole ledger, not from one run. `passed`,
  `flaky` and `failed` count rows whose entry has the current key, `stale` rows whose entry has
  another key, `missing` rows with no entry. `sealed=true` only when every suite row is `PASS`. A
  `FLAKY` row keeps the seal open and is replayed by the next run; it never discards other rows.
- **Subsets.** `WORLDLINE_QUALIFY_ONLY` narrows the rows a run may replay. Only those entries
  change, and the receipt still states every row.
- **Import.** `java gate/Gate.java --qualify-import REPORT COMMIT GAME-JDK` records each
  `PASS` row of an earlier run's `.worldline/external-conformance/report.tsv` under the row's key at
  `COMMIT`. A row whose inputs changed since then is recorded but counts as stale. An entry that
  already has the current key is kept.

## Case ledgers

The protocol ledger is one use of the shared case ledger (`oracles/harness/CaseLedger.java`). The
client lockstep (`verify`, `connect-verify`, `verify-VARIANT`), the server lockstep (`verify`,
`verify-VARIANT`) and the JDK reseal keep one each, in the same format with a `case` (or `step`)
first column. A lockstep ledger is `ledger.tsv` beside the entry's PIN, outside the PIN's evidence
list.

- **Input key.** A lockstep case's key (`ManifestCaseKeys`) covers its own files (every file whose
  path is the script's stem followed by `.`), the entry's `producers` and PIN, the runner sources
  and the top-level harness sources they reach by class name, the game JDK, and for a variant its
  line of `traces.sha256`. Files enter by path and git blob id. Ledger, receipt and cache classes
  stay out.
- **Replay, record, retry.** A verify skips a case that holds a `PASS` under its current key,
  records each case as it finishes, keeps going after a divergence, and replays a failed case
  alone up to `WORLDLINE_CASE_RETRIES` more times (default 2): `PASS`, `FLAKY` or `FAIL` as in the
  protocol ledger. Cases whose last result was not `PASS` run first, then the longest.
  `WORLDLINE_CASE_FORCE=1` replays current passes too.
- **Seal.** The verify receipt is written only when every case of the list holds a `PASS` under its
  current key; it then lists each skipped case's frozen hash. A run that does not seal fails and
  names the cases to rerun.
- **Subsets.** `WORLDLINE_CASE_ONLY` (a regex over case ids: the script name, `connect/NAME` for
  connect scripts, the manifest case name for a loader-neutral variant) narrows the cases a run may
  replay. Fast mode and coverage runs keep the plain loop and honour `WORLDLINE_CASE_ONLY`; a freeze
  refuses it.
- **Preflight.** Before a verify starts a JVM, and in the default gate as `case-preflight`, every
  case has its script and frozen hash and every key computes.
- **Shared cache.** With `WORLDLINE_CASE_STORE` set to a directory or a `gs://` prefix, every
  first-attempt `PASS` is published once as `results/SUITE/KEY`, and a run on any host takes a
  cached `PASS` for the same key instead of replaying the case. Only `PASS` is shared.
- **Side under test.** With `WORLDLINE_SIDE_UNDER_TEST=1`, a vanilla lockstep case also keeps a key
  per twin in `ledger-sides.tsv`: the case key without the paths only the other twin reads (the
  server `official/` and `mapped/` sources, the RetroMCP descriptors). When only one twin's key
  changed since the case last passed, its first attempt runs that twin twice against the frozen
  hash. Retries run both twins.
- **Dependencies.** With `WORLDLINE_CASE_DEPENDENCIES=record`, each passing attempt logs the classes
  its game JVMs and the runner JVM load. The sources of those classes, closed over the class names
  they use, are kept in `dependencies.tsv` beside the ledger. A case with a recorded set keys only
  on the Java sources in it and on every non-Java input, so an edit of an unused source moves no
  key. A case without a set keys on every source.
- **Events.** Each start, finish, retry, skip, cache hit and seal is appended as one JSON object
  to `.worldline/events/SUITE.jsonl`; `WORLDLINE_EVENTS=stdout` also prints it, `off` writes none.

`--qualify-changed` replays a lockstep entry only when its ledger lacks a current `PASS`, and
only those cases. The fleet (`java gate/Gate.java --fleet`, [Gate CLI](gate.md)) spreads the
cases of several entries over workers through the same store.

Every scenario boots its own official server in a fresh workspace. This is the isolation
contract: a scenario may share a server with others only if its descriptor says
`isolation=shared` and a replay shows the same signal and signature in shared and fresh mode.
No scenario says so today. Of the <!-- worldline:value protocol.b173.replayable -->577<!-- /worldline:value --> replayable rows (<!-- worldline:value protocol.b173.replayable_m -->520<!-- /worldline:value --> legacy/redstone/atlas rows and <!-- worldline:value protocol.b173.replayable_b173 -->57<!-- /worldline:value --> `b173-*` conformance cycles, <!-- worldline:value protocol.b173.replayable_provider -->24<!-- /worldline:value --> with TestKit `provider=` fields), each restarts its server, sends console commands, writes world files before boot, builds fixtures at fixed coordinates that appear in signals, runs inside a TestKit provider / fresh-world spawn session (m21 to m30, m65), or runs a twin differential / bootstrap / atlas check.

A frozen value is replayed, never edited to make a replay pass. When the official server cannot
produce a frozen value after a faithful repair, the value was frozen wrong: it is refrozen to the
official output with an `Evidence-Change:` reason that names the commit that wrote it.
