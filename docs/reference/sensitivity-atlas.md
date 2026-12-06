---
title: Sensitivity Atlas
description: First-party fault-injection sensitivity campaign across all 15 Beta 1.7.3 and Minecraft 1.2.5 evidence domains, blind-spot closures, and written reasons for surviving activations.
status: stable
since: 2.0
---

# Sensitivity Atlas

The Sensitivity Atlas measures which first-party bytecode defects each frozen evidence domain can
detect. Every entry runs an unmodified control against the domain's frozen hash, then runs a fresh
JVM carrying a targeted load-time bytecode intervention (`oracles/harness/sensitivity/agent/`). Every
mutant emits an independent activation witness (`SENSITIVITY_EXERCISED`) proving the fault
executed; the witness never counts as detection.

Raw campaign logs, JSON summaries, and TSV tables stay outside `evidence/` under gitignored
`local/reports/sensitivity-atlas/` (or `.worldline/sensitivity/` for ad-hoc runs).

## Scope and defect classes

The Atlas covers all **15** evidence domains across Beta 1.7.3 (9 domains) and Minecraft 1.2.5
(6 domains), with **134** first-party defects (8 to 10 per domain). Across the catalog, every
required defect class is exercised:

- **Extra RNG draw** (`Random.nextInt` / `Math.random` advance in world ticks, weather, worldgen,
  lighting, render, saves, wire, protocol, and census).
- **Off-by-one tick / scheduled delay** (scheduled tick delay, furnace burn/progress tick, sky
  celestial angle, wire `Packet4UpdateTime`, saved `level.dat` `Time`, fuel burn time).
- **Swapped field write** (entity `motionX`/`motionZ`, spawn coordinates, block coordinates,
  light region bounds, fog color, options, server-list ping counts, entity hitbox dimensions).
- **Dropped packet field** (`Packet53BlockChange` block type/metadata, `Packet51MapChunk` nibble,
  `Packet6SpawnPosition`, `Packet8UpdateHealth`, `Packet50PreChunk`, `Packet103SetSlot`,
  `Packet130UpdateSign`, `Packet132TileEntityData`, `Packet250CustomPayload`).
- **NBT key order and NBT tag mutation** (swapping compound write order, rounding `NBTTagFloat` to
  binary16, mutating `Count`, `Biomes`, `LastPlayed`, `Packet103SetSlot` item NBT).
- **Chunk decoration order** (swapping chunk feature decoration order in Beta 1.7.3
  `ChunkProviderGenerate` and 1.2.5 `BiomeDecorator`).
- **Light update order** (reversing Beta 1.7.3 pending light-region drain order and 1.2.5
  synchronous `Sky`/`Block` update order).
- **One-tick sound delay and sound parameters** (deferring sound delivery by one client tick and
  halving sound pitch on both Beta 1.7.3 and 1.2.5 clients).

## Per-domain detection summary (before vs after)

Baseline (`Before`) ran all 134 defects against the initial evidence selection (`79` detected, `38`
survived, `11` not-exercised, `6` inconclusive, `0` control divergences). After closing blind spots
with three new 4/4 frozen cases, opt-in observation keys, and case/hook refinements (`After`), all
**134/134** defects activate cleanly (`0` not-exercised, `0` inconclusive, `0` control divergences):
**115** are detected directly on frozen evidence, **2** more are closed via opt-in observation keys
without altering pre-existing frozen hashes (**117/134** detected or opt-in closed), and the
remaining **17** activated survivors each have a written reason below.

