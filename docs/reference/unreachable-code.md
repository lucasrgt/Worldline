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
  (mathematically unreachable over the `64x64` lookup table, documented in [worldgen](worldgen.md))
  require float interval reasoning outside the discrete bytecode proof rules below and are not
  claimed in `unreachable.tsv`.
- Buffers shared across callers with different requested sizes are left out. For example,
  `NoiseGeneratorOctaves2.func_4100_a` L26 (`mq#a@27`) in `b1.7.3` receives `WorldChunkManager`'s
  shared `temperature`/`humidity`/`field_4257_c` arrays, which are allocated at `1x1` on
  `getBiomeGenAt` and `16x16` on `provideChunk` — genuinely resizable on a reloaded save.
- Branches behind the Beta 1.7.3 `±32,000,000` lighting-drain deadlock (`World.func_6156_d()` /
  `MetadataChunkBlock.func_4107_a()` period-1 fixed-point loop) are a native vanilla fidelity fact,
  not statically dead bytecode, and are excluded from `unreachable.tsv`.

## Mechanical proof rules

`UnreachableAnalyzer`, `UnreachableProofs`, `UnreachableBounds`, `UnreachableLoopBounds`,
`UnreachableDoubleBounds`, `UnreachableDoubleFieldProofs`, `UnreachableMathProofs`,
`UnreachableCallRangeProofs`, `UnreachableFreshInstanceProofs`, `UnreachableBufferProofs`,
`UnreachablePlaceProofs`, `UnreachableStaticIds`, `UnreachableByteArrayProofs`,
`UnreachableFieldRangeProofs`, `UnreachableEscapeProofs`, `UnreachableEscapeStepper`,
`UnreachableArgTypeProofs`, `UnreachableArgTypeStepper`, and `UnreachableBitmaskProofs` prove each
row purely from official `.class` files:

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
3. **Bounded constant factory and call arguments (`dead-class:const-factory-arg`, `dead-branch:const-factory-arg`, `dead-branch:const-call-arg`):**
   - For a static factory method taking a single `int` parameter, if every live call site passes
     constants (or values propagated unconditionally from a small constant set through live callers),
     any branch or switch case testing a value outside that set—and any class allocated only inside
     such a branch—is provably unreachable. In `b1.7.3` server, `WorldProvider.func_4091_a(int)`
     (`os#a(I)Los;`) only receives `{-1, 0}`, proving the `dimension == 1` guard and
     `WorldProviderSky` (`aj`)—and transitively `ChunkProviderSky` (`gb`)—dead in the dedicated
     server JAR while keeping them live in the client JAR (where `WorldClient` passes a network
     dimension).
   - For a method with a `double` parameter where every live call site in the JAR passes the same
     constant `C` (and no subclass overrides or super-calls violate it), any comparison of that
     parameter against a constant whose outcome is fixed for `C` (e.g., `WorldGenBigTree.func_420_a`
     always called with `arg0 = 1.0D`, tested against `<= 0.5D`) is provably constant.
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
5. **Constant `Random.nextInt(K)` ranges (`dead-branch:const-nextint1`, `dead-branch:const-nextint-range`):**
   - `java/util/Random.nextInt(1)` always returns `0`, so guards comparing its result against `0`
     (such as `ChunkProviderHell.populate` `rand.nextInt(1) == 0` loops) have one impossible edge.
   - For `Random.nextInt(K)` with `2 <= K <= 64`, intraprocedural CFG finite-set dataflow tracks
     the exact remaining subset of `[0, K - 1]` along `if_icmpeq`/`if_icmpne`/`ifeq`/`ifne` chains;
     when the last guard tests the sole remaining value (e.g., `WorldGenDungeons.pickMobSpawner`,
     `BlockVine.updateTick`, `EntityPigZombie.dropRareDrop`), its false edge is provably impossible.
