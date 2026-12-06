---
title: Sensitivity sweep
description: Second Sensitivity Atlas campaign over every frozen case, with optimizer-model defects, the blind-spot map, and which subsystems a Lazuli optimization can rely on.
status: stable
since: 2.0
---

# Sensitivity sweep

The sweep reruns the [Sensitivity Atlas](sensitivity-atlas.md) over the evidence frozen today and
adds defects that model what a translator or optimizer such as Lazuli could change without touching
game logic. Each defect runs against the frozen cases of its domain, first its default case, then
cases whose names match its subsystem, then the rest, until one case detects it. A defect that
activates in some case and is detected by none is a blind spot.

`oracles/harness/sensitivity/sweep.py` runs the campaign and resumes from `rows.jsonl`. A case's
unmodified control runs once and is checked against its pin; later candidates of the same case reuse
that observation through `WORLDLINE_SENSITIVITY_CONTROL`, and a stale or edited file falls back to a
fresh control. Activation stays a separate witness (`SENSITIVITY_EXERCISED`) and never counts as
detection. A scenario that restarts its server may print one witness per server start.

```text
python3 oracles/harness/sensitivity/sweep.py --out .worldline/sensitivity/sweep --domain lockstep --game 1.2.5
python3 oracles/harness/sensitivity/sweep.py --out DIR --merge RUN1 RUN2 ...
python3 oracles/harness/sensitivity/sweep_probes.py --out .worldline/sensitivity/probes
```

Each defect sweeps every case of its domain, with three bounds: Beta 1.7.3 render takes at most 20
scenes (render runs on the workstation, one scene at a time), Beta 1.7.3 protocol takes at most 24
of the 481 data-driven smokes that ExternalConformance replays, and client simulation takes at most
20 cases per defect. Cases whose unmodified control fails are skipped and do not count. The
per-defect result, including the case that detected it or the reason it remains, is
`oracles/harness/sensitivity/atlas-sweep.tsv`.

## Optimizer-model defects

`agent/AtlasCatalogC.java` installs these families; `AtlasLazuliHooks.java` prints a witness only when
the change moves a value or an order.

| Family | Fault | Kind |
| --- | --- | --- |
| `hash-iter`, `tracker-iter` | A `HashSet`/`HashMap` hands out its elements in reverse (block-tick chunk set, entity tracker, structure map) | persistent |
| `resize` | Mob spawning walks its eligible-chunk set in the order of a 65,536-bucket table | persistent |
| `identity-hash` | Every group of equal-hash elements in reverse (1.2.5 TileTicks ties; identity-keyed stats and renderer maps) | persistent |
| `string-hash` | NBT compound keys written in the order of a different String hash | persistent |
| `entity-order` | The first two entries of `World.loadedEntityList` exchanged once | single |
| `tick-tie` | Scheduled ticks due in the same tick run in reverse entry order | persistent |
| `fma` | `x + a*b` with one rounding (`Math.fma`) in movement, noise, knockback or the star field | persistent |
| `widen` | float `x + a*b` evaluated in double and rounded once (non-strict precision) | persistent |
| `overflow` | One `int`/`long` multiplication saturates instead of wrapping (block-tick LCG, chunk seed, rain hash) | single |
| `clinit` | Beta: `ChunkBlockMap` initialized inside `Block`'s initializer; 1.2.5 and other domains: one `MathHelper` sine read before the table is filled | persistent / single |
| `gc-ref` | One `RegionFileCache` soft reference found cleared | single |
| `exc-text`, `crash-text` | One exception rendered with another text in a kick reason or crash report | single |

The client seam domains also run the classic client defects under seam names (`late-sound`,
`pitch`, `extra-rng`, `swap-motion`).

## Results