| Game | Domain | Mutants | Before (Det / Sur / NE / Inc) | After (Det / Opt-in / Sur / NE / Inc) |
| --- | --- | ---: | --- | --- |
| `b1.7.3` | `server-simulation` (`lockstep`) | 10 | 6 / 4 / 0 / 0 | 8 / 1 / 1 / 0 / 0 |
| `1.2.5` | `server-simulation` (`lockstep`) | 8 | 5 / 2 / 0 / 1 | 6 / 0 / 2 / 0 / 0 |
| `b1.7.3` | `lighting` | 8 | 3 / 2 / 2 / 1 | 8 / 0 / 0 / 0 / 0 |
| `b1.7.3` | `client-simulation` (`clientstep`) | 9 | 6 / 2 / 0 / 1 | 8 / 0 / 1 / 0 / 0 |
| `1.2.5` | `client-simulation` (`clientstep`) | 9 | 4 / 2 / 2 / 1 | 8 / 0 / 1 / 0 / 0 |
| `b1.7.3` | `wire` | 10 | 6 / 1 / 3 / 0 | 8 / 0 / 2 / 0 / 0 |
| `1.2.5` | `wire` | 9 | 5 / 2 / 2 / 0 | 7 / 0 / 2 / 0 / 0 |
| `b1.7.3` | `saves` | 9 | 7 / 1 / 1 / 0 | 8 / 0 / 1 / 0 / 0 |
| `1.2.5` | `saves` | 9 | 6 / 3 / 0 / 0 | 8 / 0 / 1 / 0 / 0 |
| `b1.7.3` | `worldgen` (`terrain`) | 9 | 1 / 8 / 0 / 0 | 8 / 0 / 1 / 0 / 0 |
| `1.2.5` | `worldgen` (`terrain`) | 9 | 5 / 3 / 0 / 1 | 7 / 1 / 1 / 0 / 0 |
| `b1.7.3` | `render` | 9 | 6 / 2 / 0 / 1 | 9 / 0 / 0 / 0 / 0 |
| `b1.7.3` | `protocol` | 8 | 4 / 3 / 1 / 0 | 6 / 0 / 2 / 0 / 0 |
| `1.2.5` | `protocol` | 9 | 8 / 1 / 0 / 0 | 8 / 0 / 1 / 0 / 0 |
| `b1.7.3` | `census` | 9 | 7 / 2 / 0 / 0 | 8 / 0 / 1 / 0 / 0 |
| **Total** | **15 domains** | **134** | **79 / 38 / 11 / 6** | **115 / 2 / 17 / 0 / 0** |

## Blind-spot closures

All pre-existing frozen hashes across every domain remain byte-identical, and
`evidence/b1.7.3/vanilla/server-simulation/PIN` is unchanged.

### New 4/4 frozen cases

Each new case passed the full 4/4 twin verification (official twice and mapped twice, reusing
unchanged case proofs through `FreezeProof` where supported):

| Domain | New frozen case | Frozen SHA-256 | Sealed PIN `evidence.sha256` | Blind spots closed |
| --- | --- | --- | --- | --- |
| `b1.7.3` `lighting` | `evidence/b1.7.3/vanilla/lighting/light-sky-decay.{script,sha256,trace}` | `d8538b7db1b93630b593d2c7eb7fd6868deb201bce8b22ebf248be912395fb0c` | `bddef1b00230e41a5d546a9719109e0a23dc646e36120b32bbd3903ed4bf8efb` | `light-sky-shadow` (opaque stone roof under open sky), `light-block-decay` (breaking an active glowstone emitter) |
| `1.2.5` `server-simulation` | `evidence/1.2.5/vanilla/server-simulation/repeater-piston-race.{script,sha256}` | `2259e50eb80897ec4d1498c00cdb79bf6eb7abb1937d8276e9802bf2ce351768` | `056695a458bef776c36eb11717aa93e5b964391ff3e281ffdc2b431b7d79daa7` | `srv125-scheduled-order` (same-tick competing repeater/piston scheduled-update tie) |
| `1.2.5` `client-simulation` | `evidence/1.2.5/vanilla/client-simulation/sound-wheel-125.{script,sha256}` | `8e821e9f1b6adf52c57777f94565ce52f1a4be4a7afbcda3c43f3f8340b0b18a` | `da9872a27218900a56cec5523d03f878c15688f2cae889984d028c165028860c` | `cli125-swing`, `cli125-wheel`, `cli125-pitch` (waits until tick 4 after `leftClickCounter == 10000` clears, adds `wheel`, enables `observe-sound-params 1`) |

