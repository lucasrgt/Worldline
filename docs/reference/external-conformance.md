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

`server` selects every declarative (`tools/smoke/DataDrivenCycle.java`) smoke whose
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
  `smokes/`. Every other Gate profile refuses to start while `WORLDLINE_EXTERNAL_SERVER` is set,
  so an external pass cannot be mistaken for an official one.
- Each scenario runs once. A PASS means the external server produced the exact frozen official
  signal and signature for that scenario; it says nothing about scenarios no smoke covers.
- The compiled product modules are taken from `.worldline/build/classes` (produced by the
  canonical gate).
