---
title: Evidence domains
description: The six things Worldline proves about Minecraft Beta 1.7.3, and the variant axis that applies to each.
status: stable
since: 2.0
---

# Evidence domains

Worldline proves the behavior of the official Minecraft Beta 1.7.3 JARs in six domains. Each
domain has its own evidence, one PIN per game version and variant, and the same acceptance rule.

| Domain | What it proves | Evidence today |
| --- | --- | --- |
| `server-simulation` | The dedicated server's world simulation, tick by tick | Lockstep cases `world-only` and `generated-inputs` |
| `client-simulation` | The client's tick, physics and movement | The controlled client tick and its movement trace; 18 client lockstep cases |
| `protocol` | The Protocol 14 dedicated-server behavior seen by a client | `suite.tsv`: 577 frozen server scenarios |
| `worldgen` | Chunk generation, population and lighting | Per-chunk digests for six seeds, Overworld and Nether |
| `saves` | Region files, level and player data, NBT schemas | Four save cases with digests and schemas |
| `rendering` | What the client draws | None yet |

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