### Opt-in observation keys

Where adding a default trace field would churn pre-existing frozen hashes (or touch the sealed
`b1.7.3/vanilla/server-simulation/PIN`), opt-in keys expose the missing signal while projecting
cleanly back to the exact frozen hash when stripped:

| Opt-in key | Format / oracle | Probe target & mutant | Result & projection back to frozen hash |
| --- | --- | --- | --- |
| `observe-tiles 1` | `lockstep-script 1` / `lockstep-trace 1` (`te`, `te-` lines) | `b1.7.3` `mp-blocks-containers-world` (`srv-b173-furnace-tick`) | `detected` (63 `te`/`te-` lines strip to exact `273acdc5a5e0c5b764f46fa1500ddd5a4e518ddada9cd53e2ebbdf1b12f52fe2`; also detected directly via furnace state changes) |
| `observe-light-updates 1` | `lockstep-script 1` / `lockstep-trace 1` (`midlight` lines) | `b1.7.3` `block-physics` (`light-order`) | `detected` (tick 1 `midlight 0 -30 2 24 0 15` vs `0 0`; stripping `midlight` lines projects to exact `8ad7a807c36051ba1b75b88f58adafa10f7bb39b8b9eee64344ce78e86d271a1`) |
| `observe-sound-params 1` | `client-script` / `client-trace` (`se` lines) | `1.2.5` `sound-wheel-125` (`cli125-pitch`) | `detected` (tick 18 `se step.gravel ... 3f800000` vs `3f000000`; enabled directly in frozen `sound-wheel-125.script`) |
| `WORLDLINE_TERRAIN_ENTITIES=1` | `terrain-trace 1` (`entities=` chunk token) | `1.2.5` `real-start-m111-o` (`terrain125-worldgen-mobs`) | `detected` (chunk `14 2` `entities=1/c6d566e7b102a941` vs `entities=0`; stripping 625 `entities=` tokens projects to exact `d0d97404c9ccabb1d05ddd78e8913e7a17cf2c9b9450ef8a38a3d9285f969294`) |

### Notable existing-case closures and audited findings

- **Beta 1.7.3 worldgen halo masking (`gen-1-o`):** `gen-1-o` loads a `[-6..6]` chunk halo while
  hashing only `[-4..4]`, so single-shot mutations (`terrain-ore-size`, `terrain-lake-material`,
  `terrain-tree-height`, `terrain-cave-seed`, `terrain-surface`, `terrain-decoration-rng`) fired on
  outer halo chunks outside the hashed window. Switching the Atlas defaults to `real-start-m111-o`,
  `real-start-gen-1-o`, and `real-start-gen-2-o` (which hash every loaded chunk) closed all six.
- **1.2.5 client `leftClickCounter` startup lockout:** `basics-125.script` pressed `@ 1 mouse 0 down`
  while `Minecraft.leftClickCounter == 10000` (set by `setIngameFocus()`), preventing an arm swing.
  `sound-wheel-125.script` waits until tick 4 (after tick 1 resets the counter) and exercises both
  arm swing and hotbar wheel selection.
- **Beta 1.7.3 protocol `m29` vs `m112`:** `m29-remote-chunk-snapshot` emits a static
  `WORLDLINE_M29_TRACE` summary without hashing `Packet51MapChunk` metadata nibble bytes;
  `m112-fixed-seed-lighting` hashes all 32,768 sky/block light nibbles (`proto-b173-chunk-nibble`
  detected), and `b1.7.3 wire` `chunk-nibble` hashes all 81,920 inflated bytes including metadata
  nibbles (`detected`).
