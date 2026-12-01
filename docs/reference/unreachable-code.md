---
title: Provably unreachable code ledger and reachable coverage
description: Mechanically verified unreachable classes, methods, and branches across official Minecraft Beta 1.7.3 and 1.2.5 JARs, with raw versus reachable coverage per domain.
status: stable
since: 2.0
---

# Provably unreachable code ledger and reachable coverage

Raw JaCoCo coverage percentages count classes, methods, and branches that cannot execute in
the official JAR under any input: unused classes shipped in the archive, client-only helpers
retained inside the dedicated server JAR, base-class methods shadowed by every instantiable
subclass, and guards against fields or factory arguments that are constant across the entire
JAR.

Worldline records those provably dead sites in `tools/harness/subsystems/unreachable.tsv` across
all four official archives (`b1.7.3` server, `b1.7.3` client, `1.2.5` server, `1.2.5` client).
`tools/harness/subsystems/UnreachableLedgerCheck.java` runs on every `java tools/harness/Gate.java`
invocation, validates the ledger's schema, uniqueness, and sort order unconditionally, and—when
`local/artifacts/` JARs are present—mechanically re-proves every single row directly from
official bytecode without trusting RetroMCP source or mappings.

## Strict honesty rule

"Hard to reach" code is **never** entered into `unreachable.tsv`:

- Rare RNG paths, multiplayer-only code in client JARs, unscripted gameplay interactions,
  and error handlers triggered by I/O or malformed packets are left out.
- Fields that are never set to `true` during gameplay but **are** writable via NBT deserialization
  are left out. For example, `EntityEgg.inGround`, `EntitySnowball.inGroundSnowball`,
  `EntityFireball.inGround`, and `EntityThrowable.inGround` are written from `nbt.getByte("inGround")`
  in `readEntityFromNBT`, so they are reachable from a crafted save and are excluded.
- `RenderEntity` in `b1.7.3` client is instantiated inside `RenderManager.<init>` and is excluded.
- `Block.getBlockTextureFromSide(int)` in `b1.7.3` server is called by `ItemBlock.<init>` (only
  `getBlockTextureFromSideAndMetadata(int, int)` has zero callers); `Block.getRenderType()` in
  `1.2.5` server is called internally by `Block` (only `setBlockBoundsForItemRender()` has zero
  callers).
- Third-party audio libraries bundled in client JARs (`paulscode/`, `com/jcraft/`) are loaded
  reflectively via `SoundSystemConfig` and are excluded from static dead-code claims.
- Floating-point nonlinear inequalities such as Beta 1.7.3 `BiomeGenBase` `Ice Desert`
  (mathematically unreachable over the `64x64` lookup table, documented in `TERRAIN_ORACLE.md`)
  require float interval reasoning outside the discrete bytecode proof rules below and are not
  claimed in `unreachable.tsv`.

## Mechanical proof rules

`UnreachableAnalyzer` and `UnreachableProofs` prove each row purely from official `.class` files:

1. **Rapid Type Analysis (RTA) reachability (`dead-class:rta-unreachable`, `dead-method:rta-zero-callers`):**
   - Entry points are every `public static void main(String[])`, every `Applet` subclass entry
     point and constructor, and every `public static` factory/hook reachable from them.
   - Reflective instantiation is handled soundly by detecting `Class.newInstance()` (marks
     matching 0-arg constructors live), `Class.getConstructor(new Class[N])` (marks matching
     arity-`N` constructors live), and constant `Class.forName(...)` strings. This keeps every
     reflectively constructed `Entity`, `TileEntity`, `Packet`, `WorldSavedData`, and `CodecMus`
     class live while proving `ComponentStrongholdRightTurn` (4-arg constructor only, never
     instantiated) unreachable.
   - External/JDK overrides (`java.*`, `javax.*`, `org.lwjgl.*`) are resolved via JVM reflection
     so methods invoked through JDK callbacks (e.g., `Runnable.run`, `Comparable.compareTo`,
     `Canvas.paint`, `Object.equals`/`hashCode`/`toString`) stay live whenever their declaring
     class is instantiated.
   - Compiler-generated `Enum.values()` and `Enum.valueOf(String)` are excluded to match JaCoCo's
     method counters.