| Game | Domain | Defects | Detected | Closed now | Survived | Not activated |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `b1.7.3` | `server-simulation` | <!-- worldline:value atlas.sweep.b173.lockstep.defects -->21<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.detected -->15<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.survived -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.not_activated -->1<!-- /worldline:value --> |
| `1.2.5` | `server-simulation` | <!-- worldline:value atlas.sweep.125.lockstep.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.detected -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.survived -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.not_activated -->1<!-- /worldline:value --> |
| `b1.7.3` | `lighting` | <!-- worldline:value atlas.sweep.b173.lighting.defects -->17<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.detected -->13<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.not_activated -->1<!-- /worldline:value --> |
| `b1.7.3` | `client-simulation` | <!-- worldline:value atlas.sweep.b173.clientstep.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.detected -->15<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.not_activated -->1<!-- /worldline:value --> |
| `1.2.5` | `client-simulation` | <!-- worldline:value atlas.sweep.125.clientstep.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.detected -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.survived -->6<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `client-seams` | <!-- worldline:value atlas.sweep.b173.seams.defects -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.detected -->7<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.survived -->2<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.not_activated -->3<!-- /worldline:value --> |
| `1.2.5` | `client-seams` | <!-- worldline:value atlas.sweep.125.seams.defects -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.detected -->7<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.not_activated -->2<!-- /worldline:value --> |
| `b1.7.3` | `wire` | <!-- worldline:value atlas.sweep.b173.wire.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.detected -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.survived -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.not_activated -->3<!-- /worldline:value --> |
| `1.2.5` | `wire` | <!-- worldline:value atlas.sweep.125.wire.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.detected -->9<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.survived -->8<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.not_activated -->3<!-- /worldline:value --> |
| `b1.7.3` | `saves` | <!-- worldline:value atlas.sweep.b173.saves.defects -->19<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.detected -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.not_activated -->2<!-- /worldline:value --> |
| `1.2.5` | `saves` | <!-- worldline:value atlas.sweep.125.saves.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.detected -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.survived -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.not_activated -->1<!-- /worldline:value --> |
| `b1.7.3` | `worldgen` | <!-- worldline:value atlas.sweep.b173.terrain.defects -->13<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.detected -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.closed -->1<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.survived -->2<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.not_activated -->0<!-- /worldline:value --> |
| `1.2.5` | `worldgen` | <!-- worldline:value atlas.sweep.125.terrain.defects -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.detected -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.closed -->1<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `render` | <!-- worldline:value atlas.sweep.b173.render.defects -->16<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.detected -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `protocol` | <!-- worldline:value atlas.sweep.b173.protocol.defects -->17<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.detected -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.survived -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.not_activated -->2<!-- /worldline:value --> |
| `1.2.5` | `protocol` | <!-- worldline:value atlas.sweep.125.protocol.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.detected -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.survived -->8<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `functional census` | <!-- worldline:value atlas.sweep.b173.census.defects -->13<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.detected -->8<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.not_activated -->1<!-- /worldline:value --> |
| **Total** | <!-- worldline:value atlas.sweep.domains -->17<!-- /worldline:value --> domains | <!-- worldline:value atlas.sweep.defects -->294<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.detected -->191<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.closed -->2<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.survived -->80<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.not_activated -->21<!-- /worldline:value --> |

`Closed now` counts defects that survived every frozen case and are detected through an opt-in
observation key that leaves the frozen hashes unchanged. No pre-existing frozen hash or PIN changed.

Against the first Atlas, the grown evidence detects 116 of the same 134 defects on frozen cases.
Two former survivors are now detected (`cli-b173-light-order` by `cov-blocks-placement-tail`,
`wire-b173-extra-rng` by the two-client session). One former detection now survives:
`proto-b173-tick-delay` delays a redstone tick by one, and `m116-redstone-wire-power` still passes
because its signal waits for the outcome.

Three Beta protocol detections did not reproduce, so the table counts them as survived:
`proto-b173-lz-fma` (`m444-remaining-mob-drops-rest`, a 75-second timeout; three fresh reruns
passed), `proto-b173-lz-tracker-iter` (`m115-lever-activation`; two reruns passed) and
`proto-b173-lz-clinit` (`m127-cross-chunk-redstone-recovery`; one rerun passed). A data-driven
smoke that fails once under a candidate is not a detection until it fails again.

## Blind-spot closures

| Defect | Closure | Result |
| --- | --- | --- |
| `terrain-b173-lz-fma`, `terrain125-lz-fma` | Opt-in `WORLDLINE_TERRAIN_NOISE=1` (`noise=<doubles>/<digest>` per chunk, `terrain/common/TerrainNoise.java`) on `real-start-m111-o` | Detected in both games on the first chunk; official and mapped controls agree; removing the 625 `noise=` tokens gives the frozen pin byte for byte. The fused `NoiseGeneratorPerlin.lerp` changes density bits in every chunk but never moves a block across 61 (Beta) and 67 (1.2.5) frozen traces. |

## Blind-spot map

Every remaining row of `atlas-sweep.tsv` names its category, its reason and, where one exists, the
smallest observation that would expose it.

