---
title: Protocol determinism audit
description: Static flakiness audit, Beta 1.7.3 random-tick math, and remediation guide for the protocol suite.
status: stable
since: 2.0
---

# Protocol determinism audit

The protocol domain freezes 587 dedicated-server scenarios listed in
`evidence/b1.7.3/vanilla/protocol/suite.tsv`. Because the dedicated server runs unseeded `java.util.Random`
and wall-clock network loops, scenarios that wait on random block ticks, mob AI, combat timing, or fixed
sleeps can fail intermittently even against the official Beta 1.7.3 server JAR.

This guide documents the static auditor in `oracles/protocol/audit/`, the exact Beta 1.7.3
probability derivations behind `oracles/protocol/audit/flaky-report.tsv`, the confirmed official-JAR
reproductions, and the remediation rules.

## Running the auditor

The auditor is static and read-only; it needs no JARs and never launches Minecraft:

```text
java -Xmx1g oracles/protocol/audit/ProtocolAudit.java --self-test
java -Xmx1g oracles/protocol/audit/ProtocolAudit.java
```

Options:

- `--out <path>` writes the TSV report to a custom path (default:
  `oracles/protocol/audit/flaky-report.tsv`).
- `--all-sites` emits every scanned wait site (5,909 rows) instead of the canonical per-scenario view
  (847 rows).
- `--self-test` verifies the closed-form and Markov-chain probability functions against reference values.

## Static audit method

For each of the 587 scenarios in `evidence/b1.7.3/vanilla/protocol/suite.tsv`, the scanner resolves:

1. Numeric bounds and runner parameters from `evidence/b1.7.3/vanilla/protocol/smokes/<id>/smoke.properties`.
2. Scenario Java sources under `oracles/protocol/scenarios/<id>/src/**`.
3. Delegated testkit, fixture, and protocol helpers referenced from those sources (including
   `WorldlineSmokeAwait`, `B173*` adapters under `games/b1.7.3/adapters/server/`, `BoundedAttempts`,
   `BlockRandomTickSpreadFixture`, `NaturalSlimeSpawnFixture`, and `oracles/protocol/runners/`).

The scanner extracts every wait construct:

- `WorldlineSmokeAwait` (`awaitWorld`, `awaitBlock`, `awaitBlockOrNull`, `awaitBlockMatching`,
  `awaitBlockId`, `observe`),
- `sustainTicks` and `moveAndObserve`,
- `B173` protocol inbound `await*` calls (8,192-packet / wall-clock socket timeout bounded),
- `BoundedAttempts`, `NaturalSlimeSpawnFixture`, `BlockRandomTickSpreadFixture`,
- explicit retry, mob-kill, and spawn loops,
- wall-clock sleeps (`Thread.sleep`) and deadlines (`System.nanoTime`, `System.currentTimeMillis`), and
- server disconnect polling (`awaitPlayers`, 5,000 ms wall-clock loop).

Each wait is classified into one of four classes:

- `DETERMINISTIC`: direct consequence of the scenario's own protocol action.
- `RANDOM-TICK`: depends on Beta 1.7.3 random block ticks (`World.doRandomUpdateTicks` or `BlockFire`
  random/scheduled tick dynamics).
- `AI/COMBAT`: depends on mob pathfinding, aggression, hurt immunity, spawn invulnerability, combat RNG,
  drop tables, fishing bites, or natural mob spawning.
- `TIMING`: depends on wall-clock sleeps, wall-clock deadlines, fixed tick delays before assertions, or
  socket/packet polling races.

## Audit summary and counts

Running the auditor over all 587 protocol scenarios yields:

| View | Total | `RANDOM-TICK` | `AI/COMBAT` | `TIMING` | `DETERMINISTIC` |
| --- | ---: | ---: | ---: | ---: | ---: |
| All scanned wait sites (`--all-sites`) | 5,909 | 26 | 215 | 1,031 | 4,637 |
| Canonical `flaky-report.tsv` rows | 847 | 26 | 191 | 525 | 105 |
| Scenarios by worst non-plumbing class | 587 | 25 | 67 | 115 | 380 |

Notes on `TIMING` plumbing:

- 275 canonical `TIMING` rows represent scenarios whose only non-deterministic wait is the shared
  5,000 ms `awaitPlayers` disconnect poll (their scenario actions are otherwise deterministic, so they are
  counted in the 380 `DETERMINISTIC` scenarios in the worst non-plumbing row).