6. **Overflow-safe integer loop ranges (`dead-branch:int-range`):**
   - Intraprocedural dominance and interval checks prove loop counters bounded in exact 32-bit
     arithmetic without relying on world state: non-negative upward counting loops (`0..bound-1`)
     converted to `double` and compared against a constant `<= 0.0` (`ChunkProviderHell`); downward
     loops over clamped intervals `[lo, hi]` with `lo >= 1, hi <= 120` tested against `>= 0` and
     `< 128` (`MapGenCaves`, `MapGenCavesHell`, `MapGenRavine`); upward loops guarded on entry by
     `base >= 1 && base + k + 1 <= maxY` tested for `>= 0` inside the loop (`WorldGenTrees`,
     `WorldGenForest`, `WorldGenTaiga1`, `WorldGenTaiga2`, `WorldGenHugeTrees`, `WorldGenSwamp`);
     and downward loops over `[base - 1, base + 3]` tested for `!= base + 4` (`WorldGenDungeons`).
7. **Exact IEEE-754 double bounds (`dead-branch:double-bound`):**
   - `square-upper`: `C - E * E` is `<= C` for all finite `E`, so `if (v > C)` cannot be taken
     (`WorldChunkManager.getTemperatures` and `loadBlockGeneratorData` with `C = 1.0D`).
   - `nonneg-affine`: a local forced `>= 0.0` via `if (v < 0) v = -v * k` (`k > 0`), transformed
     by `v = v * a - b` (`a > 0, b > 0`), and optionally divided by a positive power of two when
     negative is bounded below by `-b / pow2`, making `if (v < lo)` impossible whenever
     `-b / pow2 >= lo` (`ChunkProviderGenerate` with `a = 3, b = 2, pow2 = 2, lo = -1.0D`).
   - `nonneg-floor`, `pow2-add>=1`, and `frac-mul<0.618`: interprocedural double-field tracking
     proves `z + zCoord >= 0.0` so `(int)(z + zCoord) <= z + zCoord` (`NoiseGeneratorPerlin`
     L50), `(int)(C + Math.pow(finite, 2.0)) >= (int)C` (`WorldGenBigTree` L29), and
     `(int)(e * f) < e` for `0 < f < 1` and bounded `e >= 1` (`WorldGenBigTree` L24).
8. **Dead `instanceof` (`dead-branch:dead-instanceof`):**
   - An `instanceof T` check where no live instantiated class is a subtype of `T` always yields `0`.
9. **Whole-JAR interprocedural call-argument, lifecycle, placement, buffer, and `byte[]` proofs:**
   - `call-arg-range`: when every live caller passes a loop index strictly bounded by `[0, this.f)`
     or `(0, this.f)` for a bounded positive int field `this.f`, guards outside that range
     (`WorldGenBigTree` L138 and L150) are provably one-sided.
   - `fresh-single-use-zero`: when every live instantiation of a class is non-escaping and invokes
     a method at most once without mutating a 0-initialized field beforehand, a `field != 0` guard
     at method entry (`WorldGenBigTree#generate` L334 in `b1.7.3`; automatically skipped in `1.2.5`
     where `BiomeGenBase` caches instances) is provably false.
   - `const-size-buffer`: when every live caller across the entire JAR (and subclass overrides)
     passes either `null` or an array field only ever allocated by that same method with a single
     constant `width * height`, the `buf.length < width * height` branch is provably false
     (`WorldChunkManager` L37/L69 and `WorldChunkManagerHell` L30/L39 in `b1.7.3` server;
     automatically skipped on `b1.7.3` client `loadBlockGeneratorData` where `EntityRenderer`
     passes variable dimensions, and on `NoiseGeneratorOctaves2` L26 where shared arrays mix `1x1`
     and `16x16`).
   - `implied-can-place`: when a caller checks `isAirBlock(x, y, z)` and
     `getBlockId(x, y - 1, z) == B.id` (for a static opaque block `B`) immediately before calling
     `target.canPlaceBlockAt(world, x, y, z)`, and `target.canPlaceBlockAt` checks only
     `(id == 0 || material.isGroundCover()) && isBlockOpaqueCube(x, y - 1, z)`, the check is
     provably true (`WorldGenPumpkin` L11).
   - `byte-array-value-set`: for a freshly allocated `byte[]` passed straight-line from a provider
     method into a carver without escaping to fields or unknown methods, tracking the exact closed
     set of byte IDs written into the array proves comparisons against absent block IDs dead
     (`MapGenCaves` L104 `waterMoving`, `MapGenCavesHell` L104 `lavaMoving` and L128 `dirt`/`grass`
     in `b1.7.3`).