- **1.2.5 `save-all` multi-dimension `level.dat` overwrite:** Vanilla 1.2.5 `save-all` writes
  `level.dat` sequentially for Overworld, Nether, and End, so End's `DerivedWorldInfo`
  (`SpawnX=0, SpawnY=50, SpawnZ=0`) overwrites Overworld's `level.dat` while Nether writes
  `level.dat_old` (`SpawnX=0, SpawnY=64, SpawnZ=0`), erasing a `SpawnX`/`SpawnZ` swap. Swapping
  `SpawnX`/`SpawnY` once per `WorldInfo` instance (`save125-swap-spawn-xy`) detects the field swap
  cleanly on `fresh-world`.
- **Render light curve and night RNG:** `terrain-day-fancy` operates at sky light 15 where low-end
  light-curve scaling is invisible; `opt-cave-ao-on` detects `render-light-curve`, and
  `terrain-night` detects `render-extra-rng`.
- **Beta 1.7.3 lockstep & clientstep existing-case closures:** `scheduled-order` closes on
  `repeater-piston-race`, and `client-pitch` closes on `perc-mobs` (which enables entity sound
  lines with float pitch bits).

## Written reasons for remaining activated survivors (17)

Every mutant that activated (`SENSITIVITY_EXERCISED`) and remained equal on frozen evidence after
closures falls into one of six explicit categories:

| # | Game | Domain | Mutant | Case | Category & written reason |
| ---: | --- | --- | --- | --- | --- |
| 1 | `b1.7.3` | `saves` | `save-b173-last-played` | `fresh-world` | **Intentional normalization:** wall-clock `Data.LastPlayed` is normalized by `WorldDigest.inspectLevelDat` by design. |
| 2 | `1.2.5` | `saves` | `save125-last-played` | `fresh-world` | **Intentional normalization:** wall-clock `Data.LastPlayed` is normalized by `WorldDigest.inspectLevelDat` by design. |
| 3 | `b1.7.3` | `wire` | `wire-b173-mob-rot` | `single` | **Intentional normalization:** `0x18 MobSpawn` yaw is normalized (`rot=(NORM)`) by `WireNormalizer` Rule N4. |
| 4 | `1.2.5` | `wire` | `wire125-player-ping` | `single` | **Intentional normalization:** `0xC9 PlayerInfo` latency is normalized (`ping=NORM`) by `WireNormalizer` Rule N7. |
| 5 | `1.2.5` | `server-simulation` | `srv125-light-order` | `players-actions` | **Commuting 1.2.5 synchronous lighting:** 1.2.5 replaced Beta's deferred light queue with synchronous `World.updateAllLightTypes`, where Sky and Block nibble planes are independent and commute on exit. |
| 6 | `1.2.5` | `client-simulation` | `cli125-light-order` | `blocks-tesr-fx-125` | **Commuting 1.2.5 synchronous lighting:** same synchronous Sky/Block commutativity in `World.updateAllLightTypes`. |
| 7 | `1.2.5` | `worldgen` | `terrain125-light-order` | `real-start-m111-o` | **Commuting 1.2.5 synchronous lighting:** same synchronous Sky/Block commutativity during 1.2.5 worldgen. |
| 8 | `b1.7.3` | `client-simulation` | `cli-b173-light-order` | `placing` | **Settled-light scope:** `client-simulation` hashes settled chunk light arrays; Beta 1.7.3 mid-drain light ordering is covered by `b1.7.3 lighting` (`light-pair`) and opt-in `observe-light-updates 1`. |
| 9 | `b1.7.3` | `worldgen` | `terrain-b173-light-order` | `real-start-m111-o` | **Settled-light scope:** `worldgen` hashes settled chunk light arrays; mid-drain ordering is covered by `b1.7.3 lighting`. |
| 10 | `b1.7.3` | `protocol` | `proto-b173-light-order` | `m112-fixed-seed-lighting` | **Settled-light scope:** `m112` hashes settled chunk light histograms sent over `Packet51MapChunk`; mid-drain ordering is covered by `b1.7.3 lighting`. |
| 11 | `b1.7.3` | `server-simulation` | `srv-b173-nbt-key-order` | `save-cycles` | **Domain boundary (in-memory vs on-disk NBT):** simulation traces hash in-memory world state rather than raw compound write order; covered by `b1.7.3 saves` (`save-key-order` -> `detected`). |
| 12 | `1.2.5` | `server-simulation` | `srv125-nbt-key-order` | `players-actions` | **Domain boundary (in-memory vs on-disk NBT):** simulation traces hash in-memory world state; covered by `1.2.5 saves` (`save125-key-order` -> `detected`). |
| 13 | `b1.7.3` | `wire` | `wire-b173-extra-rng` | `single` | **Black-box TCP scope:** wire transcripts observe outbound packets, not internal server `world.rand` state unless a packet payload changes; covered by `b1.7.3` `server-simulation`, `client-simulation`, `lighting`, and `saves`. |
| 14 | `1.2.5` | `wire` | `wire125-extra-rng` | `single` | **Black-box TCP scope:** same black-box boundary on Protocol 29 wire; covered by `1.2.5` `server-simulation`, `client-simulation`, and `saves`. |
| 15 | `b1.7.3` | `protocol` | `proto-b173-extra-rng` | `m153-dispenser-eject` | **Black-box TCP scope:** protocol smokes assert observable wire behavior, not background weather RNG; covered by white-box `b1.7.3` simulation and saves domains. |
| 16 | `1.2.5` | `protocol` | `proto125-extra-rng` | `p29-entity-mob-spawn-metadata` | **Black-box TCP scope:** Protocol 29 smokes assert observable wire traces, not background weather RNG; covered by white-box `1.2.5` simulation and saves domains. |
| 17 | `b1.7.3` | `census` | `census-sound-pitch` | `all` | **Server-side tabular scope:** `behavior/functional-census/` records server attributes, drops, combat, knockback, mining, crafting, and fuel tables, not client audio; sound pitch is covered by `b1.7.3 clientstep` (`client-pitch`) and `1.2.5 clientstep` (`cli125-pitch`). |