- 171 scenarios (250 canonical rows) contain non-plumbing `TIMING` waits, including 90 `Thread.sleep`
  sites and 32 `System.nanoTime` / `System.currentTimeMillis` deadline loops.

Suite-wide analytic failure probability across a full 587-scenario sweep (ignoring non-analytic AI/timing
races and the deterministic `requiresSelfNotify[60]` regression below):

- `RANDOM-TICK` waits alone: **49.20%** failure probability per single-JVM sweep; **74.20%** per full
  2-JVM `DataDrivenCycle` qualification sweep.
- All analytic waits (`RANDOM-TICK` + fishing + 8-kill mob-drop loops): **49.45%** per single-JVM sweep;
  **74.45%** per full 2-JVM `DataDrivenCycle` sweep.

## Exact Beta 1.7.3 random-tick probability derivation

### Core chunk sampling (`World.doRandomUpdateTicks`)

In the official Beta 1.7.3 dedicated server, each server tick (20 ticks/s) iterates over the 19x19 active
chunk square around each player and draws **80** random `(x, y, z)` coordinates per active chunk from the
`16 x 128 x 16 = 32,768`-block column using the linear congruential generator:

```text
distHashCounter = distHashCounter * 3 + 1013904223
v = distHashCounter >> 2
x = v & 15
z = (v >> 8) & 15
y = (v >> 16) & 127
```

Because `a = 3 (mod 4)` and `c = 1013904223` is odd, `distHashCounter` splits into two 2^24-length orbits
distinguished by bit 1; shifting right by 2 discards the 2-bit orbit parity so every block coordinate in
`16 x 128 x 16` is sampled uniformly with per-draw probability:

```text
q = 1 / 32768 = 3.0517578125e-5
```

Across 80 draws in one server tick, the probability that a fixed block is selected at least once is:

```text
p_rt = 1 - (1 - 1 / 32768)^80 = 0.0024384656   (mean 409.6 ticks = 20.48 s)
```

For an event requiring one random tick that succeeds with conditional probability `c` per draw, the exact
per-server-tick success probability is `p_1 = 1 - (1 - c / 32768)^80`, the failure probability over `N`
server ticks is `(1 - p_1)^N`, and the minimum tick bound for failure probability `< 1e-9` is:

```text
N_1e-9 = ceil( ln(1e-9) / ln(1 - p_1) )
```

When `k` independent blocks must all succeed within `N` ticks, the failure probability is
`1 - (1 - (1 - p_1)^N)^k = -expm1(k * log1p(-(1 - p_1)^N))`. When any one of `m` independent blocks or
source-target pairs suffices, the per-draw success rate is `m * c / 32768`.

### Block-specific Beta 1.7.3 formulas

Each block's update rule in Beta 1.7.3 introduces exact extra probability factors:

- **Glowing redstone ore (`74 -> 73`), torch-adjacent ice (`79`), snow (`78`), unsupported leaves (`18`)**:
  1 random tick (`c = 1`, `p_1 = p_rt`). One block needs **8,489** ticks for `< 1e-9`; 2 blocks need
  **8,773** ticks; 3 blocks need **8,939** ticks.
- **Farmland hydration (`60:0 -> 60:7`) and dry reversion (`60:0 -> 3:0`)**: `BlockFarmland.updateTick`
  gates the update behind `rand.nextInt(5) == 0` (`c = 1/5`). One dry plot (`m608`) needs **42,442**
  ticks; any 1 of 4 adjacent plots (`m156`, `m179`, `m354`) needs **10,611** ticks.
- **Covered grass die-off (`2 -> 3`)**: `BlockGrass.updateTick` checks `rand.nextInt(4) == 0` (`c = 1/4`).
  One plot (`m575`) needs **33,953** ticks.
- **Grass spread (`3 -> 2`)**: each random tick on grass tries 1 random offset in `3 x 5 x 3 = 45` cells
  (`c = 1/45`). With 17 valid `(source, target)` pairs (`m566`), `N_1e-9 = 22,469` ticks.