10. **Bounded field ranges, non-escaping dead methods, whole-JAR disjoint `instanceof`, and bitmask elimination (`int-field-range`, `const-ref-field`, `rta-zero-callers`, `arg-type`, `bitmask-range`, `bitmask-switch`):**
    - `const-field-zero` / `const-field-init` extensions: coinductive fixed-point elimination over
      fields initialized exclusively to `0`/`false`/`null` (including constructors that execute
      primitive-argument `invokestatic` helpers before `this` escapes, proving `Entity.field_9077_F`
      always `false` and its 21 `Entity.moveEntity` branches dead).
    - `int-field-range` & `const-ref-field` (`UnreachableFieldRangeProofs`): tracks the exact closed
      integer interval `[lo, hi]` or static-reference set written to a field across every live site
      in the JAR (e.g., `World.difficultySetting in [0, 1]` in `b1.7.3` server, proving
      `difficultySetting >= 2` / `== 3` guards dead in `EntityLightningBolt`, `EntityPlayer`,
      `BlockDoor`, and `EntityZombie`).
    - `int-range` clamped intervals & `const-call-arg` integer parameters (`UnreachableMathProofs`):
      tracks explicit `if (x < lo) x = lo; if (x > hi) x = hi;` clamps and integer parameters whose
      call sites pass a single constant across the entire JAR.
    - Non-escaping dead methods (`UnreachableEscapeProofs` / `UnreachableEscapeStepper`): proves
      `Object.equals` overrides and narrow single-interface helpers dead when no live instance of
      the declaring class ever escapes into a JDK collection or external polymorphic call site that
      invokes them (`PlayerHashEntry.equals`, `MCHashEntry.equals`, `ChunkCoordinates.equals`).
    - Whole-JAR disjoint `instanceof` (`UnreachableArgTypeProofs` / `UnreachableArgTypeStepper`):
      fail-closed 2-state (`SAFE`/`MAY`) interprocedural dataflow proving that an argument slot can
      never hold an instance of type `C` across every live call site in the JAR (e.g., `EntityArrow`
      passes `this.owner`, never `this`, into `attackEntityFrom`, proving `var1 instanceof EntityArrow`
      guards dead in `EntityPlayerMP`, `EntityPlayer`, and `EntityWolf`).
    - Bitmask finite-set and exhaustive `tableswitch` elimination (`UnreachableBitmaskProofs`):
      tracks `x & M` (`M in {1, 3, 7, 15, 31, 63}`) through equality/inequality chains and
      exhaustive `0..M` `tableswitch` instructions (`bitmask-range`, `bitmask-switch`), proving
      impossible fallthroughs and dead switch defaults (`BlockPistonBase`, `BlockRedstoneRepeater`).

`UnreachableLedgerCheck` fails closed if any row in `unreachable.tsv` cannot be re-proved against
the official JAR bytecode, if any row's dead method/branch counts disagree with the bytecode, or
if the ledger drifts from the analyzer output.

## Ledger summary (1,233 rows across 4 official JARs)

### Totals by game and side

| Game | Side | Ledger rows | Dead classes | Dead methods (rows) | Dead branch guards (rows) | Total dead methods | Total dead branches |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: |
| `b1.7.3` | `server` | 307 | 5 | 92 | 210 | 119 | 728 |
| `b1.7.3` | `client` | 219 | 6 | 107 | 106 | 132 | 314 |
| `1.2.5` | `server` | 452 | 3 | 108 | 341 | 125 | 577 |
| `1.2.5` | `client` | 255 | 6 | 145 | 104 | 170 | 306 |
| **Total** | **4 JARs** | **1,233** | **20** | **452** | **761** | **546** | **1,925** |

### Totals by proof category

