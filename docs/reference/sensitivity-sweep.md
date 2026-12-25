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
20 cases per defect. A defect that no case detects within these bounds is then tried on cases that
reach its code, and on new cases written for it. The wire domain has the sessions `single`, `multi`,
`rare`, `rare-multi` and `crowd`. Cases whose unmodified control fails are skipped and do not count. The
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
| `fma-push` | The same fusion in the speed that an explosion gives an entity | persistent |
| `fma-ray` | The same fusion in the step of a ray from block to block | persistent |
| `widen` | float `x + a*b` evaluated in double and rounded once (non-strict precision) | persistent |
| `overflow` | One `int`/`long` multiplication saturates instead of wrapping (block-tick LCG, chunk seed, rain hash) | single |
| `clinit` | Beta: `ChunkBlockMap` initialized inside `Block`'s initializer; 1.2.5 and other domains: one `MathHelper` sine read before the table is filled | persistent / single |
| `gc-ref` | One `RegionFileCache` soft reference found cleared | single |
| `exc-text`, `crash-text` | One exception rendered with another text on the lost-connection screen or in a crash report | single |

The client seam domains also run the classic client defects under seam names (`late-sound`,
`pitch`, `extra-rng`, `swap-motion`).

## Results

| Game | Domain | Defects | Detected | Closed now | Survived | Not activated |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `b1.7.3` | `server-simulation` | <!-- worldline:value atlas.sweep.b173.lockstep.defects -->25<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.detected -->19<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.survived -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lockstep.not_activated -->1<!-- /worldline:value --> |
| `1.2.5` | `server-simulation` | <!-- worldline:value atlas.sweep.125.lockstep.defects -->23<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.detected -->16<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.survived -->6<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.lockstep.not_activated -->1<!-- /worldline:value --> |
| `b1.7.3` | `lighting` | <!-- worldline:value atlas.sweep.b173.lighting.defects -->17<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.detected -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.lighting.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `client-simulation` | <!-- worldline:value atlas.sweep.b173.clientstep.defects -->25<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.detected -->21<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.clientstep.not_activated -->0<!-- /worldline:value --> |
| `1.2.5` | `client-simulation` | <!-- worldline:value atlas.sweep.125.clientstep.defects -->22<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.detected -->16<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.survived -->6<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.clientstep.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `client-seams` | <!-- worldline:value atlas.sweep.b173.seams.defects -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.detected -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.survived -->1<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.seams.not_activated -->1<!-- /worldline:value --> |
| `1.2.5` | `client-seams` | <!-- worldline:value atlas.sweep.125.seams.defects -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.detected -->9<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.survived -->2<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.seams.not_activated -->1<!-- /worldline:value --> |
| `b1.7.3` | `wire` | <!-- worldline:value atlas.sweep.b173.wire.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.detected -->13<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.wire.not_activated -->3<!-- /worldline:value --> |
| `1.2.5` | `wire` | <!-- worldline:value atlas.sweep.125.wire.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.detected -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.survived -->6<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.wire.not_activated -->2<!-- /worldline:value --> |
| `b1.7.3` | `saves` | <!-- worldline:value atlas.sweep.b173.saves.defects -->19<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.detected -->16<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.saves.not_activated -->0<!-- /worldline:value --> |
| `1.2.5` | `saves` | <!-- worldline:value atlas.sweep.125.saves.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.detected -->15<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.survived -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.saves.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `worldgen` | <!-- worldline:value atlas.sweep.b173.terrain.defects -->13<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.detected -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.closed -->1<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.survived -->2<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.terrain.not_activated -->0<!-- /worldline:value --> |
| `1.2.5` | `worldgen` | <!-- worldline:value atlas.sweep.125.terrain.defects -->14<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.detected -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.closed -->1<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.survived -->3<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.terrain.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `render` | <!-- worldline:value atlas.sweep.b173.render.defects -->16<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.detected -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.render.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `protocol` | <!-- worldline:value atlas.sweep.b173.protocol.defects -->17<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.detected -->5<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.survived -->10<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.protocol.not_activated -->2<!-- /worldline:value --> |
| `1.2.5` | `protocol` | <!-- worldline:value atlas.sweep.125.protocol.defects -->20<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.detected -->12<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.survived -->8<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.125.protocol.not_activated -->0<!-- /worldline:value --> |
| `b1.7.3` | `functional census` | <!-- worldline:value atlas.sweep.b173.census.defects -->13<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.detected -->8<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.closed -->0<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.survived -->4<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.b173.census.not_activated -->1<!-- /worldline:value --> |
| **Total** | <!-- worldline:value atlas.sweep.domains -->17<!-- /worldline:value --> domains | <!-- worldline:value atlas.sweep.defects -->308<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.detected -->218<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.closed -->2<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.survived -->76<!-- /worldline:value --> | <!-- worldline:value atlas.sweep.not_activated -->12<!-- /worldline:value --> |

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
smoke that fails once under a candidate is not a detection until it fails again. The same rule holds
for a wire session that ends in a timeout: `wire125-lz-resize` failed twice in the session `rare`.