- **Mushroom spread (`39`, `40`)**: `BlockMushroom.updateTick` checks `rand.nextInt(100) == 0`, then picks
  `dx, dz in {-1, 0, 1}` (`1/9`) and `dy = nextInt(2) - nextInt(2)` (`P(dy = 0) = 1/2`), giving
  `c = 1 / 1800` per valid same-level `(source, target)` pair.
  - `b173-mushroom-random-tick-conformance-cycle` (98 pairs per row, 16,000 ticks x 2 rows): `p_row = 0.1192`,
    combined `0.2242` per run (`0.3981` per 2-JVM cycle); needs **155,907** ticks/row.
  - `m574-mushroom-spread-set` (46 pairs, 32,000 ticks): `0.1358` per run (`0.2532` per 2-JVM cycle); needs
    **332,149** ticks.
- **Sapling stage advance (`6`)**: `BlockSapling.updateTick` requires light >= 9 and `rand.nextInt(30) == 0`
  (`c = 1/30`). Reaching stage bit 8 on any of 7 lit saplings (`m609`, 8,000 ticks) fails with probability
  `0.0105` (needs **36,379** ticks). Two full stages on 1 sapling (the `m339` fallback if 48 bonemeal
  attempts fail) needs **294,172** ticks.
- **Wheat growth (`59`)**: in Beta 1.7.3 `BlockCrops.updateTick` requires light >= 9 and
  `rand.nextInt((int)(100.0F / growthRate)) == 0`. For an isolated farmland block with no adjacent farmland
  on the 3x3 ring, dry farmland gives `growthRate = 2.0` (`nextInt(50)`) and wet farmland gives
  `growthRate = 4.0` (`nextInt(25)`). In `m577-wheat-light-halt-set`, 3 isolated plots start dry with
  water nearby; modeling the coupled 2-state Markov chain (`dry -> wet` at `c = 1/5`, `wheat 0 -> 1` at
  `1/50` dry / `1/25` wet) yields **13.05%** failure at 8,000 ticks (**24.40%** per 2-JVM cycle) and
  `N_1e-9 = 71,815` ticks.
- **Sugar cane (`83`) and cactus (`81`)**: each increments metadata `0 -> 15` and grows upward on the
  16th random tick (`Binomial(80 * N, 1/32768) < 16`). One cane at 14,400 ticks (`m159`) fails with
  `1.079e-4` (needs **21,540** ticks). Requiring at least 1 of 2 cacti AND at least 1 of 3 canes at
  14,400 ticks (`m305`, `m384`) fails with `1.165e-8` (needs **15,235** ticks).
- **Fire spread and wool/plank consumption (`51`)**: `BlockFire` combines its 40-tick scheduled loop
  (`tickRate() = 40`, age increment `nextInt(3)/2`, catch/burn rolls) with random ticks. Exact Markov chains
  over `(age, burned)` give `1.621e-4` for `m152` (needs **3,000** ticks), `1.216e-4` for `m343` (needs
  **3,000** ticks), `9.492e-5` for `m594` (needs **5,480** ticks), `2.995e-5` for `m413` (needs **9,440**
  ticks), and `9.156e-15` for `m606` (already `< 1e-9`, needs **5,160** ticks).
- **Analytic `AI/COMBAT` RNG**:
  - Fishing (`m360-fishing-catch-set`): `EntityFish` rolls `rand.nextInt(500) == 0` per tick when submerged,
    setting `ticksCatchable = 10 + rand.nextInt(30)`. Blind reel-and-recast every 40 ticks for 120 casts
    has `p_fail = 3.227e-3` (`6.444e-3` per 2-JVM cycle), and worst-case duration (`120 x 2.4s = 288s`)
    approaches the default 300s child timeout.
  - Mob drops (`EntityLiving.dropFewItems`): `rand.nextInt(3)` yields 0 items with probability `1/3`. An
    8-kill bound fails with `(1/3)^8 = 1.524e-4` (`3.048e-4` when 2 independent species must each drop, as
    in `m388` and `m389`); reaching `< 1e-9` requires **>= 19** kills per species (**>= 20** for 2 species).
    Note `EntitySquid` uses `nextInt(3) + 1`, so `m408` has 0% drop RNG failure; its risk is swim/melee AI.

## Top 20 riskiest scenarios

Ranked by combined analytic per-run failure probability (all 20 run under `DataDrivenCycle`, executing 2
fresh official server JVMs per qualification cycle):

