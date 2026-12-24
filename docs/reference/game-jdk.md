---
title: Game JDK
description: The canonical Temurin 8 game JDK, the secondary JDK 21, how PINs, receipts, freeze proofs and verify-fast record it, and the reseal command.
status: stable
since: 2.0
---

# Game JDK

The harness always runs on JDK 21. The twins it starts (the official JAR and the RetroMCP
recompile of every oracle) run on the game JDK. Some frozen hashes depend on that JDK: thread
names, a gzip header byte, a `DataOutputStream` flush boundary, `HashSet` capacity, one-ULP
`Math` intrinsics, date formatting (root causes R1 to R8 of the
[cross-JDK matrix](cross-jdk-matrix.md)). Every hash therefore belongs to one game JDK, and
Worldline records which.

## The pin

`toolchains/artifacts/game-jdk.properties` declares it (read by `oracles/harness/GameJdk.java`):

| Key | Value |
| --- | --- |
| `canonical.version` | `1.8.0_514-b01`, Eclipse Temurin 8, the Java line the games shipped on |
| `canonical.archive`, `.sha256`, `.url` | The Temurin archive, its SHA-256 and its download |
| `canonical.local.path` | `local/toolchains/jdk8`, where a checkout unpacks it |
| `secondary.major` | `21`: the harness JDK, verified and documented as secondary |
| `secondary.entries` | Entries that stay on JDK 21, each PIN saying why in `jdk.secondary` |
| `unpinned.jdk` | The game JDK of evidence without a PIN: render scenes and options, census |
| `evidence` | `pending` until the reseal lands, then `canonical` |

A twin is canonical when `WORLDLINE_TWIN_JAVA` (or `WORLDLINE_GAME_JAVA`) names a JDK whose
`java -version` build is exactly `canonical.version`. Without the variable the twins run on the
harness JDK 21.

## Secondary entries

| Entry | Reason |
| --- | --- |
| `stationapi`, `stationapi+probe` server and client simulation | StationAPI and Babric ship Java 17 bytecode |
| `ornithe+probe` server simulation | The probe mod ships Java 17 bytecode |
| `modloadermp`, `modloadermp+probe`, `forge-1.0.6` client simulation | `ClientstepVariantTwins` launches the jar-mod client twins on the harness JDK; it has no Java 8 path yet |

A loader-neutral variant is compared with vanilla on the same game JDK: when the vanilla PIN names
another JDK than the variant's run (a secondary entry after the reseal), the run replays vanilla
on its own JDK first and compares with that.

A server-simulation variant below its minimum JDK prints `WORLDLINE_JDK_REQUIREMENT ...
status=DECLARED_INCOMPATIBLE` and skips its verify; its freeze fails. A client variant refuses any
`WORLDLINE_TWIN_JAVA`.

## Who may freeze

A freeze and a full verify that writes a receipt need a twin that records evidence: the harness
JDK 21 (no variable) or the canonical build (`TwinJava.recordsEvidence`). Any other twin JDK only
compares: each case that differs prints `[DIFF jdkN]` and the run fails, without a receipt.

## What records the JDK

| Record | Key | Written by |
| --- | --- | --- |
| PIN | `jdk=temurin-VERSION` | `EvidencePin seal`, from the receipts of the sealed evidence |
| Receipt | `jdk` (harness), `game.jdk` (twins) | `VerifyReceipt.write`; a seal copies the PIN's |
| Protocol receipt | `jdk`, `game.jdk` | `ExternalConformance --qualify`, `Protocol29Runner freeze` |

A receipt written before `game.jdk` existed ran its twins on its harness JDK, so `GameJdk.receiptJdk`
reads `jdk` for it. A seal sets the PIN to the canonical build when a full receipt of the sealed
evidence ran on it (else to the one other build such receipts name, else it keeps the PIN's
value) and drops every receipt of another game JDK.

## Observed hashes

A receipt exists only for a passing full run on a JDK that records evidence. Every verify and
freeze also writes `.worldline/observed/TARGET/COMMAND.properties` (`-fast` before `.properties`
in fast mode; `oracles/harness/ObservedHashes.java`), whatever the game JDK and whether the run
passed: `game.jdk`, `jdk`, `mode`, `result` (`MATCH`, `DIFF N` or `FROZE`), `case.NAME=SHA256` for
every case that produced a hash and `frozen.NAME=SHA256` for each case that differs. A run with
differing cases still runs every case (every wire session of `--all`), reports each and fails at
the end. The
file is a local run output, never evidence: no gate, seal or proof reads it.

| Target | Oracle |
| --- | --- |
| `[1.2.5/]vanilla/server-simulation`, `vanilla/lighting`, `[1.2.5/]VARIANT/server-simulation` | server lockstep |
| `[1.2.5/]vanilla/client-simulation`, `...#connect`, `...#window`, `VARIANT/client-simulation` | client lockstep |
| `[1.2.5/]vanilla/worldgen`, `[1.2.5/]vanilla/saves`, `[1.2.5/]vanilla/wire` | terrain, saves, wire (`COMMAND-SESSION` per session) |
| `1.2.5/vanilla/protocol`, `render`, `render#options`, `census` | Protocol 29, render, entity and item census |
| `vanilla/protocol` | `--qualify protocol`: each smoke's `PASS` or `FAIL` (it checks a signature, not a hash) |

The case names are the receipts' `case.NAME` keys.

## What the gate checks

`EvidencePin verify` (part of the default gate) checks each PIN through `GameJdk.checkPin`:

- `jdk` is `temurin-` plus the exact canonical build, or a JDK 21 build;
- `jdk.secondary` is present exactly on the entries of `secondary.entries`, which name JDK 21;
- once `evidence=canonical`, every other PIN names the canonical build;
- every receipt beside a PIN ran on its game JDK: the same build for the canonical JDK, the same
  major for JDK 21.

