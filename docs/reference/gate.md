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
| `java tools/harness/Gate.java` | Default static gate: consumer contract, PINs, budgets, ratchets, builds, tests | No |
| `java tools/harness/Gate.java --runtime` | Static gate plus local JAR, mapping and toolchain verification | Yes |
| `java tools/harness/Gate.java --qualify DOMAIN [--variant ID]` | Replays a domain's evidence against the official JAR and writes a receipt; `protocol` on `vanilla` today | Yes |
| `java tools/harness/Gate.java --qualify-changed` | Runs the `qualify` command of each domain whose `producers` changed since its PIN's `qualified.commit`; see below | Yes |
| `java tools/harness/Gate.java --server-lockstep SELECTOR` | Server lockstep recorder; see [server lockstep](../SERVER_LOCKSTEP.md) | Yes |
| `java tools/harness/Gate.java --external-conformance SELECTOR` | Replays server scenarios against `WORLDLINE_EXTERNAL_SERVER`; see [external conformance](external-conformance.md) | Yes |
| `java tools/harness/Gate.java install-hooks` | Points `core.hooksPath` at `.githooks/` | No |
| `java tools/harness/terrain/TerrainOracle.java verify` | World generation twins; see [terrain oracle](../TERRAIN_ORACLE.md) | Yes |
| `java tools/harness/saves/SavesOracle.java verify` | Save-format twins; see [saves oracle](../SAVES_ORACLE.md) | Yes |

`--qualify` honours `WORLDLINE_EXTERNAL_JOBS` (parallel scenarios) and `WORLDLINE_QUALIFY_ONLY`
(a regex over scenario ids; the receipt records the subset).

The default gate never starts Minecraft. It writes `reports/verify.json`.

`--qualify-changed` reads `<entry>.producers`, `<entry>.qualify` and the optional `<entry>.scoped`
from `evidence/manifest.properties`. A change under a scoped prefix such as `smokes/<id>/` replays
only scenario `<id>`; a change to any other producer replays the whole domain. A PIN commit git cannot
resolve replays the whole domain. `WORLDLINE_QUALIFY_CHANGED_PLAN=1` prints the plan without running it.