| Rank | Scenario | Class | Bound | Per-run fail | 2-JVM cycle fail | `< 1e-9` bound | Primary fix |
| ---: | --- | --- | --- | ---: | ---: | ---: | --- |
| 1 | `b173-mushroom-random-tick-conformance-cycle` | `RANDOM-TICK` | `16000x2` ticks | `22.42%` | `39.81%` | 155,907/row | Move to server-simulation lockstep |
| 2 | `m574-mushroom-spread-set` | `RANDOM-TICK` | `32000` polls | `13.58%` | `25.32%` | 332,149 | Move to server-simulation lockstep |
| 3 | `m577-wheat-light-halt-set` | `RANDOM-TICK` | `8000` polls | `13.05%` | `24.40%` | 71,815 | Lockstep, or pre-hydrate 3x3 farmland |
| 4 | 5 | `m609-sapling-dark-halt-set` | `RANDOM-TICK` | `8000` polls | `1.05%` | `2.09%` | 36,379 | Move to server-simulation lockstep |
| 6 | `m575-grass-die-cover-set` | `RANDOM-TICK` | `8000` polls | `7.576e-3` | `1.51%` | 33,953 | Raise bound to 33,953 or add covered plots |
| 7 | `m360-fishing-catch-set` | `AI/COMBAT` | `120x40` casts | `3.227e-3` | `6.444e-3` | — | Detect bobber dip/velocity or move to lockstep |
| 8 | `m608-farmland-dry-set` | `RANDOM-TICK` | `12000` polls | `2.853e-3` | `5.698e-3` | 42,442 | Raise bound to 42,442 or add dry plots |
| 9 | `m156-farmland-hydration` | `RANDOM-TICK` | `3200` polls | `1.930e-3`* | `3.856e-3`* | 10,611 | Fix `requiresSelfNotify[60]` relogin + 10,611t |
| 10 | `m179-wheat` | `RANDOM-TICK` | `3200` polls | `1.930e-3`* | `3.856e-3`* | 10,611 | Fix `requiresSelfNotify[60]` relogin + 10,611t |
| 11 | `m354-farmland-hydrate-set` | `RANDOM-TICK` | `3200` polls | `1.930e-3`* | `3.856e-3`* | 10,611 | Fix `requiresSelfNotify[60]` relogin + 10,611t |
| 12 | `m566-grass-spread-set` | `RANDOM-TICK` | `8000` polls | `6.245e-4` | `1.249e-3` | 22,469 | Raise bound to 22,469 or move to lockstep |
| 13 | `m388-hostile-drops-set` | `AI/COMBAT` | `8` kills x2 | `3.048e-4` | `6.095e-4` | 20/species | Raise kill bound to >=20 or move to lockstep |
| 14 | `m389-animal-drops-set` | `AI/COMBAT` | `8` kills x2 | `3.048e-4` | `6.095e-4` | 20/species | Raise kill bound to >=20 or move to lockstep |
| 15 | `m152-fire-wool-consumption` | `RANDOM-TICK` | `1200` ticks | `1.621e-4` | `3.242e-4` | 3,000 | Poll `awaitBlock` with bound=3,000 or lockstep |
| 16 | `m150-pig-pork-drop` | `AI/COMBAT` | `8` kills | `1.524e-4` | `3.048e-4` | 19 kills | Raise kill bound to >=19 or move to lockstep |
| 17 | `m409-spider-string-set` | `AI/COMBAT` | `8` kills | `1.524e-4` | `3.048e-4` | 19 kills | Raise kill bound to >=19 or move to lockstep |
| 18 | `m411-zombie-pigman-set` | `AI/COMBAT` | `8` kills | `1.524e-4` | `3.048e-4` | 19 kills | Raise kill bound to >=19 or move to lockstep |
| 19 | `m412-slime-split-set` | `AI/COMBAT` | `8` kills | `1.524e-4` | `3.048e-4` | 19 kills | Raise kill bound to >=19 or move to lockstep |
| 20 | `m421-creeper-gunpowder-set` | `AI/COMBAT` | `8` kills | `1.524e-4` | `3.048e-4` | 19 kills | Raise kill bound to >=19 or move to lockstep |

*Rows 9–11 (`m156`, `m179`, `m354`) also fail **100% deterministically** on live `awaitWorld` against the
official JAR because of the `Block.requiresSelfNotify[60] == false` protocol behavior documented below.
Tied at rank 20 (`1.524e-4`) are `m422-skeleton-bone-set` and `m444-remaining-mob-drops-rest`, followed by
`m343-fire-family-set` (`1.216e-4`, bound 3,000), `m159-sugar-cane` (`1.079e-4`, bound 21,540), and
`m594-netherrack-fire-persist-set` (`9.492e-5`, bound 5,480).

