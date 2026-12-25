---
title: Gate CLI
description: The one entry point for verification and evidence commands.
status: stable
since: 2.0
---

# Gate CLI

Run every command from the repository root on JDK 21.

| Command | What it does | Needs the official JARs |
| --- | --- | --- |
| `java gate/Gate.java` | Default static gate: consumer contract, PINs, budgets, ratchets, builds, tests | No |
| `java gate/Gate.java --changed [BASE]` | Default gate, then verify-fast of each oracle whose inputs changed since `BASE`; see [verifying changes quickly](../guides/verifying-changes-quickly.md) | Yes, when an oracle is selected |
| `java gate/Gate.java --runtime` | Static gate plus local JAR, mapping and toolchain verification | Yes |
| `java gate/Gate.java --qualify DOMAIN [--variant ID]` | Replays a domain's evidence against the official JAR and writes a receipt; `protocol` on `vanilla` today | Yes |
| `java gate/Gate.java --qualify protocol --preflight` | Builds the plan of every protocol row without starting a JVM; see below | No |
| `java gate/Gate.java --qualify-import REPORT COMMIT GAME-JDK` | Records the passing rows of an earlier protocol run's `report.tsv` in the [protocol ledger](evidence.md#protocol-ledger) | No |
| `java gate/Gate.java --qualify-changed` | Runs the `qualify` command of each domain whose `producers` changed since its PIN's `qualified.commit`; see below | Yes |
| `java gate/Gate.java --server-lockstep SELECTOR` | Server lockstep recorder; see [server lockstep](server-simulation.md); `verify[-VARIANT] --fast` runs the official JAR once per case | Yes |
| `java gate/Gate.java --external-conformance SELECTOR` | Replays server scenarios against `WORLDLINE_EXTERNAL_SERVER`; see [external conformance](external-conformance.md) | Yes |
| `java gate/Gate.java --reseal-jdk [--plan\|--local\|--seal\|STEP...]` | Freezes every domain again on the canonical game JDK and seals the finished entries; see [game JDK](game-jdk.md#reseal) | Yes |
| `java gate/Gate.java --fleet COMMAND RUN ...` | Spreads ledger cases over workers; see below | Yes, for `work` |
| `java gate/Gate.java install-hooks` | Points `core.hooksPath` at `.githooks/` | No |
| `java gate/RunHistory.java [N]` | Lists the last recorded gate runs and compares the step times of the newest; see below | No |
| `java gate/FlakeHistory.java [DAYS]` | Lists the cases that were flaky or failed in the case events of the last `DAYS` days; see [diagnosing harness failures](../guides/diagnosing-harness-failures.md#flaky-cases) | No |
| `java gate/Prerequisites.java [--json]` | Lists what the default gate needs from this machine and what is missing; see below | No |
| `java oracles/worldgen/TerrainOracle.java verify` | World generation twins; see [terrain oracle](worldgen.md) | Yes |
| `java oracles/saves/SavesOracle.java verify` | Save-format twins; see [saves oracle](saves.md) | Yes |
| `java oracles/realtime/RealtimeOracle.java verify [--server EXE]` | Wall-clock timing against the frozen tolerance bands; see [real-time](realtime.md) | Yes |

Every oracle's `verify` takes `--fast` (or `WORLDLINE_VERIFY=fast`): the official JAR once per
case, compared with the frozen hash, results marked `mode=fast`. Freeze, seal, qualify, coverage
and ad-hoc commands refuse it.

`--qualify` honours `WORLDLINE_EXTERNAL_JOBS` (parallel scenarios) and `WORLDLINE_QUALIFY_ONLY`
(a regex over scenario ids). `--qualify protocol` records each row in the
[protocol ledger](evidence.md#protocol-ledger) as it finishes and skips rows that already pass
under their current input key; `WORLDLINE_QUALIFY_FORCE=1` replays them anyway, and
`WORLDLINE_QUALIFY_RETRIES` (default 2) sets how often a failed row is replayed alone.

Before it starts any JVM, `--qualify protocol` runs the protocol preflight on the selected rows and
stops if one fails. For each row the preflight:

- loads `smoke.properties` and resolves `runner.source`;
- builds the runner's plan, which validates `cycle.inputs`, the composite nested sources and the
  native source closure;
- checks that every repository path in the descriptor exists, and that no value names a
  pre-restructure root (`adapters/`, `modules/`, `smokes/`, `artifacts/`, `testkit/`);
- checks the declared products against the configured modules;
- computes the row key.

It lists every bad row and takes seconds. `--qualify protocol --preflight` runs it alone on every
row, and the default gate runs it as the `protocol-preflight` step.

The default gate never starts Minecraft. It writes `.worldline/reports/verify.json`: the result, the
commit, the branch, whether the tree was dirty, the result and wall time of each step, and how many
modules and test suites it had to compile or run instead of restoring them from the cache. Each run
also appends one line to `.worldline/reports/runs.jsonl`. `java gate/RunHistory.java [N]` lists the
last `N` runs (10 without `N`) and prints the step times of the newest run, each with its change
from the run before it that had the same profile.

A client or server lockstep entry keeps a [case ledger](evidence.md#case-ledgers):
`--qualify-changed` replays it only when the ledger lacks a current `PASS`, and only those cases,
through `WORLDLINE_CASE_ONLY`. For the other entries:

`--qualify-changed` reads `<entry>.producers`, `<entry>.qualify` and the optional `<entry>.scoped`
from `evidence/manifest.properties` for every entry of every game: the default game's `entries` and
each other game's `<game>.entries`, keyed `<game>/<variant>/<domain>`. A change under a scoped prefix such as `evidence/b1.7.3/vanilla/protocol/smokes/<id>/` or
`oracles/protocol/scenarios/<id>/` replays only scenario `<id>`; a change to any other producer replays the whole domain. A PIN commit git cannot
resolve replays the whole domain. `WORLDLINE_QUALIFY_CHANGED_PLAN=1` prints the plan without running it.

## Fleet

`--fleet` runs the cases of several ledger-backed entries on many workers. The store is
`WORLDLINE_CASE_STORE`: a directory for a test, or a private `gs://` prefix.

```text
java gate/Gate.java --fleet enqueue RUN ENTRY... --game-jdk V   # cases without a current or cached PASS
java gate/Gate.java --fleet work RUN --game-jdk V               # one worker, until every task is done
java gate/Gate.java --fleet status RUN
java gate/Gate.java --fleet collect RUN --game-jdk V            # done results into the local ledgers
java gate/Gate.java --fleet vm-plan RUN --vms N --hours H --game-jdk V [--usd-per-hour P]
java gate/Gate.java --fleet vm-start RUN ...                    # refused above WORLDLINE_FLEET_CAP_BRL
java gate/Gate.java --fleet vm-stop RUN
```

`ENTRY` is `vanilla/protocol` or a client or server lockstep entry. `enqueue` lists the cases in
run order: last failures first, then the longest. A worker claims a task by creating its next lease
epoch in the store, renews the lease while it works, runs up to `WORLDLINE_FLEET_BATCH` cases
(default 4) of one entry through the entry's `qualify` command, and writes each case's ledger line
once. A worker that stops renewing (a preempted spot VM) loses only its leased tasks: they are
claimed again when the lease expires. A line whose key is not the task's key is written as `FAIL`,
and `collect` records only lines under the current key. `vm-plan` writes the startup script, prints
the upload and `gcloud compute instances create` commands (`--provisioning-model=SPOT`,
`--max-run-duration`, `--instance-termination-action=DELETE`) and the cost bound `N x H x P`. Each
VM runs `--jobs` workers (default 4), each in its own clone, and deletes itself when they exit.

## Default gate steps

The default gate runs these steps in order and stops at the first failure; `--runtime` adds the
JAR, mapping and toolchain checks and `mapping-batches`. Steps that only read the tree run beside
each other (`gate/StepPool.java`): the self-tests, the group from `cross-oracle` to `wire-census`
without `pack-doctor`, and the three builds `harness-release-8`, `smoke-runners` and `modules`. A
group always runs to its end, so one run names each of its failures. Doctor tests that compare
measured times run alone.

0. `prerequisites`: a full git history, an LF checkout, the gate's own JDK as the `java` on `PATH`,
   `python3`, `tokei`, and on Windows a checkout path short enough for the longest tracked file. It
   lists everything that is missing at once. A `tokei` version other than the pinned one and a
   Windows host are notes and do not fail. `WORLDLINE_PREREQUISITES=skip` turns the step off.
1. `conflict-markers`, `line-endings`, `configuration`, `oracle-consumers`, `evidence-pins`, `docs`,
   `doc-values`, `env-reference`, `responsibilities`, `commit-policy`, `ratchets`, `source-policy`: conflict marker
   hygiene, tool code that would write a file with the platform line separator, configuration, the
   consumer contract, PIN hashes, the docs index and links, computed documentation values, the
   [environment variable reference](environment.md), package owners, commit history, one-way
   counts, and file budgets and source quality. `source-policy` also checks that each path a workflow
   hashes for a cache key matches a tracked file. The cheap checks come first, so a line that is too
   long fails in seconds.
2. `harness-self-tests`, `cross-oracle`, `realtime-bands`, `contracts`, `pack-doctor`, `optimization`:
   the harness's own tests, the cross-oracle checks, the [real-time bands check](realtime.md#gate),
   the [contracts drift check](contracts.md#drift-check), the
   [Doctor](pack-doctor.md) tests on first-party fixtures and the optimization catalog.
3. `behavior-contracts`, `subsystem-census`, `run-loop-census`, `server-main-census`,
   `unreachable-ledger`, `branch-account`, `playtest-parity`, `protocol-preflight`, `case-preflight`: the functional
   census, the bytecode-verified census tables, the
   [Playtest capability matrix](playtest/capability-parity.md), the protocol preflight and the
   lockstep case preflight.
4. `adapter-kinds`, `wire-census`, `runtime-inputs`, `recompile-defects`, `collection-swaps`:
   adapter manifests, the packet-direction coverage of the frozen wire transcripts, runtime input
   descriptors, recompile defects and collection type swaps in harness code.
5. `harness-release-8`, `smoke-runners`, `modules`, `portable-adapters`, `foreign-ui-contract`,
   `release-artifacts`, `notices`: a `--release 8` compile of the harness units that run inside the
   game JVM, builds of the smoke runners, modules and adapters, the [foreign UI
   contract](../guides/foreign-ui.md), the TestKit release lock and the third-party notices of the
   packaged archives. `foreign-ui-contract`
   (`gate/ForeignUiContractCheck.java`) compiles the client bridge (`B173ForeignUi.java` and
   `B173ForeignUiHosts.java` in `games/b1.7.3/adapters/client/src/main/java/worldline/b173/`)
   against `worldline.api` only, then runs `B173ForeignUiContract` twice: with the default
   `worldline.ui.hosts` list, where an unlisted host must stay unbound, and with the test host in
   `games/b1.7.3/adapters/client/contract-src/foreignui/testing/` listed, where text, focus, secondary click, value, keyboard and attributes must all work.
6. `atlas-synchronization`, then the Atlas and TestKit surface check of every smoke descriptor,
   then `tests`, the host test suite. A suite's pass is restored from the cache while its test
   classes, its class path and the repository files that `gate/quality/test-inputs.properties`
   gives it are unchanged; `WORLDLINE_TEST_CACHE=off` runs every suite.

### What the gate does not repeat

- `unreachable-ledger` keeps what the analyser found in each JAR. The key covers the JAR, the JDK and
  the analyser's sources (`census/unreachable/UnreachableFindingsCache.java`). The ledger is compared
  with those findings on every run.
- The `pre-push` hook runs `java gate/Gate.java --pre-push`. When the whole gate passed on the same
  tree in the last 24 hours, it runs only the checks that read the history or the local inputs:
  `prerequisites`, `conflict-markers`, `evidence-pins`, `commit-policy`, `server-main-census`,
  `oracle-consumers` and `runtime-inputs`. A tree is every file git does not ignore, committed or
  not, with the JDK and the system (`gate/TreePass.java`). One changed byte runs the whole gate.
- `java gate/Gate.java` without arguments and the GitHub workflow always run every step.

## Game JVM slots

Every game JVM the oracles start takes a host-wide slot first, whichever agent, worktree or oracle
starts it (`oracles/harness/GameSlots.java`). A slot is an OS file lock on
`~/.cache/worldline/slots/slot-K.lock`; the kernel drops it when the holding process exits, so a
crash or a kill frees it. A JVM waiting for a slot blocks and logs one `worldline slots: ... waits`
line.

- `WORLDLINE_SLOTS=N` sets the number of slots; the default is 8. A game JVM uses about 1.4 to
  1.7 of the host's 16 threads (measured with the one-core runtime flags: client lockstep
  4235 CPU-s over 1492 s with two JVMs, server lockstep 2940 over 1038 s, terrain 1108 over 348 s).
  Eight JVMs keep 11 to 14 threads busy and leave the rest for runners, javac and the desktop; at
  about 1.3 GB each they hold about 11 GB of memory.
- On Linux a free slot is also held back while host CPU pressure is high: the allocator reads
  `/proc/pressure/cpu` (`some avg10`) and waits while it is above `WORLDLINE_PSI_MAX` percent
  (default 40; `0` turns it off), logging one `waits for CPU pressure` line. Slots alone do not see
  load from other tools on the machine. After 10 minutes the start goes ahead and logs the pressure.
  Hosts without PSI use slots only.
- The per-oracle settings (`WORLDLINE_SAVES_JOBS`, `WORLDLINE_EXTERNAL_JOBS`,
  `WORLDLINE_LOCKSTEP_PROCESSES`, `WORLDLINE_LOCKSTEP_PARALLEL`) stay as
  caps inside one oracle, under the host-wide slots.
- A run that needs several JVMs at once reserves them in one step: a connect-mode server and
  client, a wire server and its client or two-client host, and a protocol smoke and the server its
  adapter starts each take two slots. Reservations are taken whole while holding
  `~/.cache/worldline/slots/alloc.lock`. The holder of that lock waits only for slots to come free,
  and a slot comes free when its JVM exits, which never needs the lock. No run holds part of its
  slots while it waits, so no two runs can each hold a slot the other needs: there is no deadlock.
  `GameSlotsTest` (default gate) starts six runs of weight 1 and 2 at once on two slots, checks
  that all finish and that at most two slots are ever in use, and kills a run that holds both
  slots to show that they come back.
- Runner JVMs (the oracle entry points and their orchestrators) take no slot: they only start and
  hash game JVMs. If a runner is killed, the game JVMs it started can outlive it without a slot
  until they end.

## Synchronizing doc values

Counts, ratios, percentages, and census totals reported across `README.md` and `docs/` are
computed directly from committed manifests, PINs, coverage ledgers, protocol suites, wire
traces, and census TSVs and bound inside inline HTML comment markers:

```markdown
<!-- worldline:value KEY -->VALUE<!-- /worldline:value -->
```

- `java gate/DocValues.java --check` verifies every marker across maintained Markdown
  files (`--list` prints all computed keys and values); the default gate runs this check as the
  `doc-values` step.
- `java gate/DocValues.java --write` updates every marker value in place from the live
  repository sources.
- Unknown keys, mismatched values, malformed tags, unclosed markers, nested markers, and
  unmatched closing tags fail `--check` and the default gate with file, line, key, expected value,
  and actual value; markers inside fenced code blocks or inline code spans are ignored.