| Proof category | Rows | Dead methods | Dead branches |
| --- | ---: | ---: | ---: |
| `dead-branch:const-field-zero` | 389 | 0 | 549 |
| `dead-method:rta-zero-callers` | 244 | 244 | 294 |
| `dead-method:overridden-away` | 208 | 208 | 30 |
| `dead-branch:const-call-arg` | 133 | 0 | 187 |
| `dead-branch:const-field-init` | 63 | 0 | 119 |
| `dead-branch:int-range` | 56 | 0 | 72 |
| `dead-class:rta-unreachable` | 19 | 89 | 530 |
| `dead-branch:double-bound` | 18 | 0 | 18 |
| `dead-branch:dead-instanceof` | 17 | 0 | 17 |
| `dead-branch:call-arg-range` | 12 | 0 | 12 |
| `dead-branch:const-ref-field` | 12 | 0 | 12 |
| `dead-branch:arg-type` | 9 | 0 | 19 |
| `dead-branch:bitmask-range` | 9 | 0 | 9 |
| `dead-branch:byte-array-value-set` | 8 | 0 | 8 |
| `dead-branch:const-nextint-range` | 8 | 0 | 8 |
| `dead-branch:const-nextint1` | 8 | 0 | 8 |
| `dead-branch:bitmask-switch` | 6 | 0 | 6 |
| `dead-branch:const-size-buffer` | 6 | 0 | 6 |
| `dead-branch:fresh-single-use-zero` | 2 | 0 | 2 |
| `dead-branch:implied-can-place` | 2 | 0 | 2 |
| `dead-branch:int-field-range` | 2 | 0 | 14 |
| `dead-branch:const-factory-arg` | 1 | 0 | 1 |
| `dead-class:const-factory-arg` | 1 | 5 | 2 |
| **Total** | **1,233** | **546** | **1,925** |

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
| `b1.7.3` | `server-simulation` (all server, `coverage.tsv`) | `10,059 / 12,653` (79.5%) | 728 | `10,059 / 11,925` (84.4%) | +4.9pp | `2,665 / 3,288` (81.1%) | 119 | `2,665 / 3,169` (84.1%) | +3.0pp |
| `b1.7.3` | `server-simulation` (simulation subset, `coverage.tsv`) | `7,673 / 8,879` (86.4%) | 436 | `7,673 / 8,443` (90.9%) | +4.5pp | `1,639 / 1,833` (89.4%) | 60 | `1,639 / 1,773` (92.4%) | +3.0pp |
| `b1.7.3` | `worldgen` (42 classes, standalone, [worldgen](worldgen.md)) | `1,400 / 1,614` (86.7%) | 182 | `1,400 / 1,432` (97.8%) | +11.1pp | n/a | 14 | n/a | n/a |
| `b1.7.3` | `worldgen` (42 classes, union w/ server-sim, [worldgen](worldgen.md)) | `1,407 / 1,614` (87.2%) | 182 | `1,407 / 1,432` (98.3%) | +11.1pp | n/a | 14 | n/a | n/a |
| `b1.7.3` | `rendering` (143 classes, [rendering](rendering.md)) | `2,438 / 4,150` (58.7%) | 63 | `2,438 / 4,087` (59.7%) | +1.0pp | n/a | 18 | n/a | n/a |
| `b1.7.3` | `client-simulation` (`logic` 406 cls, [client simulation](client-simulation.md)) | `9,146 / 14,138` (64.7%) | 191 | `9,146 / 13,947` (65.6%) | +0.9pp | `2,364 / 3,370` (70.1%) | 59 | `2,364 / 3,311` (71.4%) | +1.3pp |
| `b1.7.3` | `client-simulation` (all 717 cls, [client simulation](client-simulation.md)) | `10,846 / 21,493` (50.5%) | 260 | `10,846 / 21,233` (51.1%) | +0.6pp | `2,729 / 5,518` (49.5%) | 127 | `2,729 / 5,391` (50.6%) | +1.1pp |
| `1.2.5` | `server-simulation` (all server, `coverage.tsv`) | `12,365 / 21,043` (58.8%) | 577 | `12,365 / 20,466` (60.4%) | +1.6pp | `3,985 / 5,639` (70.7%) | 125 | `3,985 / 5,514` (72.3%) | +1.6pp |
| `1.2.5` | `server-simulation` (simulation subset, `coverage.tsv`) | `9,626 / 15,313` (62.9%) | 433 | `9,626 / 14,880` (64.7%) | +1.8pp | `2,678 / 3,478` (77.0%) | 68 | `2,678 / 3,410` (78.5%) | +1.5pp |
| `1.2.5` | `worldgen` (153 classes, [worldgen](worldgen.md)) | `3,753 / 4,173` (89.9%) | 41 | `3,753 / 4,132` (90.8%) | +0.9pp | n/a | 13 | n/a | n/a |
| `1.2.5` | `saves` (34 classes, [saves](saves.md)) | `282 / 562` (50.2%) | 0 | `282 / 562` (50.2%) | +0.0pp | n/a | 9 | n/a | n/a |