## Running the Atlas

From the repository root with JDK 21 on `PATH` and headless environment (`unset DISPLAY
WAYLAND_DISPLAY XAUTHORITY`):

```text
python3 oracles/harness/sensitivity/run.py atlas --out local/reports/sensitivity-atlas/run
python3 oracles/harness/sensitivity/run.py atlas --domain lighting --game b1.7.3
python3 oracles/harness/sensitivity/atlas_probes.py --out local/reports/sensitivity-atlas/optin-probes
PYTHONDONTWRITEBYTECODE=1 python3 -m unittest discover -s oracles/harness/sensitivity -v
```

See [Verifying changes quickly](../guides/verifying-changes-quickly.md#test-which-changes-a-frozen-case-can-detect)
for single-mutant runs, output directory format, and status definitions.

## Playtest acceptance: the furnace case

`testkit/acceptance/PlaytestAcceptance.java` checks that a Playtest spec catches
`srv-b173-furnace-tick`. It runs `testkit/acceptance/furnace/FurnaceSpec.java` on the controlled
b1.7.3 client twice: unmodified, where the stick burns out at tick 101 and the spec passes, and
with the defect, where the furnace stays lit one tick longer and the spec fails at tick 101.

The defect comes from the same Atlas agent and hooks as `run.py`. The runner compiles them into
`.worldline/acceptance/furnace/` and adds `-javaagent:agent.jar=sensitivity:srv-b173-furnace-tick`,
`-Xbootclasspath/a:hooks.jar` and `-Dsensitivity.mapped` to the second run's JVM only. No product
code reads a switch: a run without these JVM options can't apply the defect.

```text
java -Xmx1g tools/harness/Gate.java
java -Xmx1g testkit/acceptance/PlaytestAcceptance.java
```

It needs the official JARs and the `controlled-client-tick` smoke output, and starts one game JVM
at a time. The outputs are written to `.worldline/acceptance/control.txt` and `defect.txt`. The
same runner also runs `testkit/acceptance/ruby/RubyBlockSpec.java` with the `examplemod` probe
(see [probe mods](probe-mods.md#examplemod)) and writes `ruby.txt`.