2. **Overridden-away base methods (`dead-method:overridden-away`):**
   - A non-abstract instance method on a base class with zero direct instantiation of that base
     class, zero `invokespecial` (`super`) calls targeting it, and an overriding method in every
     reachable concrete subclass cannot execute.
3. **Bounded constant factory arguments (`dead-class:const-factory-arg`, `dead-branch:const-factory-arg`):**
   - For a static factory method taking a single `int` parameter, if every live call site passes
     constants (or values propagated unconditionally from a small constant set through live callers),
     any branch or switch case testing a value outside that set—and any class allocated only inside
     such a branch—is provably unreachable. In `b1.7.3` server, `WorldProvider.func_4091_a(int)`
     (`os#a(I)Los;`) only receives `{-1, 0}`, proving the `dimension == 1` guard and
     `WorldProviderSky` (`aj`)—and transitively `ChunkProviderSky` (`gb`)—dead in the dedicated
     server JAR while keeping them live in the client JAR (where `WorldClient` passes a network
     dimension).
4. **Constant fields and live-CFG branch pruning (`dead-branch:const-field-zero`, `dead-branch:const-field-init`):**
   - Field reads and writes are resolved up the full superclass chain.
   - `const-field-zero`: a boolean/integer/reference field that has zero live `PUTSTATIC`/`PUTFIELD`
     instructions anywhere in the JAR always holds its JVM default `0` / `false` / `null`.
   - `const-field-init`: a field initialized unconditionally to a single constant `C` before any
     branch in `<clinit>` (for static fields) or every live `<init>` (for instance fields) with
     no other live writes always holds `C`.
   - CFG analysis iterates to a fixed point, pruning dead branch edges so downstream field writes
     inside dead branches (for example `Tessellator.useVBO`, written only inside `if (tryVBO)`
     where `tryVBO` is unconditionally `false`) are eliminated before re-checking constant fields.
5. **Constant `Random.nextInt(1)` (`dead-branch:const-nextint1`):**
   - `java/util/Random.nextInt(1)` always returns `0`, so guards comparing its result against `0`
     (such as `ChunkProviderHell.populate` `rand.nextInt(1) == 0` loops) have one impossible edge.
6. **Dead `instanceof` (`dead-branch:dead-instanceof`):**
   - An `instanceof T` check where no live instantiated class is a subtype of `T` always yields `0`.

`UnreachableLedgerCheck` fails closed if any row in `unreachable.tsv` cannot be re-proved against
the official JAR bytecode, if any row's dead method/branch counts disagree with the bytecode, or
if the ledger drifts from the analyzer output.

## Ledger summary (873 rows across 4 official JARs)

### Totals by game and side

| Game | Side | Ledger rows | Dead classes | Dead methods (rows) | Dead branch guards (rows) | Total dead methods | Total dead branches |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `b1.7.3` | `server` | 206 | 5 | 79 | 122 | 106 | 538 |
| `b1.7.3` | `client` | 163 | 6 | 102 | 55 | 127 | 227 |
| `1.2.5` | `server` | 306 | 3 | 98 | 205 | 115 | 343 |
| `1.2.5` | `client` | 198 | 6 | 135 | 57 | 160 | 213 |
| **Total** | **4 JARs** | **873** | **20** | **414** | **439** | **508** | **1,321** |

### Totals by proof category

| Proof category | Rows | Dead methods | Dead branches |
| --- | ---: | ---: | ---: |
| `dead-class:rta-unreachable` | 19 | 89 | 530 |
| `dead-class:const-factory-arg` | 1 | 5 | 2 |
| `dead-method:overridden-away` | 208 | 208 | 30 |
| `dead-method:rta-zero-callers` | 206 | 206 | 188 |
| `dead-branch:const-field-zero` | 378 | 0 | 510 |
| `dead-branch:const-field-init` | 35 | 0 | 35 |
| `dead-branch:dead-instanceof` | 17 | 0 | 17 |
| `dead-branch:const-nextint1` | 8 | 0 | 8 |
| `dead-branch:const-factory-arg` | 1 | 0 | 1 |
| **Total** | **873** | **508** | **1,321** |

### Provably unreachable classes (20 total)