Domains without committed JaCoCo totals (`b1.7.3` saves, `1.2.5` client-simulation/rendering,
`protocol`, and `wire`) have no raw denominator committed yet; their dead methods and branches are
already indexed in `unreachable.tsv` for future coverage runs.

### Beta 1.7.3 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | --- |
| `block` | `643 / 726` (88.6%) | 24 | `643 / 702` (91.6%) | `2,503 / 2,929` (85.5%) | 224 | `2,503 / 2,705` (92.5%) |
| `chunk` | `199 / 242` (82.2%) | 4 | `199 / 238` (83.6%) | `1,673 / 1,798` (93.0%) | 40 | `1,673 / 1,758` (95.2%) |
| `entity` | `572 / 627` (91.2%) | 23 | `572 / 604` (94.7%) | `2,280 / 2,714` (84.0%) | 159 | `2,280 / 2,555` (89.2%) |
| `spawner` | `7 / 8` (87.5%) | 1 | `7 / 7` (100.0%) | `91 / 114` (79.8%) | 0 | `91 / 114` (79.8%) |
| `world` | `218 / 230` (94.8%) | 8 | `218 / 222` (98.2%) | `1,126 / 1,324` (85.0%) | 13 | `1,126 / 1,311` (85.9%) |
| **SIMULATION** | **`1,639 / 1,833` (89.4%)** | **60** | **`1,639 / 1,773` (92.4%)** | **`7,673 / 8,879` (86.4%)** | **436** | **`7,673 / 8,443` (90.9%)** |
| `items` | `387 / 423` (91.5%) | 3 | `387 / 420` (92.1%) | `1,013 / 1,466` (69.1%) | 16 | `1,013 / 1,450` (69.9%) |
| `other` | `117 / 134` (87.3%) | 9 | `117 / 125` (93.6%) | `485 / 586` (82.8%) | 14 | `485 / 572` (84.8%) |
| `server` | `99 / 114` (86.8%) | 0 | `99 / 114` (86.8%) | `517 / 614` (84.2%) | 0 | `517 / 614` (84.2%) |
| `excluded` | `423 / 784` (54.0%) | 47 | `423 / 737` (57.4%) | `371 / 1,108` (33.5%) | 262 | `371 / 846` (43.9%) |
| **ALL** | **`2,665 / 3,288` (81.1%)** | **119** | **`2,665 / 3,169` (84.1%)** | **`10,059 / 12,653` (79.5%)** | **728** | **`10,059 / 11,925` (84.4%)** |