High-risk non-analytic scenarios not ranked by closed-form RNG include `m275-cactus-damage`,
`m276-fire-damage`, `m307-env-damage` (spawn invulnerability / hurt-immunity / missing keepalive race),
`m635-natural-slime-spawn` (natural y<16 slime spawning), `m423-slimeball-set` (slime size split RNG +
1/3 zero-drop), and `m665-leaf-support-distance` (parses `windowTicks=7200` from properties but ignores it
and blocks on a packet-bounded `awaitBlock`).

## Confirmed official-JAR reproductions

Four top suspects were tested against `local/artifacts/minecraft-b1.7.3-server.jar` with 3 sequential
single-JVM runs each (`WORLDLINE_EXTERNAL_JOBS=1`, `-Xmx1g`, headless, isolated workspaces under
`.worldline/flaky-confirm/` without touching `evidence/b1.7.3/vanilla/protocol/smokes/`, `evidence/`, or `adapters/`):

| Scenario | Run 1 | Run 2 | Run 3 | Diagnosis |
| --- | --- | --- | --- | --- |
| `m275-cactus-damage` | PASS (12.6s) | PASS (11.0s) | **FAIL (39.7s)** `EOFException` | Confirmed intermittent flake (2/3 pass): server logged `disconnect.genericReason` 33s after login; `B173ItemInbound.awaitIncomingHit` sends no keepalive during the spawn-invuln/hurt wait |
| `m156-farmland-hydration` | **FAIL (174.7s)** `3200 polls` | **FAIL (176.9s)** `3200 polls` | **FAIL (175.3s)** `3200 polls` | Confirmed deterministic live-protocol failure (0/3 pass): server never sends `Packet53` for `60:0->60:7`, even though saved `r.0.0.mcr` chunk data proved plots hydrated on disk |
| `m571-redstone-ore-glow-set` | PASS (132.9s, `2405t`) | PASS (137.6s, `2406t`) | PASS (133.8s, `2406t`) | Passed 3/3; telemetry confirms both blind fixed `observe(1200)` waits run full duration (`10.40%` per-run / `19.71%` per-cycle fail risk) |
| `m577-wheat-light-halt-set` | PASS (382.9s, `7332/8000` polls) | PASS (273.0s, `5119/8000` polls) | PASS (123.8s, `2156/8000` polls) | Passed 3/3, with run 1 consuming **91.7%** of its 8,000-poll bound (`7,332` polls), empirically validating the coupled dry->wet Markov tail (`13.05%` per-run fail) |

### Root cause of the farmland hydration failure (`m156`, `m179`, `m354`)

In Beta 1.7.3 `Block.java`, `Block.tilledField` (ID 60) does not call `setRequiresSelfNotify()`, unlike
`Block.crops` (59) and `Block.sapling` (6). In `World.setBlockMetadataWithNotify`, `notifyBlockChange`
(which triggers `PlayerInstance.markBlockNeedsUpdate` and emits `Packet53BlockChange`) is only invoked
when `Block.requiresSelfNotify[id]` is `true`. Because `BlockFarmland.updateTick` updates moisture via
`setBlockMetadataWithNotify(x, y, z, 7)`, the official Beta 1.7.3 server **never sends `Packet53` when
farmland hydrates**.

Inspecting the saved `r.0.0.mcr` chunk from the failed `m156` runs confirmed all 4 plots in run 1 (and 3
of 4 in runs 2 and 3) had hydrated to `60:7` on the server while the live client waited through all 3,200
polls and threw `IllegalStateException: hydrated farmland after 3200 polls`. The same live `awaitWorld`
pattern appears in `m179-wheat` and `m354-farmland-hydrate-set`.

## Remediation guide

Every non-deterministic wait in `oracles/protocol/audit/flaky-report.tsv` falls into one of three
remediation strategies:

### 1. Move to `server-simulation` lockstep (preferred for slow random-tick and AI/combat tests)

Use `server-simulation` lockstep (where `Random` is seeded and ticks advance deterministically without
wall-clock sleep) whenever reaching `< 1e-9` on the live server requires impractically long tick budgets
or depends on mob AI/spawning:

- Mushroom spread (`b173-mushroom-random-tick-conformance-cycle`: 155,907 ticks/row = 2.17 hours/row;
  `m574-mushroom-spread-set`: 332,149 ticks = 4.61 hours).
