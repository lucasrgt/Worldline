---
title: External-server conformance
description: Replaying the frozen protocol scenarios against a reimplementation of the dedicated server.
status: stable
since: 2.0
---

# External-server conformance

Worldline's black-box server smokes freeze what the official Beta 1.7.3 dedicated server does
over Protocol 14. External conformance replays those same scenarios against a reimplementation
(for example Lazuli's `lazuli-server`) and reports, per smoke, whether its signal and signature
equal the frozen official values.

```text
WORLDLINE_EXTERNAL_SERVER=/path/to/server-executable \
  java tools/harness/Gate.java --external-conformance <smoke-id|server>
```

`server` selects every declarative (`oracles/protocol/runners/DataDrivenCycle.java`) smoke whose
`atlas.artifact` is `server`. Results stream as `WORLDLINE_EXTERNAL_CONFORMANCE=<id>\t<PASS|FAIL>\t<detail>`
lines and are written to `.worldline/external-conformance/report.tsv`. The exit status is 0 only
when every selected smoke passes.

`WORLDLINE_EXTERNAL_JOBS` (default 1, at most 16) runs that many smokes at once; each gets its own
workspace and port. `WORLDLINE_EXTERNAL_TIMEOUT_SECONDS` (default 120) caps every smoke's declared
budget, because a server that never sends an expected packet would otherwise hold each smoke for
its full official budget. A smoke that hits the cap is a FAIL whose detail ends with the adapter's
last output.

## Contract for the external server

`B173ServerProcess` launches the executable with the smoke workspace as its working directory
after writing `server.properties` there (port, seed, view distance, flight, nether, animals,
monsters, difficulty). The server must read that file, accept console commands on stdin, and
print the official console lines the adapters wait for, among them
`Starting minecraft server version Beta 1.7.3`, `Done (`, `Connected players:`,
`CONSOLE: Set time to <n>`, `Save complete.`, `Opping <name>`, and `Saving chunks` /
`Stopping server` on `stop`. Those lines are observable official behavior, so a mismatch is a
conformance failure, not an adapter problem.

## Guarantees

- External runs never verify, record, or reuse qualification proofs and never write under
  `evidence/b1.7.3/vanilla/protocol/smokes/`. Every other Gate profile refuses to start while `WORLDLINE_EXTERNAL_SERVER` is set,
  so an external pass cannot be mistaken for an official one.
- Each scenario runs once. A PASS means the external server produced the exact frozen official
  signal and signature for that scenario; it says nothing about scenarios no smoke covers.
- The compiled product modules are taken from `.worldline/build/classes` (produced by the
  canonical gate).

## Score a candidate against the frozen protocol suites

From a Worldline checkout with its local game inputs and JDK, run this command:

```text
python3 oracles/protocol/protocol_candidate.py /absolute/path/to/lazuli-server
```

The runner authenticates the evidence, builds the product modules, copies the executable into a
unique replay directory and records its SHA-256 in `run.json`. Every selected Beta declarative
smoke replays against this copy. Each launch records the candidate PID and the working directory.
The adapter retains its own per-case log. The score independently compares both emitted strings
with the frozen signal and signature in `suite.tsv`. Only a match with an actual candidate launch
is a `PASS`. A matching internal smoke without a launch is an `INTERNAL_CONTROL`.
`FAIL` records a failed smoke that launched the candidate, `TIMEOUT` records its time budget
expiring, and `UNOBSERVED` means the smoke failed before a candidate launch.
An inconsistent adapter pass is an `ERROR`. Candidate plans under
`oracles/protocol/adapters/` connect the specialized Beta furnace fuel and recipe runners
and the Nether exit-creation runner to their original smoke classes. They use each legacy cycle’s
server arguments, signal and signature. The plans for M318, M323 and M347 reuse the validated composite crafting
descriptors. Each emits its frozen signal directly alongside the signature. M24, M25 and M48
also report the observed saved rotation, displacement or inventory item in the candidate process
log after their original connection, save and state assertions pass. M49 through M54 observe the
two-player item and block interactions, including the held item, dropped stack, persistence and
chest window dimensions. M55 follows two accepted personal inventory actions. M59 moves a
stone stack into a chest, restarts the server, and observes that stack on reopening. M20 runs two fresh servers through startup, the stop command and a clean
save. M121 observes nine generated chunks after a clean restart and reads the region census,
surface and seam hashes from the client. Both cases require two witnessed candidate launches.
Runners without a candidate plan and official-only Protocol 29 rows are listed as `UNSUPPORTED`. A registered case can also run by ID through `--external-conformance`.

The program prints its unique output directory under `.worldline/external-conformance/`. It
updates `protocol.tsv` after each case, retains `gate.log`, and returns 0 only when every selected
case has a witnessed match. For a ratchet, use repeatable `--case ID` arguments or
`--selection FILE` (one frozen ID per line), and `--output PATH` to copy the final TSV.
The score preserves the frozen and observed signals and signatures, launch count, runner, status,
and failure detail. The timing columns give the slot reservation wait in milliseconds, actual
child execution in milliseconds and its timeout in seconds. The timeout clock starts after the
slots are granted and the child starts. Case IDs are unique across the two frozen suites. The adapter's job and
timeout controls apply. Use `--keep-worlds` to retain its per-case worlds as well.