### Minecraft 1.2.5 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | --- |
| `block` | `684 / 971` (70.4%) | 16 | `684 / 955` (71.6%) | `1,828 / 3,988` (45.8%) | 208 | `1,828 / 3,780` (48.4%) |
| `chunk` | `629 / 752` (83.6%) | 14 | `629 / 738` (85.2%) | `3,661 / 4,689` (78.1%) | 47 | `3,661 / 4,642` (78.9%) |
| `entity` | `1,061 / 1,408` (75.4%) | 31 | `1,061 / 1,377` (77.1%) | `2,861 / 4,830` (59.2%) | 166 | `2,861 / 4,664` (61.3%) |
| `spawner` | `7 / 8` (87.5%) | 1 | `7 / 7` (100.0%) | `100 / 110` (90.9%) | 0 | `100 / 110` (90.9%) |
| `world` | `297 / 339` (87.6%) | 6 | `297 / 333` (89.2%) | `1,176 / 1,696` (69.3%) | 12 | `1,176 / 1,684` (69.8%) |
| **SIMULATION** | **`2,678 / 3,478` (77.0%)** | **68** | **`2,678 / 3,410` (78.5%)** | **`9,626 / 15,313` (62.9%)** | **433** | **`9,626 / 14,880` (64.7%)** |
| `items` | `432 / 622` (69.5%) | 6 | `432 / 616` (70.1%) | `1,007 / 2,396` (42.0%) | 35 | `1,007 / 2,361` (42.7%) |
| `other` | `280 / 375` (74.7%) | 19 | `280 / 356` (78.7%) | `635 / 1,114` (57.0%) | 28 | `635 / 1,086` (58.5%) |
| `server` | `107 / 126` (84.9%) | 0 | `107 / 126` (84.9%) | `599 / 778` (77.0%) | 0 | `599 / 778` (77.0%) |
| `excluded` | `488 / 1,038` (47.0%) | 32 | `488 / 1,006` (48.5%) | `498 / 1,442` (34.5%) | 81 | `498 / 1,361` (36.6%) |
| **ALL** | **`3,985 / 5,639` (70.7%)** | **125** | **`3,985 / 5,514` (72.3%)** | **`12,365 / 21,043` (58.8%)** | **577** | **`12,365 / 20,466` (60.4%)** |

### Beta 1.7.3 `rendering` per-category breakdown ([rendering](rendering.md))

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

### Beta 1.7.3 `client-simulation` per-category breakdown ([client simulation](client-simulation.md))

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | 406 | `2,364 / 3,370` (70.1%) | 59 | `2,364 / 3,311` (71.4%) | `9,146 / 14,138` (64.7%) | 191 | `9,146 / 13,947` (65.6%) |
| `render` | 104 | `319 / 509` (62.7%) | 14 | `319 / 495` (64.4%) | `1,613 / 2,896` (55.7%) | 53 | `1,613 / 2,843` (56.7%) |
| `gl` | 17 | `13 / 79` (16.5%) | 5 | `13 / 74` (17.6%) | `3 / 188` (1.6%) | 6 | `3 / 182` (1.6%) |
| `sound` | 71 | `1 / 783` (0.1%) | 0 | `1 / 783` (0.1%) | `0 / 3,281` (0.0%) | 0 | `0 / 3,281` (0.0%) |
| `network` | 75 | `0 / 518` (0.0%) | 44 | `0 / 474` (0.0%) | `0 / 550` (0.0%) | 6 | `0 / 544` (0.0%) |
| `library` | 44 | `32 / 259` (12.4%) | 5 | `32 / 254` (12.6%) | `84 / 440` (19.1%) | 4 | `84 / 436` (19.3%) |
| **TOTAL** | **717** | **`2,729 / 5,518` (49.5%)** | **127** | **`2,729 / 5,391` (50.6%)** | **`10,846 / 21,493` (50.5%)** | **260** | **`10,846 / 21,233` (51.1%)** |

Over the full JaCoCo `report.xml` (`417` `logic` classes), `logic` branch coverage moves from
`9,225 / 14,220` (64.9%) to `9,225 / 14,029` (65.8%, `+0.9pp`).

### Minecraft 1.2.5 `client-simulation` per-category breakdown ([client simulation](client-simulation.md))

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | 694 | `4,866 / 5,741` (84.8%) | 85 | `4,866 / 5,656` (86.0%) | `17,459 / 23,886` (73.1%) | 234 | `17,459 / 23,652` (73.8%) |
| `network` | 89 | `463 / 656` (70.6%) | 54 | `463 / 602` (76.9%) | `454 / 843` (53.9%) | 8 | `454 / 835` (54.4%) |
| `render` | 150 | `673 / 743` (90.6%) | 19 | `673 / 724` (93.0%) | `3,002 / 3,905` (76.9%) | 54 | `3,002 / 3,851` (78.0%) |
| `gl` | 21 | `21 / 94` (22.3%) | 7 | `21 / 87` (24.1%) | `11 / 218` (5.0%) | 6 | `11 / 212` (5.2%) |
| `sound` | 80 | `3 / 914` (0.3%) | 0 | `3 / 914` (0.3%) | `0 / 4,174` (0.0%) | 0 | `0 / 4,174` (0.0%) |
| `library` | 42 | `0 / 208` (0.0%) | 5 | `0 / 203` (0.0%) | `0 / 202` (0.0%) | 4 | `0 / 198` (0.0%) |
| **TOTAL** | **1,076** | **`6,026 / 7,356` (81.9%)** | **170** | **`6,026 / 7,186` (83.9%)** | **`20,926 / 33,428` (62.6%)** | **306** | **`20,926 / 33,122` (63.2%)** |