It prints the PINs per game JDK, for example
`evidence game JDK: {temurin-21.0.13+9=25}, canonical temurin-1.8.0_514-b01 (reseal pending)`.
`java oracles/harness/GameJdk.java status` lists every entry with its JDK and what the reseal still
has to move.

## Freeze proofs

A freeze reuses a case's 4/4 proof ([FreezeProof](../guides/verifying-changes-quickly.md)) only
when the receipt ran on the running harness JDK (it compiles the mapped twin and hashes) and on
the running game JDK (`game.jdk`, else `jdk`, against `TwinJava.version`). A change of either
runs every case 4/4; `toolchains/artifacts/game-jdk.properties` is also under `artifacts/`, which
every proof covers.

## Verify-fast

`Gate.java --changed` and its canary start each selected oracle on the JDK its evidence belongs
to (`GameJdk.selectTwin`): a PIN on JDK 21 runs without `WORLDLINE_TWIN_JAVA`, a PIN on the
canonical build runs with `WORLDLINE_TWIN_JAVA=local/toolchains/jdk8`, and a missing canonical JDK
fails before the oracle starts. Each target prints its game JDK. A direct oracle call
(`ORACLE verify --fast`) uses whatever `WORLDLINE_TWIN_JAVA` says; on canonical evidence set it.

## Reseal

```text
java gate/Gate.java --reseal-jdk --plan     # the steps and which are done
java gate/Gate.java --reseal-jdk            # every step that runs headless on any host
java gate/Gate.java --reseal-jdk --local    # on the owner's PC: those plus window, realtime and render
java gate/Gate.java --reseal-jdk STEP...    # named steps only
java gate/Gate.java --reseal-jdk --seal     # EvidencePin seal of each finished entry
java gate/Gate.java --reseal-jdk --adopt-markers  # record old STEP.done markers in the step ledger
```

Each step runs one freeze with `WORLDLINE_TWIN_JAVA` on the canonical JDK (checked against
`canonical.version` first) and `WORLDLINE_FREEZE_FULL=1` and logs to
`.worldline/reseal-jdk/STEP.log`. Steps run in order; the loader variants come after the vanilla
server simulation they are compared with.

Each finished step is recorded in `.worldline/reseal-jdk/ledger.tsv`, a
[case ledger](evidence.md#case-ledgers) with one line per step. A step's key covers its command,
the canonical JDK and the files of its entries' `producers`; it never covers the evidence a freeze
writes. A step is done when it holds a `PASS` under its current key, so a stopped reseal resumes,
and a step whose inputs changed since it ran runs again. `--plan` shows `done`, `stale`, `fail`
or `-` per step. `--adopt-markers` records the old unkeyed `STEP.done` markers as passes under the
current keys, once, when asked.

| Step | Command | Entry | Host |
| --- | --- | --- | --- |
| `gate` | `Gate.java` (the static gate; builds the modules `protocol-b173` replays) | none | any |
| `server-b173` | `Gate.java --server-lockstep freeze` | `vanilla/server-simulation` | any |
| `server-b173-lighting` | `--server-lockstep freeze-lighting` | `vanilla/lighting` | any |
| `server-b173-VARIANT` for `modloadermp`, `lazuli-loader` and `lazuli-loader+modloadermp`, for `+probe`, `+packdoctor` and `+jarmod` on the two ModLoaderMP bases, and for `ornithe` | `--server-lockstep freeze-VARIANT` | the variant | any |
| `server-125`, `server-125-forge`, `-forge+packdoctor`, `-forge+bridgeprobe`, `-ornithe` | `--server-lockstep freeze[-VARIANT] --game 1.2.5` | 1.2.5 server simulation | any |
| `client-b173`, `client-b173-connect`, `client-125` | `ClientLockstep.java [connect-]freeze [--game 1.2.5]` | client simulation | any |
| `client-b173-window` | `ClientLockstep.java window-freeze` | `vanilla/client-simulation` | owner's PC |
| `client-b173-seams`, `client-125-seams` | `ClientLockstep.java [--game 1.2.5] seams-freeze` | client seams | any |
| `wire-b173`, `wire-125` | `WireOracle.java freeze [--game 1.2.5] --all` | wire | any |
| `saves-b173`, `saves-125` | `SavesOracle.java freeze [--game 1.2.5]` | saves | any |
| `worldgen-b173`, `worldgen-125` | `TerrainOracle.java freeze [--game 1.2.5]` | worldgen | any |
| `protocol-b173` | `Gate.java --qualify protocol` | `vanilla/protocol` | any |
| `protocol-125`, `protocol-125-forge` | `Protocol29Oracle.java freeze [--variant forge-1.2.5]` | 1.2.5 protocol | any |
| `realtime` | `RealtimeOracle.java freeze` | `vanilla/realtime` | a machine without other load |
| `census` | `EntityItemCensus.java freeze` | unpinned | any |
| `render`, `render-options` | `RenderOracle.java freeze`, `options-freeze` | unpinned | owner's PC (pinned Mesa) |

Every PIN of the manifest belongs to a step or to `secondary.entries`; the harness self-test
`GameJdkResealTest` fails on one that belongs to neither.

`--seal` seals only entries all of whose steps are done, so `vanilla/client-simulation` waits
for the window step. After `--local` and `--seal` on the owner's PC, set `unpinned.jdk` to the
canonical build and `evidence=canonical`, then run the default gate. Review the evidence diff
against the root causes of the [cross-JDK matrix](cross-jdk-matrix.md) before committing it.
