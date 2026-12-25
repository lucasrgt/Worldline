---
title: Diagnosing harness failures
description: What each gate, lockstep and protocol failure prints, where its logs are, and how to rerun one case.
status: stable
since: 2.0
---

# Diagnosing harness failures

This page covers the harness: the default gate, the server and client lockstep, the wire oracle,
the protocol qualification and the caches they use. Playtest failures are covered by
[Playtest common errors](playtest/troubleshooting/common-errors.md) and
[Debugging failing tests](playtest/learn/debugging-tests.md). Paths are relative to the repository
root, and git ignores `.worldline/`. Environment variables are written in POSIX shell syntax.
Upper-case words in messages (`NAME`, `N`) stand for values.

## Read the run record first

The default gate, `--runtime` and `--changed` write a run record (`gate/VerifyReport.java`):
`.worldline/reports/verify.json` holds the last run, and `.worldline/reports/runs.jsonl` gains one
line per run with the same members except `stack_trace`. `--server-lockstep`, `--qualify` and the
oracle entry points write none.

| Member | Content |
| --- | --- |
| `schema`, `profile`, `status` | `2`; `verify` or `runtime`; `passed` or `failed` |
| `started`, `elapsed_ms`, `run` | Start time (UTC), wall time, and the start time in milliseconds joined to the process id |
| `commit`, `branch`, `dirty`, `os`, `java` | HEAD, its branch, whether `git status --porcelain` printed anything, and `os.name` and `java.runtime.version` of the gate's JVM |
| `work` | Cache misses of the run: `modules_compiled`, `test_modules_compiled`, `test_suites_executed`, `smoke_runners_compiled` |
| `stages` | `name`, `status` and `elapsed_ms` of each step that ran. The gate stops at the first failure, so a `failed` step is the last entry |
| `error`, `stack_trace`, `latency_class` | The failure message and the gate's Java stack trace, both `null` after a pass. For a child step the message includes the child's output. `latency_class` is `measured` after a pass and `failed` after a failure |

| Command | Output |
| --- | --- |
| `java gate/RunHistory.java [N]` | The last `N` runs (10 without `N`): start time, the first nine characters of the commit, `*` for a dirty tree, profile, status and seconds. Then the stage times of the last run, slowest first, each with its change from the previous run of the same profile |
| `java gate/Prerequisites.java [--json]` | One line per requirement with `ok`, `note` or `MISSING`: the git history, the LF checkout, the `java` on `PATH`, `python3`, `tokei` and the path length, which is limited on Windows only. A `MISSING` line ends with `(needed by: STEP)` and makes the exit status 1. `--json` prints the list as JSON. The gate runs the same checks as its first step, `prerequisites` |

## A default gate step failed