A second pass looked again at the 21 defects that no case activated and at the 80 that survived:

- Nine of the 21 are now detected, eight of them by new cases: a night with mobs 4,096 blocks from the
  origin (`cov-last-night-at-4096-tail`, and `night-fight-at-4096` in the saves of both games), diagonal
  steps (`sound-steps-diagonal`, `sound-steps-diagonal-125`) and lit mobs (`light-night-mobs`). The
  session `rare` detects the ninth.
- Five of the 80 are now detected: entity order in the seams by `sound-chased` and `sound-chased-125`,
  and tracker order (both games) and one extra random draw (1.2.5) by the session `rare`.
- Eleven new defects cover what the first list missed: fused sums that reach the state, tracker order
  in server simulation, and exception text in the client. Nine are detected.
- Several reasons were wrong and are corrected in the table. The largest group is `*-lz-fma`: the
  values are recorded, but the game rounds them to float before anything can see the changed bit.

A third pass aimed 33 more runs at nine of the Beta protocol defects that survive, each with the smokes
that come closest to it: repeaters, torches and buttons for the tick defects, natural spawns, drops,
growth and decay for the others. None is detected. Two runs activated no defect (`proto-b173-lz-clinit` on
`m386-ice-snow-melt-set` and `m566-grass-spread-set`). `proto-b173-tick-delay` (`m170-repeater`) and
`proto-b173-extra-rng` (`m385-leaf-decay-set`) failed once on a busy host and passed twice on fresh
reruns, so they stay survivors. A smoke checks what a player sees in the end, and these defects leave
that equal.

A fourth pass wrote the cases that the last twelve needed. Two parts record what the older traces rounded or
normalized away: `host-parts-tail` (server) and `fault-parts-data` (client). Each defect was run twice on
Java 8, after an unmodified run gave the frozen hash.

| Defect | Detected by | What the trace keeps |
| --- | --- | --- |
| `srv-b173-lz-fma` | `host-parts-tail` | The walked distance of eight steps, where the last bit decides the float |
| `cli-b173-lz-fma` | `fault-parts-data` | The same on the client |
| `cli-b173-last-played` (for `save-b173-last-played`) | `fault-parts-data` | The time of the last play, under a set clock |
| `srv-b173-mob-rot` (for `wire-b173-mob-rot`) | `host-parts-tail` | The bytes of one mob's spawn packet |

Of the 40 Beta 1.7.3 defects that survive in their own domain, another Beta domain now detects
36. The other 4 rows are the three defects with a proof below, so no Beta defect is left without a test or a
proof.

### Three defects with a proof of no effect

`cli-b173-star-fma` and `render-lz-fma` fuse the sums that place the stars. `RenderGlobal.renderStars` draws them
from one fixed seed, so the star field is a constant, and its only output is the corners it hands to the
`Tessellator`, which stores each as a float. The class was run on Java 8 with and without the defect. The sums
differ in their last bit, but all 4,680 corners of the 780 stars are equal bit by bit. `fault-parts-data` records
every corner, and any one changed bit changes its hash.

`cli-b173-lz-identity-hash` and `render-lz-identity-hash` reverse the order of maps whose keys use the
identity hash. No test can detect them, because the order has no visible effect in the game:

- **Renderers.** The constructor of `RenderManager` walks `entityRenderMap.values()` and calls only
  `Render.setRenderManager`. No class overrides that method, and it only stores its argument in a field
  of the renderer it is called on. Calls on different renderers commute, and a second call on the same
  renderer stores the same value.
- **Statistics, in memory.** `StatFileWriter` walks a map of statistics to add or store one number per
  key. Each step reads and writes only its own key, so the steps commute.
- **Statistics, on disk.** `StatFileWriter.func_27185_a` writes the entries and computes the checksum in
  one walk, so both follow the same order. `func_27177_a` computes the checksum again in the order of
  the file and puts the entries in a map, so it reads the same statistics from any order. The order in
  the file itself follows `Object.hashCode`, which differs between two runs of the official game.

## Blind-spot closures

| Defect | Closure | Result |
| --- | --- | --- |
| `terrain-b173-lz-fma`, `terrain125-lz-fma` | Opt-in `WORLDLINE_TERRAIN_NOISE=1` (`noise=<doubles>/<digest>` per chunk, `terrain/common/TerrainNoise.java`) on `real-start-m111-o` | Detected in both games on the first chunk; official and mapped controls agree; removing the 625 `noise=` tokens gives the frozen pin byte for byte. The fused `NoiseGeneratorPerlin.lerp` changes density bits in every chunk but never moves a block across 61 (Beta) and 67 (1.2.5) frozen traces. |

## Blind-spot map

Every remaining row of `atlas-sweep.tsv` names its category, its reason and, where one exists, the
smallest observation that would expose it.