- Wheat growth without bonemeal (`m577-wheat-light-halt-set`: 71,815 ticks = 59.8 minutes).
- Natural sapling stage advance (`m609-sapling-dark-halt-set`: 36,379 ticks = 30.3 minutes; `m339`
  fallback: 294,172 ticks).
- Natural mob spawning (`m635-natural-slime-spawn`, `m617-spawn-light-cap-set`), fishing (`m360`), and
  multi-entity combat/pathfinding smokes (67 `AI/COMBAT` scenarios).

### 2. Deterministic fixture setup (keeps fast protocol proof on the live wire)

When the test specifically proves wire protocol behavior and does not need to measure raw random-tick
waiting times:

- **Farmland hydration (`m156`, `m179`, `m354`)**: replace live `awaitWorld` on `60:7` with periodic
  chunk-reload/relogin verification (since official Beta 1.7.3 omits `Packet53` for metadata on ID 60),
  and increase plot count or wait budget to 10,611 ticks (or move hydration timing to lockstep).
- **Wheat light halt (`m577`)**: pre-hydrate a 3x3 wet farmland ring (`growthRate = 10`, `nextInt(10)`)
  and plant more lit control crops to drop the `< 1e-9` bound by >3x, or move to lockstep.
- **Redstone ore fade (`m571`) and fire consumption (`m152`, `m343`, `m594`)**: replace fixed blind
  `observe(1200)` / `sustainTicks(1200)` waits with predicate-based `WorldlineSmokeAwait.awaitBlock`
  polls using the `< 1e-9` cap (`8,489`, `3,000`, `3,000`, `5,480` ticks). This both eliminates flakiness
  and cuts average runtime by ~3x because polling exits as soon as the block changes.
- **Cactus/fire/environment damage (`m275`, `m276`, `m307`)**: wait past the 60-tick post-login spawn
  invulnerability window (`EntityPlayerMP.ticksOfInvuln = 60`), send periodic keepalives during
  `B173ItemInbound.awaitIncomingHit`, and step off the hazard cleanly between 10-tick hurt-immunity
  windows.
- **Fishing (`m360`)**: watch `Packet28EntityVelocity` / bobber Y-dip instead of blind 40-tick recasts.
- **Leaf support distance (`m665`)**: wire the already-declared `windowTicks` into
  `WorldlineSmokeAwait.awaitBlock(..., 8489)` instead of packet-bounded `awaitBlock`.
- **Disconnect polling (`awaitPlayers`)**: replace the 5,000 ms wall-clock poll with explicit disconnect
  acknowledgement or a tick-counted retry margin.

### 3. Raise tick-based or attempt bounds to `< 1e-9`

Where random events are already fast enough on the live server and polling exits early on success, raise
the cap directly to the exact `< 1e-9` bound:

- Single-stage random tick (`m308`, `m610`, `m571` with polling): **8,489** ticks (mean 20.5 s).
- 2-block / 3-block single-stage (`m386`, `m385`): **8,773** / **8,939** ticks.
- Fire spread/consume (`m152`, `m343`, `m594`, `m413`): **3,000** / **3,000** / **5,480** / **9,440** ticks.
- Plant growth (`m305`/`m384`, `m159`): **15,235** / **21,540** ticks (or plant >= 3 canes in `m159`).
- Mob drop kill loops (`m150`, `m409`, `m411`, `m412`, `m421`, `m422`, `m444`): **>= 19** kills (`>= 20`
  per species for `m388`, `m389`).

## Remediation applied

The waits below now meet the `< 1e-9` bound per wait. Each poll is one sustained client tick, about
one server tick. Signals and signatures did not change; only window counts, child timeouts and
the descriptor guards on those counts did. One official replay of each matched.

| Scenario | Wait | Before | After | Fail per wait |
| --- | --- | ---: | ---: | ---: |
| `m159-sugar-cane` | cane grows to height 2 | 14,400 | 21,600 | `8.99e-10` |
| `m305-plant-growth`, `m384-cactus-sugar-set` | 1 of 2 cacti and 1 of 3 canes | 14,400 | 15,600 | `3.33e-10` |
| `m308-fragile-set`, `m610-ice-melt-light-set` | torch-adjacent ice melts | 4,800 / 7,200 | 9,600 | `6.62e-11` |
| `m385-leaf-decay-set` | 3 unsupported leaves decay | 7,200 | 9,600 | `1.99e-10` |
| `m386-ice-snow-melt-set` | ice and snow melt | 7,200 | 9,600 | `1.33e-10` |
| `m566-grass-spread-set` | lit dirt turns to grass | 8,000 | 22,800 | `7.37e-10` |
| `m575-grass-die-cover-set` | covered grass dies | 8,000 | 34,000 | `9.72e-10` |
| `m577-wheat-light-halt-set` | lit wheat ages (dry, then wet) | 8,000 | 72,000 | `9.47e-10` |
| `m608-farmland-dry-set` | dry farmland reverts to dirt | 12,000 | 42,800 | `8.39e-10` |
| `m609-sapling-dark-halt-set` | 1 of 7 lit saplings stages | 8,000 | 36,400 | `9.88e-10` |