The steps are listed in [Default gate steps](../reference/gate.md#default-gate-steps). The gate
stops at the first failure (`gate/RepositoryVerify.java`) and ends with these lines:

```text
  slowest: STEP SECONDS s, STEP SECONDS s, STEP SECONDS s
  report: .worldline/reports/verify.json, history in .worldline/reports/runs.jsonl
verify failed: MESSAGE
```

| `MESSAGE` | Meaning | Next step |
| --- | --- | --- |
| `java exited N`, then output | A child process of the step exited with status `N` (`oracles/harness/ProcessCapture.java`). Its whole output, stdout and stderr, follows. The message names the program (`java`, `python3`), not the class | Find the step in `stages`, then rerun the child by hand |
| `java timed out after Ns`, then output | The child ran longer than `WORLDLINE_VERIFY_PROCESS_TIMEOUT_SECONDS` (1 to 7200, default 600). The child and its descendants are killed. Output longer than 8,000 characters is cut to its end, after a `... tail ...` line. No thread dump is taken | Rerun the child by hand, or raise the limit |
| `N missing:`, then `MISSING` lines | The `prerequisites` step failed | `java gate/Prerequisites.java` |
| `test failures: [SUITE exited N ...]` | A unit suite of the `tests` step failed (`gate/TestBuild.java`, `gate/TestReceiptCache.java`). The step prints the whole output of the suite, and the message keeps its last 4,000 characters. Exit 124 and a last line `process timed out` mean that the suite ran longer than `WORLDLINE_TEST_TIMEOUT_SECONDS` (1 to 3600, default 180) and was killed | The whole output is in `CONTROL/cache/tests/suite-results/quarantine/SUITE/FINGERPRINT.log` ([control directory](#stale-caches)). The gate has no option that runs one suite. A failed suite keeps no receipt, so the next gate run executes it again and restores the suites whose receipt still matches. `WORLDLINE_TEST_CACHE=off` executes every suite |
| Any other text | A step that runs inside the gate's JVM failed with its own message | The class that step calls in `gate/RepositoryVerify.java` |

A child's output is captured in a temporary file that is deleted afterwards: the message, and so
`error` in `verify.json`, is the only copy. `gate failed: JDK/bin/javac exited N` comes before any
step: the harness sources did not compile, `javac` printed its messages above that line, and no
run record is written.

The gate compiles the Java sources that sit directly in `gate/`, `gate/pins/`, `gate/crosscheck/`,
`gate/docvalues/`, `oracles/harness/`, `oracles/server-simulation/`, `oracles/protocol/` and
`census/subsystems/` and
`census/unreachable/` into `.worldline/gate/classes` (`compileHarness` in `gate/Gate.java`). It
starts each self-test and check from the repository root as `java -cp CLASSES NAME` (`harness` in
`gate/RepositoryVerify.java`). One child is rerun the same way:

```text
java -cp .worldline/gate/classes EvidencePinTest
WORLDLINE_HARNESS_CP="$PWD/.worldline/gate/classes" java -cp .worldline/gate/classes VerifyFastTest
```

`NAME` is a name in `harness-self-tests` or in a `harness(...)` call of that file. `GameSlotsTest`
and `VerifyFastTest` read `WORLDLINE_HARNESS_CP`, which the gate sets to the absolute path of the
class directory. Only gate commands compile that directory: after a source edit, `java -cp` runs
the old classes until a gate command has run. `java gate/Gate.java --qualify protocol --preflight`
compiles the harness and starts no game JVM.

## Server lockstep

`java gate/Gate.java --server-lockstep verify` runs each case in twin JVMs
(`oracles/server-simulation/ServerLockstep.java`, `ServerLockstepProcesses.java`). `DIR` is
`.worldline/lockstep/`, or `.worldline/lockstep/1.2.5/` with `--game 1.2.5`; messages print it as
an absolute path. A variant puts its id and `-` before `NAME`. Selectors and variables are listed
in [server simulation](../reference/server-simulation.md).

| File in `DIR` | Content |
| --- | --- |
| `NAME-TWIN-RUN.trace.log` | Stdout and stderr of one twin JVM. `TWIN` is `mapped` or `official` (`intermediary` for a Knot variant), `RUN` is `1` or `2`. Each start of that twin run truncates it, so after a retry it holds the retry |
| `NAME-TWIN-RUN.trace` | The trace of one process. Only the first process of a case writes it; the others only hash their lines |
| `NAME.trace` | The trace the processes agreed on. Every agreeing run replaces it |
| `runs/NAME-TWIN-RUN/` | The working directory of one twin, deleted when the processes agree |

| Message of a failed case | Meaning | Where to look |
| --- | --- | --- |
| `lockstep twin failed (see DIR/NAME-TWIN-RUN.trace.log)` | A twin JVM exited with a non-zero status | The named log |
| `lockstep twin timed out: DIR/NAME-TWIN-RUN.trace` | A twin did not exit within 3600 seconds, a constant in `ServerLockstepProcesses.finish`. The twin JVMs of the case are killed. No thread dump is taken. The message names the `.trace` path of the twin, also for a process that only hashes and writes no such file | The `.trace.log` of that twin, up to the kill |
| `lockstep traces differ: A vs B (first line N: LEFT \| RIGHT)` | Two processes printed different trace hashes. `A` is the trace of the first process. The differing process runs once more with its trace `B` written, and both files stay in `DIR`. `N: length` means that no line differs before one file ends. When the two files are equal, the repeated run did not show the difference | `trace_diff.py` on `A` and `B` |
| `NAME diverged from its frozen sha256 EXPECTED: ACTUAL` | The processes agree, and their hash is not the one in `NAME.sha256` beside the script. Only the two hashes are printed | `DIR/NAME.trace` is the trace of this run. `.worldline/observed/ENTRY/verify.properties` (`verify-fast.properties` in fast mode) has `case.NAME` and `frozen.NAME` for each differing case |
| `lockstep twin failed (see LOG): LOCKSTEP_TRACE_MISMATCH line N: expected LINE \| actual LINE` | Fast mode (`--fast` or `WORLDLINE_VERIFY=fast`) while the SHA-256 of `DIR/NAME.trace` is the frozen hash. The one official process compares each line with that file and halts with status 3 at the first difference. It writes no trace. Without such a file, fast mode writes the trace and reports `diverged from its frozen sha256` | Line `N` of `DIR/NAME.trace` |

A full `verify` records each case in the [case ledger](../reference/evidence.md#case-ledgers). It
prints `SUITE: NAME FAIL: MESSAGE`, replays it alone (`SUITE: retry 1 of NAME FAIL`) and ends with
`server lockstep failed: ENTRY: 1 case(s) did not pass: [NAME FAIL]; the ledger keeps every other case, rerun only these`.
`ENTRY` is the manifest entry, such as `vanilla/server-simulation`, and `SUITE` is the entry with
`/` replaced by `-`. Fast mode and one-case selectors print `MESSAGE` directly after
`server lockstep failed:`.

| Rerun one case | What runs |
| --- | --- |
| `WORLDLINE_CASE_ONLY=NAME java gate/Gate.java --server-lockstep verify` | Four processes, compared with `NAME.sha256` and recorded in the ledger. The value is a regular expression that has to match the whole case id. A case that holds a `PASS` under its current key is skipped unless `WORLDLINE_CASE_FORCE=1` is set |
| The same command with `--fast` | One official process, compared with `NAME.sha256`; see [verifying changes quickly](verifying-changes-quickly.md) |
| `java gate/Gate.java --server-lockstep NAME` | Four processes. It prints `server lockstep: twins MATCH, trace sha256 HASH` and does not read `NAME.sha256` |
| `WORLDLINE_LOCKSTEP_CASE=NAME java gate/Gate.java --server-lockstep verify-VARIANT` | One case of a variant, by its case id: the manifest case name for a loader-neutral variant, else the script name. Its hash in `traces.sha256` is checked only in fast mode. A vanilla `verify` does not read this variable |

`oracles/harness/replay/trace_diff.py` compares two traces of the same format and version:

```text
python3 oracles/harness/replay/trace_diff.py expected.trace observed.trace --context 3
```

It prints the first differing line of each side with its tick and context, each differing field as
`FIELD: EXPECTED -> OBSERVED`, the number of differing rows and the subjects they touch.
`--format json --output FILE` writes the report as JSON. The exit status is 0 for a match, 3 for a
difference and 2 for an input or command error. The frozen trace is committed only for a script
that contains the line `# lockstep: publish-trace` (`NAME.trace` beside the script, as for
`m1-world`). For any other case the expected side is a `NAME.trace` whose SHA-256 equals
`NAME.sha256`, such as the kept trace of a checkout in which the case still matches.

`WORLDLINE_LOCKSTEP_DUMP=PATH` makes each Beta 1.7.3 twin write every loaded chunk of the setup
state as `PATH/CX.CZ.bin`: the block id array, then the metadata array
(`oracles/server-simulation/common/LockstepObserver.java`). The trace does not change. A relative
`PATH` resolves inside `runs/NAME-TWIN-RUN/` of each twin. The file names carry no dimension, so in
a script with the Nether a Nether chunk replaces the overworld chunk of the same coordinates. The
1.2.5 twins do not read the variable.

## Client lockstep and wire

The client lockstep (`oracles/client-simulation/runner/ClientstepTwins.java`) and the wire oracle
(`oracles/wire/WireOracle.java`, runner in `oracles/wire/proxy/`) differ from the server lockstep:

| Topic | Difference |
| --- | --- |
| Client files | `.worldline/clientstep/`, or `.worldline/clientstep/1.2.5/` with `--game 1.2.5`. Every process writes its whole trace. When the processes agree, `NAME.trace` is kept and the per-process traces and logs are deleted; after a failure they stay. `CLIENTSTEP_KEEP=1` keeps `runs/NAME-TWIN-RUN/` |
| Client messages | `client twin failed: LOG`, then the last 15 lines of that log. `client twin timed out: LOG` after 3600 seconds, without a thread dump. `client traces differ: A vs B (first line N: LEFT \| RIGHT)`, with two whole files |
| Client divergence | `[DIFF jdkN] NAME: 4 processes, twins MATCH, jdkN sha256 ACTUAL, frozen EXPECTED (L lines)`. The run goes on and fails after its last case |
| One client case | `java oracles/client-simulation/ClientLockstep.java verify:NAME`, or `connect-verify:NAME` for a connect case |
| Whole client run | `WORLDLINE_LOCKSTEP_TIMEOUT_SECONDS` (60 to 172800, default 14400), then `client lockstep timed out after Ns` |
| Wire frozen trace | It is in the repository: `evidence/GAME/vanilla/wire/session.trace`, or a subfolder for another session |
| Wire divergence | `WIRE_VERIFY=DIFF game=GAME mode=SESSION jdk=N trace_sha256=HASH frozen_trace=HASH state_sha256=HASH frozen_state=HASH`, then a `wire-diff 1` report on stderr with up to 40 differing trace lines. The run is written to `.worldline/wire/last-diff-GAME-SESSION/` as `session.trace`, `raw.trace`, `session.sha256` and `client-state.txt` |

## Protocol qualification

`java gate/Gate.java --qualify protocol` replays suite rows against the official server
(`oracles/protocol/ExternalConformance.java`, `ProtocolQualify.java`, `ProtocolCandidateRun.java`):

```text
protocol qualify: N rows selected, N already pass under their current key, N to replay
WORLDLINE_EXTERNAL_CONFORMANCE=ID<TAB>FAIL<TAB>DETAIL
protocol-b1.7.3: retry 1 of ID PASS
protocol receipt: N/N pass under their current keys; N flaky, N failed, N stale, N missing; not sealed
```

| `DETAIL` or message | Meaning | Where to look |
| --- | --- | --- |
| `protocol preflight: ID: PROBLEM` lines, then `external conformance failed: N problems in N rows` | The static preflight (`ProtocolPreflight.java`) failed before any JVM started. It lists every bad row | The `smoke.properties` of the row. `--qualify protocol --preflight` runs the preflight alone on every row |
| `signal=VALUE`, `signature=VALUE` or both | The child printed a value that is not the frozen one. `VALUE` is the observed value. The expected value is not printed | `expected.signal` and `expected.signature` in `evidence/b1.7.3/vanilla/protocol/smokes/ID/smoke.properties` |
| `smoke failed: LINE \| LINE ... (child log: PATH)` | The child exited with a non-zero status. Kept from its output: up to four lines that contain `Exception` or start with `Caused by`, then its last three lines | The whole output, in the kept child log at `PATH` |
| `timed out after Ns at FRAMES` | The child ran longer than `child.timeout.seconds` of the row (300 when unset). `jstack` runs on the smoke JVM, then the process tree is killed. `FRAMES` is at most four `worldline.` frames, innermost first and joined by ` < `, of the first thread whose innermost such frame starts with `worldline.b173` and does not name `ServerLog`; `unknown` when there is none. The dump is not saved. The detail ends with ` (child log: PATH)` | What the child printed before it stopped, in the kept child log at `PATH` |

| Record | Content |
| --- | --- |
| `DETAIL` | A detail that comes from an exception and is longer than 600 characters is cut to its first 200 and its last 400 characters, joined by ` ... `. Tabs and line breaks become spaces |
| Child log | A temporary file. When the child fails or times out it moves to `.worldline/failures/protocol/ID.log`, which holds the last failure of the row and outlives a retry that passes; when the child passes it is deleted. With `WORLDLINE_PROTOCOL_CAPTURE` set it is `child.log` in the case directory and the detail names no path |
| `.worldline/external-conformance/ID/` | Deleted and created again at the start of every attempt, so it holds the build and workspace of the last attempt only |
| `.worldline/external-conformance/report.tsv` | `smoke`, `result`, `detail` of the first pass, written when that pass ends. Retries do not change it |
| `evidence/b1.7.3/vanilla/protocol/ledger.tsv` | One line per row: `row`, `result`, `key`, `commit`, `game.jdk`, `time`, `attempts`, `detail` ([protocol ledger](../reference/evidence.md#protocol-ledger)). `attempts` lists each attempt in order, such as `FAIL,PASS`. `detail` is the last failure and is empty for a first-attempt pass |
| Exit status | 1 while a selected row lacks a `PASS` under its current key |

| Variable | Effect |
| --- | --- |
| `WORLDLINE_QUALIFY_ONLY` | A regular expression that has to match the whole smoke id. `WORLDLINE_QUALIFY_ONLY=ID java gate/Gate.java --qualify protocol` reruns one row |
| `WORLDLINE_QUALIFY_FORCE=1` | Replays rows that hold a `PASS` under their current key |
| `WORLDLINE_QUALIFY_RETRIES` | Isolated replays of a failed row: 0 to 5, default 2 |
| `WORLDLINE_EXTERNAL_TIMEOUT_SECONDS` | Read by `--external-conformance` only, where it caps the budget of a row (1 to 3600, default 120). `--qualify` uses `child.timeout.seconds` of the row |

## Flaky cases

A failed case or row is replayed alone, and `classify` in `oracles/harness/CaseLedger.java` names
the result: `PASS` when the first attempt passed, `FLAKY` when a later attempt passed, `FAIL` when
none did.

| Topic | What the code does |
| --- | --- |
| Seal | `FLAKY` keeps the seal open: a suite is sealed only when every case is `PASS` under its current key. A lockstep verify then writes no receipt and ends with `did not pass: [NAME FLAKY]`. The protocol receipt says `sealed=false`, and the exit status is 1. The next run replays the case |
| Retries | `WORLDLINE_CASE_RETRIES` (lockstep ledgers) and `WORLDLINE_QUALIFY_RETRIES` (protocol) set the number of isolated replays: 0 to 5, default 2. With `0` a failing case is recorded as `FAIL`, and its logs are those of the failing attempt |
| Static audit | [Protocol determinism audit](protocol-determinism.md) is the static risk audit of the protocol scenarios. `oracles/protocol/audit/flaky-report.tsv` lists each wait with its `class`, `failure_probability` and `recommended_fix` |

Each ledger-backed run appends JSON lines to `.worldline/events/SUITE.jsonl`
(`oracles/harness/CaseEvents.java`); `SUITE` is `protocol-b1.7.3` or a lockstep suite such as
`vanilla-server-simulation`. Every line has `ts` (UTC), `run`, `suite` and `event`. `run` names
the JVM that wrote the line, or `WORLDLINE_RUN_ID` when it is set, so one value can mark the
commands of a round:

| `event` | Other members |
| --- | --- |
| `start`, `retry` | `case`; `case` and `attempt`. `start` is not written for the first pass of protocol rows |
| `finish` | `case`, `result`, `millis` (`-1` when the attempt was not timed) and `detail`; first attempts only |
| `attempt` | `case`, `attempt` (2 for the first replay), `result`, `millis` and `detail`; one per isolated replay, so the detail of a failed attempt stays when a later one passes |
| `classified`, `seal` | `case`, `result` and `attempts`; `cases`, `passed`, `flaky`, `failed`, `stale`, `missing` and `sealed` |
| `skip`, `cached`, `side`, `dependencies` | `case` with `reason`, `commit`, `side` or `sources` |

`WORLDLINE_EVENTS` is `file` (the default), `stdout` (each line is also printed after
`worldline-event `) or `off`. The ledger line, the twin logs, `report.tsv` and the observed-hash
file are replaced by the next run of the same case. The event log is only appended to, so it is
the local record of earlier attempts.

`java gate/FlakeHistory.java [DAYS]` reads those logs and lists each case that was `FLAKY` or
`FAIL` in the last `DAYS` days (30 without `DAYS`), the most unstable first: how many times it
ran, how many of those were flaky or failed, when it last did not pass, and the detail of its
last failed attempt.

```text
cases that did not pass at once in .worldline/events (last 30 days, N case runs)
  SUITE CASE: N runs, N flaky, N failed, last TIME: DETAIL
```

## Waiting, not failing

Each wait prints one line when it starts and no line when it ends. `CONTROL` is the
[control directory](#stale-caches), which `WORLDLINE_CONTROL_DIR` sets.

| Wait | Line, printed once | Ends |
| --- | --- | --- |
| Worktree lease: one default gate per worktree (`gate/FairLeaseCommand.java`) | `gate: queued for worktree lease as TICKET` | When the other gate ends, or after `WORLDLINE_GATE_WAIT_SECONDS` (default 7200) with `fair lease command failed: timed out waiting for worktree lease` |
| Verify slot: at most `WORLDLINE_VERIFY_SLOTS` default gates at once per control directory (1 to 32; the default is half the processors, at least 1 and at most 4) | `gate: queued for verify-slot lease as TICKET` | The same way |
| Runtime lease, for `--runtime` | `gate: queued for runtime lease as TICKET` | The same way |
| Game JVM slot (`oracles/harness/GameSlots.java`) | `worldline slots: LABEL waits for N of N game JVM slots in DIR` | When game JVMs exit. There is no time limit |
| CPU pressure, on hosts with `/proc/pressure/cpu` | `worldline slots: LABEL waits for CPU pressure P% to fall to M% (WORLDLINE_PSI_MAX)` | When pressure falls, or after 600 seconds with `worldline slots: LABEL starts at CPU pressure P% after 600 s` |

| Where to look | Content |
| --- | --- |
| Lease queue: `.worldline/verify.lock.queue/`, `CONTROL/verify-slots.queue/`, `CONTROL/official-b173.lock.queue/` | One `SEQUENCE-PID-UUID.ticket` per waiting gate, with `pid=`, `process-start=` and `created=`. The lowest sequence is served first. A gate deletes its ticket when it takes the lease or gives up |
| Lease lock file: `.worldline/verify.lock`, `CONTROL/verify-slot-K.lock`, `CONTROL/official-b173.lock` | The holder writes `kind=`, `pid=`, `started=` and `root=` into it |
| Slot files: `slot-K.lock` and `alloc.lock` under `~/.cache/worldline/slots/` | They record no holder. `LABEL` names the waiting JVM, such as `server lockstep NAME-mapped-1.trace` or `protocol smoke`. The line is printed after the run has taken `alloc.lock`; a run behind another waiting run prints nothing until then. A lockstep twin creates or truncates its `.trace.log` when it starts, after the wait. `WORLDLINE_SLOTS` is 1 to 64, default 8. `WORLDLINE_PSI_MAX` is 0 to 100, default 40; `0` turns the pressure wait off ([Game JVM slots](../reference/gate.md#game-jvm-slots)) |

A slot wait happens before the JVM starts, so it is outside the 3600-second twin limit and the
budget of a protocol row. It is inside the limit `gate/Gate.java` sets for the whole tool: 14400
seconds for `--server-lockstep`, `--qualify` and `--external-conformance`, then
`gate failed: process timed out after 14400s`.

## Stale caches

`CONTROL` is the control directory (`controlDirectory` in `gate/Gate.java`):
`WORLDLINE_CONTROL_DIR` when set, else `worldline/locks` under `%LOCALAPPDATA%` on Windows and
under `$XDG_RUNTIME_DIR` elsewhere, or under `java.io.tmpdir` when that variable is unset.
Worktrees with the same control directory share its caches.

| Cache | Location | Reused when |
| --- | --- | --- |
| Harness classes | `.worldline/gate/classes/` | `RepositoryVerify.class` exists and `.worldline/gate/sources.sha256` equals the digest of the JDK version and the path and bytes of every harness source. Otherwise the directory is deleted and compiled again |
| Module classes | `CONTROL/cache/modules/MODULE/DIGEST/` | Its `.complete` file holds `DIGEST`. `.worldline/build/classes/MODULE` is a link to the entry |
| Test classes | `CONTROL/cache/tests/MODULE/DIGEST/` | Its `.complete` file exists |
| Suite receipts | `CONTROL/cache/tests/suite-results/SUITE/FINGERPRINT.properties` and `.log` | The receipt says `status=passed` and names the suite, the fingerprint and the SHA-256 of the log |
| Smoke runner checks | `CONTROL/cache/smoke-runners-v2/RUNNER/DIGEST/` | Its `.complete` file exists |
| Server lockstep twins | `classes-KEY/` in `.worldline/lockstep/`, or in `.worldline/lockstep/1.2.5/` | Its `.complete` file exists. `KEY` covers Java sources by content, and the official JAR and the mapped class tree by size and modification time (`oracles/harness/CompileStamp.java`) |
| Client lockstep runner, wire classes | `.worldline/clientstep/runner/`, `.worldline/wire/classes/` | `runner.stamp` or `classes.stamp` beside it lists the same size and modification time for each input. Without the stamp file, the next run compiles again |

| What you see | What the code does |
| --- | --- |
| `cached module NAME`, `compiled tests NAME`, `test suite cache: N restored, N executed` | The gate prints `cached` or `compiled` for each module and test module, and the counts for suites and smoke runners. `work` in the run record counts the misses. Each gate run clears `.worldline/build/` except `classes/` and `adapter-classes/` |
| `corrupt immutable module cache entry PATH` | The entry directory exists without a matching `.complete`. The gate does not delete it. With `PATH` removed, the next run compiles the module again |
| `.worldline/gate/` | It holds `classes/`, `sources.sha256` and `compile.lock`, and the next gate command creates them again with one `javac` run. A running harness JVM of the worktree loads its classes from `classes/`, so delete the directory only while no gate command or harness tool of that worktree runs |