| Game | Side | Obf | Mapped class | Dead M | Dead B | Proof |
| --- | --- | --- | --- | ---: | ---: | --- |
| `b1.7.3` | `server` | `aj` | `WorldProviderSky` | 5 | 2 | `dead-class:const-factory-arg:os#a(I)Los;:never=1` |
| `b1.7.3` | `server` | `en` | `Empty1` | 0 | 0 | `dead-class:rta-unreachable` |
| `b1.7.3` | `server` | `fj` | `Empty2` | 0 | 0 | `dead-class:rta-unreachable` |
| `b1.7.3` | `server` | `gb` | `ChunkProviderSky` | 11 | 144 | `dead-class:rta-unreachable` |
| `b1.7.3` | `server` | `jb` | `ChunkProvider` | 11 | 82 | `dead-class:rta-unreachable` |
| `b1.7.3` | `client` | `ce` | `GuiUnused` | 3 | 0 | `dead-class:rta-unreachable` |
| `b1.7.3` | `client` | `gw` | `Empty1` | 0 | 0 | `dead-class:rta-unreachable` |
| `b1.7.3` | `client` | `ic` | `Empty2` | 0 | 0 | `dead-class:rta-unreachable` |
| `b1.7.3` | `client` | `kw` | `Particle` | 4 | 4 | `dead-class:rta-unreachable` |
| `b1.7.3` | `client` | `kx` | `ChunkProviderLoadOrGenerate` | 13 | 124 | `dead-class:rta-unreachable` |
| `b1.7.3` | `client` | `pj` | `PlayerControllerTest` | 5 | 4 | `dead-class:rta-unreachable` |
| `1.2.5` | `server` | `pw` | `ChunkProvider` | 14 | 64 | `dead-class:rta-unreachable` |
| `1.2.5` | `server` | `qf` | `ComponentStrongholdRightTurn` | 3 | 10 | `dead-class:rta-unreachable` |
| `1.2.5` | `server` | `qo` | `Empty3` | 0 | 0 | `dead-class:rta-unreachable` |
| `1.2.5` | `client` | `afb` | `Empty3` | 0 | 0 | `dead-class:rta-unreachable` |
| `1.2.5` | `client` | `hv` | `Particle` | 4 | 4 | `dead-class:rta-unreachable` |
| `1.2.5` | `client` | `hy` | `ChunkProviderLoadOrGenerate` | 15 | 84 | `dead-class:rta-unreachable` |
| `1.2.5` | `client` | `ku` | `ComponentStrongholdRightTurn` | 3 | 10 | `dead-class:rta-unreachable` |
| `1.2.5` | `client` | `og` | `WorldBlockPositionType` | 0 | 0 | `dead-class:rta-unreachable` |
| `1.2.5` | `client` | `uw` | `GuiErrorScreen` | 3 | 0 | `dead-class:rta-unreachable` |

## Raw versus reachable coverage by domain

Reachable denominators subtract only the provably unreachable methods/branches in `unreachable.tsv`
from each domain's committed JaCoCo denominator. Cross-checking against both committed per-class
TSVs (`evidence/minecraft-b1.7.3-server/coverage.tsv` and `evidence/minecraft-1.2.5-server/coverage.tsv`)
produces **0 conflicts** (no covered method or branch in any class is ever marked unreachable).

### Cross-domain summary