`m571` and `m343` now poll their outcome (9,600 and 8,000 polls), and `m594` polls the plank
fire's expiry after its fixed 2,400-tick netherrack hold. Polling over the wire works because the
block cache merges Packet51 sub-volumes: when ten or more blocks of one chunk change in one server
tick, Beta 1.7.3 sends a Packet51 sub-volume (for example `pos=(0,62,0) size=(16,26,16)`) instead
of Packet52, and the cache used to drop it. Through the wire proxy, `m606` saw its spread cell
turn to fire 51 only inside such a sub-volume.

`m577` needs up to 3,600 s of polling, so `oracles/protocol/runners/DataDrivenCycle.java` accepts a child timeout
up to 7,200 s.

`m275-cactus-damage` stalled because the server checks cactus contact only while the client sends
movement, and a login is immune for 60 server ticks. When the six contact ticks fell inside that
window, no damage came, the client sent nothing while it waited, and the server dropped it after
its 30 s socket timeout. The scenario now sustains 65 ticks before the contact.

`m574-mushroom-spread-set` moved to the lockstep case `mushroom-spread`.

## Requalification fixes

Each fix below removes or controls the source of variation; no expected value was loosened. A
bound was raised only where vanilla itself varies, the bound is the derived `< 1e-9` value and
the checked outcome stays exact. Each smoke's `MAP.md` gives its reason under `Determinism:`.