| Category | Defects | Why the frozen evidence stays equal | Smallest observation that would expose it |
| --- | --- | --- | --- |
| Below observation: fused movement | `*-lz-fma` in server simulation, client simulation, saves, wire, protocol, lighting and seams | `Entity.moveEntity` fuses `x*x + z*z` in the step-up test and in `distanceWalked`. A last-bit change moves a decision only on an exact boundary, and no frozen state records the values. No domain detects it. | Opt-in key recording `distanceWalkedModified` and step-up inputs per entity per tick (server-simulation and client-simulation areas: written up below). |
| Below observation: render | `render-lz-fma` (star field), `render-lz-overflow` (one rain splash), `render-lz-clinit` (one sine read) | The change is below one pixel or lasts one frame. | A render key hashing the star display-list vertex floats. |
| Commutes | `*-lz-gc-ref` (except Beta saves) | A cleared `RegionFileCache` soft reference reopens the region file, which reads the same header. Beta saves detects the reopened file's size in `level.dat` (`all-entities-roundtrip`). | None needed: the defect has no effect. |
| Normalized by design | `*-last-played`, `wire-b173-mob-rot`, `wire125-player-ping`, `cli-b173-lz-identity-hash`, `*-lz-tracker-iter` and `*-lz-entity-order` on the wire | `WorldDigest` normalizes `LastPlayed`; `WireNormalizer` N6/N7 drop tracker motion and ping; `ClientstepStatsFile` rewrites stats in stat-id order. | A wire trace variant that keeps tracker packet order (wire/protocol area). |
| Covered by another domain | NBT key order and String hashing outside saves; entity order in saves, seams, protocol; RNG, tick ties and overflow on the wire and in protocol; 1.2.5 TileTicks ties on the wire and in protocol | The domain observes final or black-box state. The same defect is detected by saves, server simulation, lighting or render (see the per-defect table). | None. |
| Synchronous or settled light | `*-light-order` outside Beta lighting | 1.2.5 Sky and Block updates commute; other Beta traces hash settled light. Beta lighting and `observe-light-updates 1` detect it. | None. |
| Single stale read | `*-lz-clinit` in 1.2.5 client, saves, wire, seams, terrain and census | One `MathHelper` sine read returns 0 and the next call is correct. The same model is detected by 1.2.5 server simulation (`mp-world-border-tail`) and protocol. | A persistent partial-table model. |
| Unreached | `*-lz-exc-text` on the server, `*-lz-widen` and `*-lz-resize` where mobs or strafing never occur | No case throws inside `NetworkManager`, or the site never changes a value. In 1.2.5 protocol the kick text changed in `p29-custom-payload-bounds` but the trace does not record it. | Record the `0xFF` kick reason in the p29 custom-payload trace (protocol area). |
| Out of scope | `census-sound-pitch`, `census-lz-*` | The census records server-side tables. | None. |

### Written up for other areas

These closures need cases or keys in areas where other work reseals PINs, so they are described here
instead of added:

- **Server simulation (Beta and 1.2.5).** A `observe-walk 1` script key that prints
  `distanceWalkedModified` and the two step-up squared distances as float/double bits per entity per
  tick would expose `srv-b173-lz-fma` and `srv125-lz-fma`; stripping the lines must give the frozen
  trace, as `observe-tiles 1` does.
- **Client simulation (Beta and 1.2.5).** The same key in `client-trace` would expose
  `cli-b173-lz-fma` and `cli125-lz-fma`; a key that records the first `MathHelper.sin` results would
  expose `cli125-lz-clinit`.
- **Protocol 1.2.5.** `p29-custom-payload-bounds` should record the `0xFF` kick reason text
  (`proto125-lz-exc-text`), and one entity scenario should record S2C entity packet order per tick
  (`proto125-lz-tracker-iter`); the same record in a Beta smoke would cover
  `proto-b173-lz-tracker-iter`.

## What Lazuli can rely on

Lazuli optimizations in a subsystem on the first list count as proven by Worldline: a change there
that alters behavior fails at least one frozen case. On the second list Worldline cannot see the
change, so an optimization there needs its own proof.

**Seen well enough to count as proven**

- Random number streams: one extra draw in server ticks, weather, worldgen, lighting, saves, client
  and wire.
- Scheduled block ticks: delays, ordering, and ties between ticks due in the same tick.
- Iteration order of the block-tick chunk set and of mob-spawn chunk sets (hash order and table
  size), and the order of `World.loadedEntityList`.
- Integer overflow of the block-tick LCG and of the chunk population seed.
- 1.2.5 TileTicks order under identity-hash ties (server simulation `nether`, saves
  `roundtrip-reload`).
- NBT write order, String hashing of NBT keys, saved tags, region writes, and Beta region file reopen.
- Beta class initialization order of `ChunkBlockMap` against `Block`.
- Worldgen features, decoration order, surface, caves, ores, lakes, trees, and widened float
  arithmetic in cave carving.
- Density noise arithmetic, including fused multiply-add, through `WORLDLINE_TERRAIN_NOISE=1`.
- Lighting propagation, decay, sky shadow and Beta mid-drain order.
- Packet fields, packet order and chunk payloads on the wire and in protocol.
- Client input, sound timing and parameters, food, swing, wheel and crash report text.
- Rendering of camera, fog, light curve, ambient occlusion, sky angle, HUD, animation and entity
  order; widened float sky colour.

**Still blind**

- Fused or widened floating point in `Entity.moveEntity` (step-up test and walked distance), on the
  server and the client.
- Float rounding in the render star field and other sub-pixel vertex math.
- Entity tracker update order in both games (normalized on the wire, unrecorded in protocol).
- Exception message text (kick reasons; only crash report text is seen).
- Garbage collection timing of `RegionFileCache` soft references in 1.2.5 (the defect has no effect
  there; Beta sees it).
- A single stale read of a static table during cyclic class initialization (`MathHelper`) outside
  1.2.5 server simulation and protocol.
- Identity-hash order of maps that are normalized or commute (stats files, renderer registries).