| Game | Domain (committed source) | Raw branches | Dead B | Reachable branches | Delta | Raw methods | Dead M | Reachable methods | Delta |
| --- | --- | --- | ---: | --- | ---: | --- | ---: | --- | ---: |
| `b1.7.3` | `server-simulation` (all server, `coverage.tsv`) | `9,517 / 12,653` (75.2%) | 538 | `9,517 / 12,115` (78.6%) | +3.4pp | `2,553 / 3,288` (77.6%) | 106 | `2,553 / 3,182` (80.2%) | +2.6pp |
| `b1.7.3` | `server-simulation` (simulation subset, `coverage.tsv`) | `7,172 / 8,879` (80.8%) | 260 | `7,172 / 8,619` (83.2%) | +2.4pp | `1,573 / 1,833` (85.8%) | 52 | `1,573 / 1,781` (88.3%) | +2.5pp |
| `b1.7.3` | `worldgen` (42 classes, `TERRAIN_ORACLE.md`) | `1,394 / 1,614` (86.4%) | 147 | `1,394 / 1,467` (95.0%) | +8.6pp | n/a | 14 | n/a | n/a |
| `b1.7.3` | `rendering` (143 classes, `RENDER_ORACLE.md`) | `2,438 / 4,150` (58.7%) | 63 | `2,438 / 4,087` (59.7%) | +1.0pp | n/a | 18 | n/a | n/a |
| `b1.7.3` | `client-simulation` (`logic` 406 cls, `CLIENT_LOCKSTEP.md`) | `9,146 / 14,138` (64.7%) | 158 | `9,146 / 13,980` (65.4%) | +0.7pp | `2,364 / 3,370` (70.1%) | 59 | `2,364 / 3,311` (71.4%) | +1.3pp |
| `b1.7.3` | `client-simulation` (all 717 cls, `CLIENT_LOCKSTEP.md`) | `10,846 / 21,493` (50.5%) | 227 | `10,846 / 21,266` (51.0%) | +0.5pp | `2,729 / 5,518` (49.5%) | 127 | `2,729 / 5,391` (50.6%) | +1.1pp |
| `1.2.5` | `server-simulation` (all server, `coverage.tsv`) | `12,320 / 21,043` (58.5%) | 343 | `12,320 / 20,700` (59.5%) | +1.0pp | `3,975 / 5,639` (70.5%) | 115 | `3,975 / 5,524` (72.0%) | +1.5pp |
| `1.2.5` | `server-simulation` (simulation subset, `coverage.tsv`) | `9,597 / 15,313` (62.7%) | 227 | `9,597 / 15,086` (63.6%) | +0.9pp | `2,665 / 3,478` (76.6%) | 68 | `2,665 / 3,410` (78.2%) | +1.6pp |
| `1.2.5` | `worldgen` (153 classes, `TERRAIN_ORACLE.md`) | `3,753 / 4,173` (89.9%) | 15 | `3,753 / 4,158` (90.3%) | +0.4pp | n/a | 13 | n/a | n/a |
| `1.2.5` | `saves` (34 classes, `SAVES_ORACLE.md`) | `282 / 562` (50.2%) | 0 | `282 / 562` (50.2%) | +0.0pp | n/a | 9 | n/a | n/a |

Domains without committed JaCoCo totals (`b1.7.3` saves, `1.2.5` client-simulation/rendering,
`protocol`, and `wire`) have no raw denominator committed yet; their dead methods and branches are
already indexed in `unreachable.tsv` for future coverage runs.

### Beta 1.7.3 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | --- |
| `block` | `604 / 726` (83.2%) | 24 | `604 / 702` (86.0%) | `2,181 / 2,929` (74.5%) | 169 | `2,181 / 2,760` (79.0%) |
| `chunk` | `199 / 242` (82.2%) | 4 | `199 / 238` (83.6%) | `1,661 / 1,798` (92.4%) | 5 | `1,661 / 1,793` (92.6%) |
| `entity` | `548 / 627` (87.4%) | 18 | `548 / 609` (90.0%) | `2,158 / 2,714` (79.5%) | 83 | `2,158 / 2,631` (82.0%) |
| `spawner` | `7 / 8` (87.5%) | 1 | `7 / 7` (100.0%) | `90 / 114` (78.9%) | 0 | `90 / 114` (78.9%) |
| `world` | `215 / 230` (93.5%) | 5 | `215 / 225` (95.6%) | `1,082 / 1,324` (81.7%) | 3 | `1,082 / 1,321` (81.9%) |
| **SIMULATION** | **`1,573 / 1,833` (85.8%)** | **52** | **`1,573 / 1,781` (88.3%)** | **`7,172 / 8,879` (80.8%)** | **260** | **`7,172 / 8,619` (83.2%)** |
| `items` | `380 / 423` (89.8%) | 3 | `380 / 420` (90.5%) | `1,010 / 1,466` (68.9%) | 16 | `1,010 / 1,450` (69.7%) |
| `other` | `117 / 134` (87.3%) | 4 | `117 / 130` (90.0%) | `473 / 586` (80.7%) | 0 | `473 / 586` (80.7%) |
| `server` | `99 / 114` (86.8%) | 0 | `99 / 114` (86.8%) | `506 / 614` (82.4%) | 0 | `506 / 614` (82.4%) |
| `excluded` | `384 / 784` (49.0%) | 47 | `384 / 737` (52.1%) | `356 / 1,108` (32.1%) | 262 | `356 / 846` (42.1%) |
| **ALL** | **`2,553 / 3,288` (77.6%)** | **106** | **`2,553 / 3,182` (80.2%)** | **`9,517 / 12,653` (75.2%)** | **538** | **`9,517 / 12,115` (78.6%)** |