| Scenario | Source of variation | Fix |
| --- | --- | --- |
| `b173-lifecycle-provider-cycle` | Every heartbeat told the server the actor was airborne, so `EntityPlayer` divided dig speed by 5; the obsidian row needed 1,500 ticks and the 26-row cycle used 637 to 648 s of its 660 s child budget on an idle host | Lifecycle digs send grounded ticks, as a standing client does, and poll the break on them |
| `m555-torch-burnout-set` | The first invert stayed inside `BlockRedstoneTorch`'s 100-tick window, so the window closed near the wool poke and vanilla relit the torch | The invert ages out on Packet4 time; eight powered turn-offs are counted and the unlit torch is required on every tick |
| `m594-netherrack-fire-persist-set` | The plank fire's lifetime is random | Fixed 2,400-tick netherrack hold, then a poll for the plank expiry (5,480 ticks in all) |
| `m643-multiplayer-sleep-quorum` | `level.dat` is written from the Nether's frozen WorldInfo copy, so it always holds 18000 | Morning is the Packet4 time both sleepers and a fresh login receive; `level.dat` must hold 18000 |
| `m634-cross-lane-seed-matrix` | The hash covered cells that ticks change | Tick-mutable blocks are left out, sand and gravel are projected to where they land, two equal snapshots are required |
| `m599-torch-wash-set`, `m415-water-cobble-set` | Frozen with the lossy Packet51 cache | The flow cell's first state, `8:1` and `10:2`, arrives in a sub-volume |
| `m570-repeater-diode-set` | Fixed sleeps | Forward conduction is polled; reverse isolation is checked after a hold past the repeater delay |
| `m134`, `m652` portal smokes | The portal timer advances only while the client sends movement | Movement continues until Packet9 arrives |
| `m60`, `m61`, `m62`, `m63`, `m67` | Fixed waits after `/give` and an undrained landing spot | Dry ground chosen from the seeded terrain; each grant awaited in the inventory |
| `m276`, `m449`, `m450`, `m451`, `m452`, `m457`, `m458`, `m461`, `m464` | The 60-tick login invulnerability | The smoke waits 65 ticks before the contact |
| Drop loops (`m150`, `m388`, `m389`, `m409`, `m411`, `m421`, `m422`, `m423`, `m444`) | `dropFewItems` rolls `nextInt(3)` | 19 kills (20 for two species) with an exact per-kill check; mobs are followed from their movement packets |
| `m412-slime-split-set` | A spawner slime has size 1, 2 or 4 | Only size-1 parents are retried (19 kills); the first larger parent must split |
| `b173-mushroom-random-tick-conformance-cycle` | Mushroom spread is a random tick (181 pairs per row) | 80 windows of 1,150 ticks per row (`1.6e-10`), child budget 7,200 s |
| `b173-gold-shovel-harvest-lifecycle-cycle` | Gravel drops flint with p = 1/10 from the unseeded world RNG | The drop matrix accepts exactly gravel or flint |
| `m360-fishing-catch-set` | Blind recasts | The reel waits for the bite velocity packet |
| `m302-shovel-soft-breaks` | Gravel drops flint with p = 1/10 from the unseeded world RNG, and the signal names gravel `13` | 12 gravel in the inventory; the harvest repeats only on a flint drop until `13:1:0` arrives (`1e-12`) |
| `m455-melee-pursuit-set` | A spawner places mobs up to 4 blocks away without ground, so a spawn past the 7x7 platform edge falls into the ocean and bobs with vertical steps only | Only a zombie and a skeleton whose Packet24 spawn lies over the platform are followed |
| `m130-nether-login` | The unseeded first spawn moves the preloaded area, and `ChunkProviderHell.populate` does not reseed `hellRNG`, so Nether decorations follow the neighbour load order | `level.dat` spawn pinned to `(24, 64, 0)` before boot, as in m133 and m134 |
| `m631-protocol14-edge-packets` | `PlayerInstance` sends a changed block's TileEntity only when it is the chunk's one change that tick (with 2 to 9 changes its loop reads the change count, not the positions), so the edited sign's Packet130 can be lost | A 200-tick settle before the edit, then a lost echo is retried on a fresh sign, up to 7 signs; each sign accepts one edit |
| `m451-armor-reduction-set` | Up to four spawner zombies per cycle keep hitting while `heal` eats and while the next phase waits, so 8 golden apples and 8 pork could run out before the leather phase | 32 golden apples and 32 pork per session |
| `b173-mushroom-random-tick-conformance-cycle` | The place handler sends the target Packet53 before the Packet103 that replaces the held stack, so the slot can be read stale right after the last placement appears | The driver waits up to 20 ticks for that Packet103 after each placement |
| `m131-dual-dimension-session` | Same seed and Nether chunk as m130, with the same unseeded first spawn and un-reseeded `hellRNG` | `level.dat` spawn pinned to `(24, 64, 0)` before boot, as in m130 |
| `m364-light-opacity-set`, `m209-leaves`, `m291-spruce-leaves`, `m292-birch-leaves` | `BlockLeaves.updateTick` takes the 8 from a placed leaf near a log, so a fresh login read `18:0` instead of `18:8` when a random tick came first (about 13% when the login comes 2.9 s after the placement) | The answer to a first leaf and the saved region file are checked; the second leaf is placed last, by a player who leaves with the placement, so no tick comes between |
| `m454-peaceful-despawn-set` | The server updates an entity only with 32 loaded blocks around it and removes a mob at Peaceful only in its update. It loads 196 blocks around a spawn it draws without the seed, so in some runs a saved natural mob stood outside | `level.dat` spawn pinned to `(24, 64, 0)` before boot, as in m130; the removal is awaited on the server's own clock |
| `m423-slimeball-set` | The server refuses a block where a body stands. The hunt for a slime sometimes ended with the player in the cell of the workbench, which was placed after it | The workbench is placed before the first slime |

The three causes were shown on the official server. `m364`: the leaf read `18:0` 2.9 s after its
placement. `m454`: with the spawn pinned far away, mobs at the edge stayed for 400 ticks and went as soon
as the player came near enough to load the chunks around them. `m423`: the refused workbench was accepted
once the player stepped out of its cell.

Rejected proposals, each of which loosened a check: `m594` `hold<=5480` or `hold<=5600` (the poll
could end before 2,400 ticks), `m555` accepting the first unlit sample, `m570` returning before the
repeater delay, `m634` swapping in other chunks while still hashing ice and logs, `m423` 30 kills,
`m412` and `m458` at Peaceful (the official `getCanSpawnHere` refuses slimes larger than size 1
there). Proposed difficulty changes to `m307`, `m605`, `m585` and `m467` were not taken; those
smokes keep their frozen values.
