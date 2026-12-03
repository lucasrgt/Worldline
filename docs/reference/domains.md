---
title: Evidence domains
description: The eight things Worldline records about Minecraft Beta 1.7.3 and 1.2.5, how a record is checked, and the variant axis that applies to each.
status: stable
since: 2.0
---

# Evidence domains

Worldline records the behavior of the official Minecraft Beta 1.7.3 and 1.2.5 JARs in eight
domains. A frozen record is called evidence. Each domain has its own evidence, one PIN per game,
variant and domain, and the same acceptance rule.

| Domain | What it records | Beta 1.7.3 | 1.2.5 |
| --- | --- | --- | --- |
| `server-simulation` | The dedicated server's world simulation, tick by tick | <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->59<!-- /worldline:value --> lockstep cases | <!-- worldline:value manifest.125.vanilla.server-simulation.cases -->31<!-- /worldline:value --> lockstep cases |
| `client-simulation` | The client's tick, physics, movement and events | <!-- worldline:value manifest.b173.vanilla.client-simulation.headless -->45<!-- /worldline:value --> client lockstep scripts, <!-- worldline:value manifest.b173.vanilla.client-simulation.connect -->17<!-- /worldline:value --> connect-mode scripts, the controlled client tick and <!-- worldline:value manifest.b173.vanilla.client-simulation.window -->13<!-- /worldline:value --> real-window cases | <!-- worldline:value manifest.125.vanilla.client-simulation.headless -->26<!-- /worldline:value --> headless and <!-- worldline:value manifest.125.vanilla.client-simulation.connect -->6<!-- /worldline:value --> connect-mode client lockstep cases |
| `protocol` | Dedicated-server behavior seen by a client, as one receipt per scenario: its frozen signal and signature in `suite.tsv` | <!-- worldline:value protocol.b173.total -->577<!-- /worldline:value --> server scenarios | <!-- worldline:value protocol.125.total -->33<!-- /worldline:value --> Protocol 29 scenarios |
| `wire` | Full packet transcripts of client and server sessions, both directions | single-client and two-client sessions (Protocol 14) | single-client and two-client sessions (Protocol 29) |
| `lighting` | Stored sky and block light between two queued server updates | one glowstone placement | none |
| `worldgen` | Chunk generation, population and lighting | <!-- worldline:value worldgen.b173.traces -->61<!-- /worldline:value --> terrain traces | <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> terrain traces |
| `saves` | Region files, level and player data, NBT schemas | <!-- worldline:value saves.b173.cases -->22<!-- /worldline:value --> save cases with digests and <!-- worldline:value saves.b173.schemas -->26<!-- /worldline:value --> schemas | <!-- worldline:value saves.125.cases -->23<!-- /worldline:value --> save cases with digests and <!-- worldline:value saves.125.schemas -->33<!-- /worldline:value --> schemas |
| `rendering` | What the client draws | <!-- worldline:value render.b173.scenes -->202<!-- /worldline:value --> scenes (<!-- worldline:value render.b173.total_frames -->1,338<!-- /worldline:value --> frames), not pinned | none |

`protocol` and `wire` both cover the network: `protocol` keeps the result of each scenario, and
`wire` keeps every packet of a session. Each count above is the `inputs` line of the entry's PIN
under `evidence/<game>/vanilla/<domain>/`; [status](../STATUS.md) says what each covers.

## How a record is made

A recorder runs the same script in two builds of the game, the **twins**: the untouched official
JAR and a RetroMCP recompile with readable names ([twins](../concepts/twins.md)). Each twin runs
twice, and the output is frozen only when every run matches. `protocol` and `wire` run the
official JAR only (`twins=official` in their PINs).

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