### Minecraft 1.2.5 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | --- |
| `block` | `681 / 971` (70.1%) | 16 | `681 / 955` (71.3%) | `1,846 / 3,988` (46.3%) | 70 | `1,846 / 3,918` (47.1%) |
| `chunk` | `630 / 752` (83.8%) | 14 | `630 / 738` (85.4%) | `3,666 / 4,689` (78.2%) | 21 | `3,666 / 4,668` (78.5%) |
| `entity` | `1,054 / 1,408` (74.9%) | 31 | `1,054 / 1,377` (76.5%) | `2,822 / 4,830` (58.4%) | 124 | `2,822 / 4,706` (60.0%) |
| `spawner` | `7 / 8` (87.5%) | 1 | `7 / 7` (100.0%) | `100 / 110` (90.9%) | 0 | `100 / 110` (90.9%) |
| `world` | `293 / 339` (86.4%) | 6 | `293 / 333` (88.0%) | `1,163 / 1,696` (68.6%) | 12 | `1,163 / 1,684` (69.1%) |
| **SIMULATION** | **`2,665 / 3,478` (76.6%)** | **68** | **`2,665 / 3,410` (78.2%)** | **`9,597 / 15,313` (62.7%)** | **227** | **`9,597 / 15,086` (63.6%)** |
| `items` | `435 / 622` (69.9%) | 6 | `435 / 616` (70.6%) | `995 / 2,396` (41.5%) | 35 | `995 / 2,361` (42.1%) |
| `other` | `280 / 375` (74.7%) | 9 | `280 / 366` (76.5%) | `632 / 1,114` (56.7%) | 0 | `632 / 1,114` (56.7%) |
| `server` | `107 / 126` (84.9%) | 0 | `107 / 126` (84.9%) | `600 / 778` (77.1%) | 0 | `600 / 778` (77.1%) |
| `excluded` | `488 / 1,038` (47.0%) | 32 | `488 / 1,006` (48.5%) | `496 / 1,442` (34.4%) | 81 | `496 / 1,361` (36.4%) |
| **ALL** | **`3,975 / 5,639` (70.5%)** | **115** | **`3,975 / 5,524` (72.0%)** | **`12,320 / 21,043` (58.5%)** | **343** | **`12,320 / 20,700` (59.5%)** |

### Beta 1.7.3 `rendering` per-category breakdown (`RENDER_ORACLE.md`)

| Category | Classes | Raw branches | Dead B | Reachable branches | Dead M |
| --- | ---: | --- | ---: | --- | ---: |
| `core-render` | 25 | `1,477 / 2,300` (64.2%) | 52 | `1,477 / 2,248` (65.7%) | 7 |
| `entity-render` | 27 | `227 / 342` (66.4%) | 0 | `227 / 342` (66.4%) | 0 |
| `tile-render` | 5 | `37 / 52` (71.2%) | 0 | `37 / 52` (71.2%) | 0 |
| `models` | 23 | `82 / 110` (74.5%) | 5 | `82 / 105` (78.1%) | 3 |
| `textures` | 13 | `203 / 236` (86.0%) | 0 | `203 / 236` (86.0%) | 3 |
| `gui-screens` | 30 | `128 / 520` (24.6%) | 0 | `128 / 520` (24.6%) | 4 |
| `hud-widgets` | 16 | `176 / 464` (37.9%) | 6 | `176 / 458` (38.4%) | 0 |
| `settings` | 4 | `108 / 126` (85.7%) | 0 | `108 / 126` (85.7%) | 1 |
| **TOTAL** | **143** | **`2,438 / 4,150` (58.7%)** | **63** | **`2,438 / 4,087` (59.7%)** | **18** |