### Worldgen (`b1.7.3` & `1.2.5`, [worldgen](worldgen.md)) and `1.2.5` saves ([saves](saves.md))

- **Beta 1.7.3 `worldgen` (42 classes):** `182` dead branches (`ChunkProviderSky` 144,
  `WorldGenBigTree` 8 via `const-field-init`, `const-call-arg`, `double-bound`, `call-arg-range`,
  and `fresh-single-use-zero`, `ChunkProviderHell` 7 via `nextInt(1)` and `int-range`,
  `MapGenCavesHell` 5 via `int-range` and `byte-array-value-set`, `WorldChunkManager` 4 via
  `double-bound` and `const-size-buffer`, `MapGenCaves` 3 via `int-range` and
  `byte-array-value-set`, `WorldChunkManagerHell` 2 via `const-size-buffer`, `WorldGenDungeons` 2
  via `int-range` and `const-nextint-range`, `ChunkProviderGenerate` 1 via `double-bound`,
  `NoiseGeneratorPerlin` 1 via `double-bound`, `WorldGenPumpkin` 1 via `implied-can-place`, and
  `WorldGenTrees`/`WorldGenForest`/`WorldGenTaiga1`/`WorldGenTaiga2` 1 each via `int-range`) and
  `14` dead methods (`ChunkProviderSky` 11, `MapGenBase` 1, `NoiseGenerator2#<init>()` 1,
  `NoiseGeneratorPerlin#<init>()` 1) move standalone branch coverage from **`1,400 / 1,614`
  (86.7%)** raw to **`1,400 / 1,432` (97.8%, +11.1pp)** reachable, and `terrain ∪ server-simulation`
  union branch coverage from **`1,407 / 1,614` (87.2%)** raw to **`1,407 / 1,432` (98.3%, +11.1pp)**
  reachable.
- **Minecraft 1.2.5 `worldgen` (153 classes):** `41` dead branches (`ComponentStrongholdRightTurn`
  10, `ChunkProviderHell` 7, `WorldGenBigTree` 7, `MapGenCaves` 2, `MapGenCavesHell` 2,
  `MapGenRavine` 2, `WorldGenDungeons` 2, `BiomeDecorator` 1, `ChunkProviderGenerate` 1,
  `ComponentVillageWell` 1, and `WorldGenTrees`/`WorldGenForest`/`WorldGenHugeTrees`/`WorldGenSwamp`
  /`WorldGenTaiga1`/`WorldGenTaiga2` 1 each) and `13` dead methods move branch coverage from
  **`3,753 / 4,173` (89.9%)** raw to **`3,753 / 4,132` (90.8%, +0.9pp)** reachable:
  - Chunk providers & `WorldType` (5 cls): `290 / 336` (86.3%) -> `290 / 328` (88.4%)
  - `GenLayer` biome pipeline & `IntCache` (17 cls): `367 / 380` (96.6%) -> `367 / 380` (96.6%) (`-1` dead method)
  - Biome definitions & decorators (21 cls): `132 / 178` (74.2%) -> `132 / 177` (74.6%)
  - Noise, caves & ravines (12 cls): `407 / 454` (89.6%) -> `407 / 448` (90.8%) (`-2` dead methods)
  - Structures (68 cls): `1,333 / 1,521` (87.6%) -> `1,333 / 1,510` (88.3%) (`-10` dead methods)
  - `WorldGenerator` features (30 cls): `1,224 / 1,304` (93.9%) -> `1,224 / 1,289` (95.0%)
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