| Category | Defects | Why the frozen evidence stays equal | Smallest observation that would expose it |
| --- | --- | --- | --- |
| Lost in rounding: fused movement | `*-lz-fma` in 1.2.5 server and client simulation, and in both games in saves, wire, protocol, lighting and seams | `Entity.moveEntity` fuses `x*x + z*z`, and the game turns each sum into a float at once (`sqrt_double` returns float, `distanceWalkedModified` is a float) or only compares it in the step-up test. A walk where the last bit decides the float is rare. In Beta, `host-parts-tail` and `fault-parts-data` hold eight such steps and detect the defect. | For 1.2.5: the same eight steps. |
| Lost in rounding: rays on the server | `srv-b173-lz-fma-ray`, `srv125-lz-fma-ray` | The server narrows the point of a ray hit to float, or asks only whether the ray hits. The client keeps the point in double and detects the defect. | None. |
| Below observation: render | `render-lz-fma` (star field), `render-lz-overflow` (one rain splash), `render-lz-clinit` (one sine read) | The change is below one pixel or lasts one frame. | None for the star field, which has a proof of no effect. |
| No effect or covered: region file | `*-lz-gc-ref` (except Beta saves) | A region file opened again changes only `SizeOnDisk` in `level.dat`. 1.2.5 never writes that tag; in Beta, saves detects it (`all-entities-roundtrip`). | None. |
| Normalized by design | `*-last-played`, `wire-b173-mob-rot`, `wire125-player-ping`, `cli-b173-lz-identity-hash`, `*-lz-entity-order` on the wire | `WorldDigest` normalizes `LastPlayed` and Beta client simulation detects it; `WireNormalizer` N6/N7 drop tracker motion and ping; `ClientstepStatsFile` rewrites stats in stat-id order. | None. |
| Random in the game | `seams-b173-lz-identity-hash`, `seams125-lz-identity-hash` | Identity hashes change from run to run in the game itself, so no trace can keep their order. | None. |
| Covered by another domain | NBT key order and String hashing outside saves; entity order in saves and protocol; RNG, tick ties and overflow in protocol; 1.2.5 TileTicks ties on the wire and in protocol | The domain observes final or black-box state. The same defect is detected by saves, server simulation, lighting or render (see the per-defect table). | None. |
| Synchronous or settled light | `*-light-order` outside Beta lighting | 1.2.5 Sky and Block updates commute; other Beta traces hash settled light. Beta lighting and `observe-light-updates 1` detect it. | None. |
| Single stale read | `*-lz-clinit` in 1.2.5 client, saves, wire, seams, terrain and census | One `MathHelper` sine read returns 0 and the next call is correct. The same model is detected by 1.2.5 server simulation (`mp-world-border-tail`) and protocol. | A persistent partial-table model. |
| No effect: exception text | `*-lz-exc-text` on the server | The server passes the text as an argument of `disconnect.genericReason`, prints only that key to its log and sends no kick packet. The client shows the text on its screen, and `mp-fault-drops` detects the change there. | None. |
| Unreached: strafing on the wire | `wire-b173-lz-widen`, `wire125-lz-widen` | Wire sessions run without monsters, so no mob strafes on the server. | A wire session with monsters. |
| Unreached: table size | `wire-b173-lz-resize`, `proto-b173-lz-resize` | The size of the table changes the order only near a multiple of 4,096 blocks, and these worlds stay near the origin. | A session 4,096 blocks from the origin. |
| Unreached: knockback | `census-lz-fma` | The fused sum goes through `sqrt_double`, which returns float. | None. |
| Out of scope | `census-sound-pitch`, `census-lz-*` | The census records server-side tables. | None. |

### Written up for other areas

- **Client simulation 1.2.5.** A key that records the first `MathHelper.sin` results would expose
  `cli125-lz-clinit`. Exception text in the 1.2.5 client has no defect yet, because this client has
  no case with a lost connection.
- **Protocol.** One entity scenario that records the order of S2C entity packets in a tick would
  expose `proto125-lz-tracker-iter`; the same record in a Beta smoke would cover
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
  size), the order of `World.loadedEntityList`, and the update order of the entity tracker.
- Fused multiply-add in the push of an explosion, and in the rays that the client casts.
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
- Client input, sound timing and parameters, food, swing, wheel, crash report text, and the exception
  text on the Beta lost-connection screen.
- Rendering of camera, fog, light curve, ambient occlusion, sky angle, HUD, animation and entity
  order; widened float sky colour.

**Still blind**

- Fused floating point in the rays of the server, and in 1.2.5 in the walked distance of
  `Entity.moveEntity`: the game rounds the result to float first, so a difference is about one in 2^29.
- Float rounding in sub-pixel vertex math other than the Beta star field, which has a proof.
- Entity tracker update order inside the protocol scenarios (server simulation and the wire see it).
- Exception text in the server log, and on the 1.2.5 lost-connection screen.
- Garbage collection timing of `RegionFileCache` soft references in 1.2.5 (the defect has no effect
  there; Beta sees it).
- A single stale read of a static table during cyclic class initialization (`MathHelper`) outside
  1.2.5 server simulation and protocol.
- Identity-hash order of maps that are normalized or commute (stats files, renderer registries).