### Beta 1.7.3 `client-simulation` per-category breakdown (`CLIENT_LOCKSTEP.md`)

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | 406 | `2,364 / 3,370` (70.1%) | 59 | `2,364 / 3,311` (71.4%) | `9,146 / 14,138` (64.7%) | 158 | `9,146 / 13,980` (65.4%) |
| `render` | 104 | `319 / 509` (62.7%) | 14 | `319 / 495` (64.4%) | `1,613 / 2,896` (55.7%) | 53 | `1,613 / 2,843` (56.7%) |
| `gl` | 17 | `13 / 79` (16.5%) | 5 | `13 / 74` (17.6%) | `3 / 188` (1.6%) | 6 | `3 / 182` (1.6%) |
| `sound` | 71 | `1 / 783` (0.1%) | 0 | `1 / 783` (0.1%) | `0 / 3,281` (0.0%) | 0 | `0 / 3,281` (0.0%) |
| `network` | 75 | `0 / 518` (0.0%) | 44 | `0 / 474` (0.0%) | `0 / 550` (0.0%) | 6 | `0 / 544` (0.0%) |
| `library` | 44 | `32 / 259` (12.4%) | 5 | `32 / 254` (12.6%) | `84 / 440` (19.1%) | 4 | `84 / 436` (19.3%) |
| **TOTAL** | **717** | **`2,729 / 5,518` (49.5%)** | **127** | **`2,729 / 5,391` (50.6%)** | **`10,846 / 21,493` (50.5%)** | **227** | **`10,846 / 21,266` (51.0%)** |

Over the full JaCoCo `report.xml` (`417` `logic` classes), `logic` branch coverage moves from
`9,225 / 14,220` (64.9%) to `9,225 / 14,062` (65.6%, `+0.7pp`).

### Worldgen (`b1.7.3` & `1.2.5`, `TERRAIN_ORACLE.md`) and `1.2.5` saves (`SAVES_ORACLE.md`)

- **Beta 1.7.3 `worldgen` (42 classes):** `147` dead branches (`ChunkProviderSky` 144,
  `ChunkProviderHell` 2 via `nextInt(1)`, `WorldGenBigTree` 1 via constant `scaleWidth`/`trunkSize`)
  and `14` dead methods (`ChunkProviderSky` 11, `MapGenBase` 1, `NoiseGenerator2#<init>()` 1,
  `NoiseGeneratorPerlin#<init>()` 1) move branch coverage from **`1,394 / 1,614` (86.4%)** raw to
  **`1,394 / 1,467` (95.0%, +8.6pp)** reachable.
- **Minecraft 1.2.5 `worldgen` (153 classes):** `15` dead branches (`ComponentStrongholdRightTurn`
  10, `ChunkProviderHell` 2, `BiomeDecorator` 1, `ComponentVillageWell` 1, `WorldGenBigTree` 1)
  and `13` dead methods move branch coverage from **`3,753 / 4,173` (89.9%)** raw to
  **`3,753 / 4,158` (90.3%, +0.4pp)** reachable:
  - Chunk providers & `WorldType` (5 cls): `290 / 336` (86.3%) -> `290 / 334` (86.8%)
  - `GenLayer` biome pipeline & `IntCache` (17 cls): `367 / 380` (96.6%) -> `367 / 380` (96.6%) (`-1` dead method)
  - Biome definitions & decorators (21 cls): `132 / 178` (74.2%) -> `132 / 177` (74.6%)
  - Noise, caves & ravines (12 cls): `407 / 454` (89.6%) -> `407 / 454` (89.6%) (`-2` dead methods)
  - Structures (68 cls): `1,333 / 1,521` (87.6%) -> `1,333 / 1,510` (88.3%) (`-10` dead methods)
  - `WorldGenerator` features (30 cls): `1,224 / 1,304` (93.9%) -> `1,224 / 1,303` (93.9%)
- **Minecraft 1.2.5 `saves` (34 classes):** `0` provably unreachable branches (`282 / 562`, 50.2%
  unchanged) and `9` provably unreachable methods (`ChunkLoader#<init>()`,
  `CompressedStreamTools#<init>()`, `RegionFileCache#<init>()`, 3 overridden-away `SaveFormatOld`
  methods, 2 overridden-away `SaveHandler` methods, and unused `WorldInfo(WorldInfo)`).

## Regeneration and verification

```bash
# Re-verify schema and bytecode proofs against all present official JARs (runs inside Gate.java)
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck

# Require all four official JARs to be present
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck --strict

# Regenerate tools/harness/subsystems/unreachable.tsv from local/artifacts/ + mappings.tiny
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck --generate
```
