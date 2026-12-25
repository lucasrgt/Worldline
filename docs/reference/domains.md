---
title: Evidence domains
description: The nine things Worldline records about Minecraft Beta 1.7.3 and 1.2.5, how a record is checked, and the variant axis that applies to each.
status: stable
since: 2.0
---

# Evidence domains

Worldline records the behavior of the official Minecraft Beta 1.7.3 and 1.2.5 JARs in nine
domains. A frozen record is called evidence. Each domain has its own evidence, one PIN per game,
variant and domain, and the same acceptance rule.

| Domain | What it records | Beta 1.7.3 | 1.2.5 |
| --- | --- | --- | --- |
| `server-simulation` | The dedicated server's world simulation, tick by tick | [<!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value --> cases](../../evidence/b1.7.3/vanilla/server-simulation/receipts/seal.properties) (`evidence/manifest.properties`; [PIN](../../evidence/b1.7.3/vanilla/server-simulation/PIN) records <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value -->-case coverage) | [<!-- worldline:value manifest.125.vanilla.server-simulation.cases -->32<!-- /worldline:value --> lockstep cases](../../evidence/1.2.5/vanilla/server-simulation/PIN) |
| `client-simulation` | The client's tick, physics, movement and events | [<!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->136<!-- /worldline:value --> client lockstep scripts, <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->36<!-- /worldline:value --> connect-mode scripts, controlled-client-tick, and <!-- worldline:value manifest.b173.vanilla.client-simulation.window -->14<!-- /worldline:value --> window entries](../../evidence/b1.7.3/vanilla/client-simulation/PIN) (<!-- worldline:value manifest.b173.vanilla.client-simulation.cases -->186<!-- /worldline:value --> cases in `evidence/manifest.properties`, plus `client-seams`) | [<!-- worldline:value manifest.125.vanilla.client-simulation.headless -->28<!-- /worldline:value --> headless and <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->7<!-- /worldline:value --> connect cases](../../evidence/1.2.5/vanilla/client-simulation/PIN) (`plus client-seams`) |
| `protocol` | Dedicated-server behavior seen by a connected client, as one receipt per scenario (`suite.tsv`) | [<!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> scenarios](../../evidence/b1.7.3/vanilla/protocol/PIN) (<!-- worldline:value pin.b173.vanilla.protocol.cov.replayable -->577/577<!-- /worldline:value --> replayable) | [<!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> Protocol 29 scenarios](../../evidence/1.2.5/vanilla/protocol/PIN) (<!-- worldline:value protocol.125.receipt.passed_of_scenarios -->33/33<!-- /worldline:value --> pass) |
| `wire` | Full packet transcripts of client and server sessions, both directions | [single-client (14 base, 8 rare) and two-client (5 base, 5 rare) Protocol 14 sessions](../../evidence/b1.7.3/vanilla/wire/PIN) (plus single-client lockstep replay) | [single-client (19 base, 8 rare) and two-client (5 base, 5 rare) Protocol 29 sessions](../../evidence/1.2.5/vanilla/wire/PIN) |
| `lighting` | Stored sky and block light between two queued server updates | [<!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> lighting cases](../../evidence/b1.7.3/vanilla/lighting/PIN) | none |
| `worldgen` | Chunk generation, population and lighting | [<!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> terrain traces](../../evidence/b1.7.3/vanilla/worldgen/PIN) | [<!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> terrain traces](../../evidence/1.2.5/vanilla/worldgen/PIN) |
| `saves` | Region/Anvil files, level and player data, NBT schemas | [<!-- worldline:value saves.b173.cases -->28<!-- /worldline:value --> cases, <!-- worldline:value saves.b173.schemas -->36<!-- /worldline:value --> schemas](../../evidence/b1.7.3/vanilla/saves/PIN) (`evidence/b1.7.3/vanilla/saves/`) | [<!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases, <!-- worldline:value saves.125.schemas -->57<!-- /worldline:value --> schemas](../../evidence/1.2.5/vanilla/saves/PIN) (`evidence/1.2.5/vanilla/saves/`) |
| `realtime` | Wall-clock timing of the server and client: tick pacing, catch-up after a stall, timeouts, chunk and entity update rates | [18 properties as tolerance bands](../../evidence/b1.7.3/vanilla/realtime/PIN) ([real-time](realtime.md)) | none |
| `rendering` | What the client draws | [recorded, not pinned](rendering.md) (<!-- worldline:value render.b173.scenes -->244<!-- /worldline:value --> scenes, <!-- worldline:value render.b173.total_frames -->1,430<!-- /worldline:value --> frames) | none |

`protocol` and `wire` both cover the network: `protocol` keeps the result of each scenario, and
`wire` keeps every packet of a session. Together with loader variants in `evidence/manifest.properties`,
the repository pins <!-- worldline:value manifest.entries -->51<!-- /worldline:value --> entries (<!-- worldline:value manifest.b173.entries -->37<!-- /worldline:value --> for Beta 1.7.3 and <!-- worldline:value manifest.125.entries -->14<!-- /worldline:value --> for 1.2.5); [status](../STATUS.md) says
what each covers.

## How a record is made

A recorder runs the same script in two builds of the game, the **twins**: the untouched official
JAR and a RetroMCP recompile with readable names ([twins](../concepts/twins.md)). Each twin runs
twice, and the output is frozen only when every run matches. `protocol` and `wire` run the
official JAR only (`twins=official` in their PINs). `realtime` compares no output hashes: its
PIN binds tolerance bands frozen from repeated official runs, and a band is accepted only when a
deliberately wrong timing lands outside it ([real-time](realtime.md#bands)).

The frozen files are hashed into the entry's **PIN**, which also binds the SHA-256 of the
official JARs the record came from. The default gate recomputes every PIN hash on every run, so a
changed or moved file fails it ([evidence](evidence.md)).

## Acceptance

A (variant, domain) entry is accepted when all three hold:

1. **Twins match.** Every twin that runs the evidence (the official JAR and the RetroMCP-mapped
   build) produces the same output, run to run and against each other.
2. **Zero divergence.** The PIN records `divergence=0`.
3. **Coverage at or above the floor.** Every `coverage.<metric>` in the PIN meets its
   `coverage.floor.<metric>`. Floors only grow.

The gate checks 2 and 3 and the evidence hash on every run. Twin runs need the official JARs and
happen through the domain's own command; see [the Gate CLI](gate.md).

## Variants

Every domain is evidenced per variant. A variant is either:

- `vanilla`: the official JAR alone;
- a loader and its mod set: sorted ids joined with `+`, for example `modloadermp+probe` or
  `stationapi+buildcraft`.

A non-vanilla PIN also lists the hash of every loader and mod JAR it ran with. Mod JARs are never
committed. See [mods](../concepts/mods.md).

## Layout

Evidence for one entry lives at `evidence/<game>/<variant>/<domain>/`, with its PIN and, where the
evidence is not yet moved, a manifest entry that points at files in place. The format is in
[evidence](evidence.md).
