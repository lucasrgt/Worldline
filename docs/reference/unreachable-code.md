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

Worldline records those provably dead sites in `census/unreachable/unreachable.tsv` across
all four official archives (`b1.7.3` server, `b1.7.3` client, `1.2.5` server, `1.2.5` client).
`census/unreachable/UnreachableLedgerCheck.java` runs on every `java gate/Gate.java`
invocation, validates the ledger's schema, uniqueness, and sort order unconditionally, and—when
`local/artifacts/` JARs are present—mechanically re-proves every single row directly from
official bytecode without trusting RetroMCP source or mappings.

## Strict honesty rule

"Hard to reach" code is **never** entered into `unreachable.tsv`:

- Rare RNG paths, multiplayer-only code in client JARs, unscripted gameplay interactions,
  and error handlers triggered by I/O or malformed packets are left out.
- Fields that are never set to `true` during gameplay but **are** writable via NBT deserialization
  on classes registered in `EntityList` are left out. For example, `EntitySnowball.inGroundSnowball`
  (and `EntityThrowable.inGround` in `1.2.5`) is written from `nbt.getByte("inGround")` inside
  `readEntityFromNBT` on a registered entity, so `EntitySnowball.onUpdate`'s `inGroundSnowball`
  branches remain excluded as reachable from crafted saves. (By contrast, unregistered `Entity`
  subclasses such as `EntityEgg`, `b1.7.3` `EntityFireball`, and `EntityFish` can never be
  instantiated through `EntityList`, so their `readEntityFromNBT` methods are unreachable; and in
  `EntitySnowball.onCollideWithPlayer`, the joint guard `inGroundSnowball && thrower == player` is
  provably dead even under crafted saves because `thrower` is never persisted to NBT.)
- `ChunkProvider.chunkLoader` null checks in `b1.7.3` client are left out because
  `SaveHandlerMP.getChunkLoader` returns `null`.
- `SpawnerAnimals` mob-constructor `catch (Exception)` blocks are left out because
  `Constructor.newInstance` wraps any `RuntimeException` thrown during `EntityLiving.<init>` /
  `DataWatcher.addObject` into `InvocationTargetException`.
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
  `MetadataChunkBlock.func_4107_a()` period-1 fixed-point loop) are **never** classified as
  ordinary dead code. `World.getBlockId` and `getBlockMetadata` past `±32M` are reached in
  terminating runs (`mp-fault-border`); `World.setBlock*`, `getBlockLightValue_do`,
  `getHeightValue`, `getSavedLightValue`, and `setLightValue` can still terminate in the Nether
  (`hasNoSky = true`) or beside unloaded chunks and stay out of the ledger; and `WorldGen*`
  `y <= 0` guards are reachable via crafted saves. Only `World.canExistingBlockSeeTheSky`'s four
  XZ-border guards on `b1.7.3` server satisfy the mechanical `border-light-loop` proof, and they
  are tracked under the **separate `nonterm-branch` ledger kind** ("reachable only in a run that
  never finishes"), kept disjoint from dead-code counts and denominators.

## Mechanical proof rules

`UnreachableAnalyzer`, `UnreachableProofs`, `UnreachableBounds`, `UnreachableLoopBounds`,
`UnreachableDoubleBounds`, `UnreachableDoubleFieldProofs`, `UnreachableMathProofs`,
`UnreachableCallRangeProofs`, `UnreachableFreshInstanceProofs`, `UnreachableBufferProofs`,
`UnreachablePlaceProofs`, `UnreachableStaticIds`, `UnreachableByteArrayProofs`,
`UnreachableFieldRangeProofs`, `UnreachableEscapeProofs`, `UnreachableEscapeStepper`,
`UnreachableArgTypeProofs`, `UnreachableArgTypeStepper`, `UnreachableBitmaskProofs`,
`UnreachableBitmaskInterval`, `UnreachableBitmaskArgs`, `UnreachableRegistryMaps`,
`UnreachableRegistryProofs`, `UnreachableLifecycleProofs`, `UnreachableNonNullInit`,
`UnreachableNonNullOps`, `UnreachableNonNullStepper`, `UnreachableNonNullProofs`,
`UnreachableConstRetProofs`, `UnreachableCatchProofs`, `UnreachableCatchHelpers`,
`UnreachableNonTermProofs`, `UnreachableNewProofs`, `UnreachableFieldTypeProofs`,
`UnreachableVirtualGuardProofs`, `UnreachableVirtualGuardStepper`, `UnreachableHostFieldProofs`,
`UnreachableWrappedIfaceProofs`, `UnreachableWrappedIfaceStepper`, `UnreachableButtonListProofs`,
`UnreachableLocalConstOnly`, and `UnreachableShadowedCallerProofs` prove each row purely from
official `.class` files:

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
    - Bitmask finite-set and exhaustive `tableswitch` elimination (`UnreachableBitmaskProofs`,
      `UnreachableBitmaskInterval`, `UnreachableBitmaskArgs`): tracks arbitrary non-negative
      bitmasks `x & M` (such as `b & 255` in `TileEntityChest`, `TileEntityDispenser`,
      `InventoryPlayer`, and `EntityMinecart`) and shifts `(x & M) >> k` through intraprocedural
      `[lo, hi]` interval dataflow, small-mask exact finite-set chains, exhaustive `0..M`
      `tableswitch` instructions (`bitmask-range`, `bitmask-switch`), and whole-JAR masked or
      `0..C-1` loop-bounded call arguments (`RegionFile.outOfBounds` `& 31`, `InventoryCrafting`).
11. **Non-null fields and whole-JAR non-null reference flow (`dead-branch:nonnull-field`, `dead-branch:nonnull-ref`):**
    - `UnreachableNonNullInit`, `UnreachableNonNullOps`, `UnreachableNonNullStepper`, and
      `UnreachableNonNullProofs` run a fail-closed two-state (`NONNULL` / `MAY_NULL`) whole-JAR
      fixed point over field initializers, constructor/method parameter flow, `DataWatcher`
      string slots (`addObject(id, "")` where every `updateObject` passes a provably non-null
      string, proving `EntityWolf.getOwner` / `EntityTameable.getOwnerName` non-null), straight-line
      caller post-initialization (`ChunkLoader` / `NBTTagByteArray`), dereference-refined locals,
      and normal-exit `finally` checks.
    - Proves `== null` / `!= null` guards dead on unconditionally initialized non-null fields
      (`NibbleArray.data`, `Chunk.heightMap`, `ChunkProviderGenerate.strongholdGenerator`,
      `NBTTagIntArray.intArray`) and on fields supplied non-null by every constructor/setter caller
      in the JAR (`ChunkProviderServer.chunkLoader`/`chunkProvider`, `ChunkProvider.chunkProvider`,
      `GuiDownloadTerrain.netHandler`), while staying fail-closed whenever any caller or override
      can supply `null` (such as `ChunkProvider.chunkLoader` in `b1.7.3` client).
12. **Whole-JAR constant boolean return propagation (`dead-branch:const-call-ret`):**
    - `UnreachableConstRetProofs` identifies live methods whose live return edges (across both
      fallthrough and `goto` predecessors) all return a single constant `0` or `1`, and proves
      caller branches on that return value dead (including `NibbleArray.isValid() == true`
      cascading into `ChunkLoader` and rendering `Chunk.func_348_a`/`EmptyChunk.func_348_a`
      uncalled, `RegionFile.outOfBounds() == false`, `World.updatingLighting() == false` in
      `1.2.5`, and `EntityLiving.isServerWorld() == true` in `1.2.5` server).
13. **Closed `Class` registry dispatch narrowing (`dead-method:rta-zero-callers`, cascading `const-field-zero`):**
    - `UnreachableRegistryMaps` and `UnreachableRegistryProofs` discover closed static `Class`
      registries (`EntityList` mappings) and key-guarded `this` lookups; when a virtual hook is
      only ever dispatched on instances instantiated from or validated against that closed registry,
      RTA narrows dispatch strictly to registered subclasses.
    - Proves `readEntityFromNBT` / `writeEntityToNBT` dead on unregistered `Entity` subclasses
      (`EntityEgg`, `b1.7.3` `EntityFireball`, `EntityFish`/`EntityFishHook`,
      `EntityLightningBolt`, `EntityFX`) and cascades their `inGround` fields to
      `const-field-zero`.
14. **Load-exclusive field mutual exclusion (`dead-branch:load-excl-field`):**
    - `UnreachableLifecycleProofs` detects pairs of fields on the same class where field `A` is
      only ever written inside a load hook (`readEntityFromNBT`) and field `B` is never written
      there (only written in constructors / never saved to NBT); on any instance, `A` and `B`
      cannot simultaneously hold non-default values, proving `EntitySnowball.onCollideWithPlayer`'s
      `inGroundSnowball && thrower == player` guard dead even under crafted saves.
15. **Unthrowable `catch` handlers (`dead-handler:unthrowable-catch`):**
    - `UnreachableCatchProofs` and `UnreachableCatchHelpers` verify when no bytecode instruction or
      reachable callee inside a `try` range `[startPc, endPc)` can throw an instance of the caught
      exception type (tracking checked vs JVM runtime exceptions, callee-caught checked exceptions,
      disjoint `athrow` types, fixed-length static array loops, and safe `Class.newInstance`
      targets while preserving `Throwable`, `Error`, `finally`, and runtime-throwing constructors).
    - Records `handler` rows (`0` dead methods, `0` dead branches) for `ChunkBlockMap.<clinit>`,
      `BlockSign.getBlockEntity`, `ChunkProviderServer.saveExtraChunkData`,
      `ChunkProviderServer`/`ChunkProvider.saveChunkData` `IOException`, and
      `Minecraft.shutdownMinecraftApplet`, and prunes dead exception edges from the CFG.
16. **Non-terminating-run-only branches (`nonterm-branch:border-light-loop`):**
    - `UnreachableNonTermProofs` mechanically verifies the world-border lighting fixed-point loop
      in a JAR: a sky-light query returning a constant `15` past `±R`, a light setter ignoring
      writes past `±R`, a lighting drain re-queuing the same cell unchanged inside an unbounded
      `while (!updatingLighting())` loop, and a sky-visibility helper (`canExistingBlockSeeTheSky`)
      with `±R` border guards whose callers invoke it inside that loop.
    - Emits rows with kind `nonterm-branch` ("reachable only in a run that never finishes"), kept
      strictly separate from ordinary dead code (`4` branches in `World.canExistingBlockSeeTheSky`
      on `b1.7.3` server; `0` on `b1.7.3` client where `runTick` steps once per frame, and `0` on
      `1.2.5` where `MetadataChunkBlock` was replaced by bounded BFS).

17. **Host-field narrowing, wrapped-interface narrowing, and closed button-list cascades (`dead-class:rta-unreachable`, `dead-method:rta-zero-callers`, `dead-branch:const-list-id`):**
    - `UnreachableHostFieldProofs` blocks an override `Sub#m` when every call targeting it reads
      a `this.field` whose constructors on live hosts inheriting the calling method only assign
      unrelated concrete subtypes (proving `WorldProviderSky.getChunkProvider()` and
      `ChunkProviderSky` unreachable in `b1.7.3` client while keeping `WorldClient` sound).
    - `UnreachableWrappedIfaceProofs` and `UnreachableWrappedIfaceStepper` narrow single-interface
      implementations created only by producers whose sole consumer passes them straight into a
      leaf holder constructor/field (allowing calls whose first reference argument is unread across
      all subtypes, narrowing `ChunkProviderGenerate`, `ChunkProviderHell`, and `ChunkProviderEnd`
      to `provideChunk`, `populate`, and `unload100OldestChunks`).
    - `UnreachableButtonListProofs` collects closed constant button-ID sets added to `GuiScreen`
      `controlList` fields and prunes impossible `actionPerformed` `GuiButton.id` edges and
      unreachable fall-through `GuiSlot#actionPerformed` calls.

18. **Locals that only store one constant (`dead-branch:int-range:local-const-only`):**
    - `UnreachableLocalConstOnly` takes a local `int` slot (not a parameter) whose every live store
      is the same constant literal: no `iinc`, no store of a computed value, no store reached by a
      jump, and no store of another type to the slot (or of a `long` or `double` to the slot
      below it). The forward dataflow of the `local-const` rule then decides every live comparison
      of the slot. It proves the `var8` flag of `MetadataChunkBlock.func_4107_a` (`b1.7.3` server)
      and `func_4127_a` (`b1.7.3` client), which is written `false` once, and the loop flags of
      `RenderGlobal.updateRenderers`, `RenderBlocks.renderStandardBlockWithAmbientOcclusion` and
      `1.2.5` `VillageSiege.tick`.

19. **Callers shadowed by an override (`dead-method:rta-zero-callers` through a blocked method):**
    - `UnreachableShadowedCallerProofs` blocks an instance method `C#m` when every virtual call
      site that could dispatch to it is a zero-argument `this.m()` inside a base method `B#n`
      that every class resolving `m` to `C#m` overrides, when no `invokespecial` reaches `B#n` or
      `C#m`, and when `m` overrides no JDK method. `World.tick` calls `this.updateWeather()`, and
      `WorldClient` overrides `tick` without calling it, so `WorldClient.updateWeather` (`b1.7.3`
      and `1.2.5` client, 16 branches each) and `updateBlocksAndPlayCaveSounds` never run; the
      same shape removes the `getDropItemId` overrides of `EntitySheep`, `EntitySkeleton` and
      `EntitySquid`, whose `dropFewItems` overrides never call it, and
      `EmptyChunk.generateHeightMap`.

20. **What one method does with its own numbers (`dead-branch:int-range:whole-method`, `asked-before`, `scanned-before`):**
    - `UnreachableSlotRanges` runs one method over ranges of its `int` slots until nothing changes, and a
      comparison side that no state can take is dead. States that differ in a flag that only holds 0
      or 1 stay apart. What the method does not compute itself (a parameter, a field, a call) may be
      any number. A method that needs too many states or steps is left without a proof. `from-start` marks a proof whose
      ranges count from a start value that the method reads once, as `TerrainTextureManager` does with a
      chunk's place. Such a proof assumes that the start plus the size of a chunk does not pass the
      largest `int`. The two starts of a chunk that do pass it are at chunk 2^27. The client case
      with `fault part odd-terrain` draws them on the official game.
    - `UnreachableRepeatProofs` proves the second of two equal questions. `asked-before` covers a constant that a
      chain of `if` asked before (the log formatters ask twice for one level). `scanned-before`
      covers a loop that looks at the same pixels as the loop before it, with nothing written between.

21. **The same question on one path (`dead-branch:one-path`):**
    - `UnreachablePathProofs` walks every path of one method and keeps what the path already knows: the
      range of a number, whether a reference is null, and the text of a constant string. A local or a
      field read twice has one value when nothing between the two reads can change it. A side that no
      path can take is dead.
    - The walk enters a call only when one method can answer it (static, private or final), and only when
      that method is short and has no handler. Any other call makes it forget every field that is
      not final. A loop with many different states is widened until it stops changing. A method that
      needs too many steps is left without a proof.
    - The proof assumes two things. One thread runs the method and changes the fields it reads. And
      the set-up code of a class that loads for the first time inside the method changes no object
      of the running game.

`UnreachableLedgerCheck` fails closed if any row in `unreachable.tsv` cannot be re-proved against
the official JAR bytecode, if any row's dead method/branch counts disagree with the bytecode, or
if the ledger drifts from the analyzer output.

## Ledger summary (<!-- worldline:value unreachable.rows -->2,398<!-- /worldline:value --> rows across 4 official JARs)

### Totals by game and side

| Game | Side | Ledger rows | Dead classes | Dead methods (rows) | Dead branch guards (rows) | Dead handlers (rows) | Nonterm guards (rows) | Total dead methods | Total dead branches | Nonterm branches |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `b1.7.3` | `server` | <!-- worldline:value unreachable.b173.server.rows -->547<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.classes -->5<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.methods_rows -->136<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.branches_rows -->398<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.handlers_rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.nonterm_rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.dead_methods -->163<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.dead_branches -->990<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.nonterm_branches -->4<!-- /worldline:value --> |
| `b1.7.3` | `client` | <!-- worldline:value unreachable.b173.client.rows -->484<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.classes -->7<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.methods_rows -->139<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.branches_rows -->334<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.handlers_rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.nonterm_rows -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.dead_methods -->176<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.dead_branches -->790<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.nonterm_branches -->0<!-- /worldline:value --> |
| `1.2.5` | `server` | <!-- worldline:value unreachable.125.server.rows -->757<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.classes -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.methods_rows -->209<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.branches_rows -->542<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.handlers_rows -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.nonterm_rows -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.dead_methods -->226<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.dead_branches -->1,094<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.nonterm_branches -->0<!-- /worldline:value --> |
| `1.2.5` | `client` | <!-- worldline:value unreachable.125.client.rows -->610<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.classes -->6<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.methods_rows -->155<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.branches_rows -->446<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.handlers_rows -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.nonterm_rows -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.dead_methods -->180<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.dead_branches -->770<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.nonterm_branches -->0<!-- /worldline:value --> |
| **Total** | **4 JARs** | **<!-- worldline:value unreachable.rows -->2,398<!-- /worldline:value -->** | **<!-- worldline:value unreachable.classes -->21<!-- /worldline:value -->** | **<!-- worldline:value unreachable.methods_rows -->639<!-- /worldline:value -->** | **<!-- worldline:value unreachable.branches_rows -->1,720<!-- /worldline:value -->** | **<!-- worldline:value unreachable.handlers_rows -->14<!-- /worldline:value -->** | **<!-- worldline:value unreachable.nonterm_rows -->4<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_methods -->745<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_branches -->3,644<!-- /worldline:value -->** | **<!-- worldline:value unreachable.nonterm_branches -->4<!-- /worldline:value -->** |

### Totals by proof category

| Proof category | Rows | Dead methods | Dead branches | Nonterm branches |
| --- | ---: | ---: | ---: | ---: |
| `dead-branch:const-field-zero` | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.rows -->406<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.dead_branches -->594<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-method:rta-zero-callers` | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.rows -->431<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.dead_methods -->431<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.dead_branches -->706<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-method:overridden-away` | <!-- worldline:value unreachable.proof.dead-method.overridden-away.rows -->208<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.overridden-away.dead_methods -->208<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.overridden-away.dead_branches -->30<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.overridden-away.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:nonnull-ref` | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.rows -->163<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.dead_branches -->167<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:int-range` | <!-- worldline:value unreachable.proof.dead-branch.int-range.rows -->232<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-range.dead_branches -->334<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-call-ret` | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.rows -->96<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.dead_branches -->98<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-call-arg` | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.rows -->115<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.dead_branches -->151<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-field-init` | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.rows -->62<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.dead_branches -->118<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:bitmask-range` | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.rows -->57<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.dead_branches -->57<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:nonnull-field` | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.rows -->59<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.dead_branches -->71<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:double-bound` | <!-- worldline:value unreachable.proof.dead-branch.double-bound.rows -->30<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.double-bound.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.double-bound.dead_branches -->30<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.double-bound.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:byte-array-value-set` | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.rows -->20<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.dead_branches -->36<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-list-id` | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.rows -->18<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.dead_branches -->18<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-class:rta-unreachable` | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.rows -->20<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.dead_methods -->101<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.dead_branches -->674<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:dead-instanceof` | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.rows -->19<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.dead_branches -->19<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-handler:unthrowable-catch` | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.rows -->14<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.dead_branches -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:call-arg-range` | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.rows -->29<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.dead_branches -->59<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-ref-field` | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.rows -->12<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.dead_branches -->12<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:arg-type` | <!-- worldline:value unreachable.proof.dead-branch.arg-type.rows -->9<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.arg-type.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.arg-type.dead_branches -->19<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.arg-type.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-nextint-range` | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.rows -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.dead_branches -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-nextint1` | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.rows -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.dead_branches -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:bitmask-switch` | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.rows -->18<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.dead_branches -->18<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-size-buffer` | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.dead_branches -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:implied-can-place` | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.dead_branches -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.nonterm_branches -->0<!-- /worldline:value --> |
| `nonterm-branch:border-light-loop` | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.dead_branches -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.nonterm_branches -->4<!-- /worldline:value --> |
| `dead-branch:fresh-single-use-zero` | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.dead_branches -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:int-field-range` | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.dead_branches -->16<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:load-excl-field` | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.rows -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.dead_branches -->10<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-factory-arg` | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.rows -->1<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.dead_branches -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-class:const-factory-arg` | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.rows -->1<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.dead_methods -->5<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.dead_branches -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.nonterm_branches -->0<!-- /worldline:value --> |
| **Total** | **<!-- worldline:value unreachable.rows -->2,398<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_methods -->745<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_branches -->3,644<!-- /worldline:value -->** | **<!-- worldline:value unreachable.nonterm_branches -->4<!-- /worldline:value -->** |

### Provably unreachable classes (<!-- worldline:value unreachable.classes -->21<!-- /worldline:value --> total)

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
| `b1.7.3` | `client` | `jd` | `ChunkProviderSky` | 12 | 144 | `dead-class:rta-unreachable` |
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

Reachable denominators subtract only the provably dead methods/branches (`class`, `method`, and
`branch` rows) in `unreachable.tsv` from each domain's committed JaCoCo denominator. Rows in the
separate `nonterm-branch` category ("reachable only in a run that never finishes") are reported
explicitly alongside dead-code counts rather than folded into ordinary dead code. Cross-checking
against both committed per-class TSVs (`evidence/b1.7.3/vanilla/server-simulation/coverage.tsv` and
`evidence/1.2.5/vanilla/server-simulation/coverage.tsv`) produces 0 conflicts (no covered method
or branch in any class is ever marked dead or non-terminating). The per-domain tables below record
the committed 1,640-row domain snapshot prior to rule 17; the ledger summary tables above reflect
all <!-- worldline:value unreachable.rows -->2,398<!-- /worldline:value --> current rows.

### Cross-domain summary

| Game | Domain (committed source) | Raw branches | Dead B | Nonterm B | Reachable branches | Delta | Raw methods | Dead M | Reachable methods | Delta |
| --- | --- | --- | ---: | ---: | --- | ---: | --- | ---: | --- | ---: |
| `b1.7.3` | `server-simulation` (all server, `coverage.tsv`) | <!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.dead_b -->990<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,546 / 11,663 (99.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_branches_pp -->+7.7pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.raw_methods_pct -->2,846 / 3,288 (86.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.dead_m -->163<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,839 / 3,125 (90.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_methods_pp -->+4.5pp<!-- /worldline:value --> |
| `b1.7.3` | `server-simulation` (simulation subset, `coverage.tsv`) | <!-- worldline:value cov.b173.server.sim.raw_branches_pct -->8,323 / 8,879 (93.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.dead_b -->647<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,227 / 8,232 (99.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_branches_pp -->+7.2pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.raw_methods_pct -->1,672 / 1,833 (91.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.dead_m -->94<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,666 / 1,739 (95.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_methods_pp -->+4.9pp<!-- /worldline:value --> |
| `b1.7.3` | `worldgen` (<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> classes, standalone, [worldgen](worldgen.md)) | <!-- worldline:value cov.b173.worldgen.all42_raw_branches_pct -->1,400 / 1,614 (86.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.worldgen.dead_b -->203<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.worldgen.reach_branches_pct -->1,400 / 1,411 (99.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.worldgen.reach_pp_all42 -->+12.5pp<!-- /worldline:value --> | n/a | 14 | n/a | n/a |
| `b1.7.3` | `worldgen` (<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> classes, union w/ server-sim, [worldgen](worldgen.md)) | <!-- worldline:value cov.b173.worldgen.union_all42_branches_pct -->1,407 / 1,614 (87.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.worldgen.dead_b -->203<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.worldgen.union_reach_branches_pct -->1,407 / 1,411 (99.7%)<!-- /worldline:value --> | +11.4pp | n/a | 14 | n/a | n/a |
| `b1.7.3` | `lighting` (<!-- worldline:value cov.b173.lighting.methods -->43<!-- /worldline:value --> lighting methods, <!-- worldline:value manifest.b173.vanilla.lighting.cases -->7<!-- /worldline:value --> cases) | <!-- worldline:value cov.b173.lighting.raw_branches_pct -->275 / 330 (83.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.lighting.dead_b -->22<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.lighting.reach_branches_pct -->275 / 308 (89.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.lighting.reach_branches_pp -->+6.0pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.lighting.raw_methods_pct -->41 / 43 (95.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.lighting.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.lighting.reach_methods_pct -->41 / 43 (95.3%)<!-- /worldline:value --> | +0.0pp |
| `b1.7.3` | `saves` (32 classes, <!-- worldline:value saves.b173.cases -->28<!-- /worldline:value --> cases, [saves](saves.md)) | <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.ratio_pct -->354 / 408 (86.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.saves.dead_b -->49<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.saves.reach_branches_pct -->354 / 359 (98.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.saves.reach_branches_pp -->+11.8pp<!-- /worldline:value --> | n/a | <!-- worldline:value cov.b173.saves.dead_m -->16<!-- /worldline:value --> | n/a | n/a |
| `b1.7.3` | `rendering` (<!-- worldline:value render.b173.classes -->143<!-- /worldline:value --> classes, [rendering](rendering.md)) | <!-- worldline:value cov.b173.render.raw_branches_pct -->3,458 / 4,152 (83.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.dead_b -->154<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.render.reach_branches_pct -->3,458 / 3,998 (86.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.reach_branches_pp -->+3.2pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.raw_methods_pct -->770 / 829 (92.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.dead_m -->20<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.reach_methods_pct -->770 / 809 (95.2%)<!-- /worldline:value --> | +2.3pp |
| `b1.7.3` | `client-simulation` (`logic` <!-- worldline:value cov.b173.client.cat.logic.classes -->399<!-- /worldline:value --> cls, [client simulation](client-simulation.md)) | <!-- worldline:value cov.b173.client.cat.logic.raw_branches_pct -->13,582 / 14,220 (95.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.dead_b -->628<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.client.cat.logic.reach_branches_pct -->13,546 / 13,592 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.reach_branches_pp -->+4.4pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.raw_methods_pct -->3,119 / 3,350 (93.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.dead_m -->100<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.reach_methods_pct -->3,112 / 3,250 (95.8%)<!-- /worldline:value --> | +2.6pp |
| `b1.7.3` | `client-simulation` (all <!-- worldline:value cov.b173.client.all.classes -->717<!-- /worldline:value --> cls, [client simulation](client-simulation.md)) | <!-- worldline:value cov.b173.client.all.raw_branches_pct -->17,337 / 21,493 (80.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.all.dead_b -->790<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.client.all.reach_branches_pct -->17,269 / 20,703 (83.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.all.reach_branches_pp -->+3.1pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.all.raw_methods_pct -->4,320 / 5,518 (78.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.all.dead_m -->176<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.all.reach_methods_pct -->4,308 / 5,342 (80.6%)<!-- /worldline:value --> | +2.3pp |
| `1.2.5` | `server-simulation` (all server, `coverage.tsv`) | <!-- worldline:value cov.125.server.all.raw_branches_pct -->15,993 / 21,067 (75.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.dead_b -->1,094<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_branches_pct -->15,993 / 19,973 (80.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_branches_pp -->+4.2pp<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.raw_methods_pct -->4,491 / 5,587 (80.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.dead_m -->226<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_methods_pct -->4,491 / 5,361 (83.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_methods_pp -->+3.4pp<!-- /worldline:value --> |
| `1.2.5` | `server-simulation` (simulation subset, `coverage.tsv`) | <!-- worldline:value cov.125.server.sim.raw_branches_pct -->12,540 / 15,339 (81.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.dead_b -->817<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_branches_pct -->12,540 / 14,522 (86.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_branches_pp -->+4.6pp<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.raw_methods_pct -->3,032 / 3,463 (87.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.dead_m -->147<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_methods_pct -->3,032 / 3,316 (91.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_methods_pp -->+3.8pp<!-- /worldline:value --> |
| `1.2.5` | `client-simulation` (`logic` <!-- worldline:value cov.125.client.cat.logic.classes -->694<!-- /worldline:value --> cls, [client simulation](client-simulation.md)) | <!-- worldline:value cov.125.client.cat.logic.raw_branches_pct -->17,477 / 23,886 (73.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.dead_b -->582<!-- /worldline:value --> | 0 | <!-- worldline:value cov.125.client.cat.logic.reach_branches_pct -->17,477 / 23,304 (75.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.reach_branches_pp -->+1.8pp<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.raw_methods_pct -->4,880 / 5,741 (85.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.dead_m -->91<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.reach_methods_pct -->4,880 / 5,650 (86.4%)<!-- /worldline:value --> | +1.4pp |
| `1.2.5` | `client-simulation` (all <!-- worldline:value cov.125.client.all.classes -->1,076<!-- /worldline:value --> cls, [client simulation](client-simulation.md)) | <!-- worldline:value cov.125.client.all.raw_branches_pct -->20,956 / 33,228 (63.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.all.dead_b -->770<!-- /worldline:value --> | 0 | <!-- worldline:value cov.125.client.all.reach_branches_pct -->20,956 / 32,458 (64.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.all.reach_branches_pp -->+1.5pp<!-- /worldline:value --> | <!-- worldline:value cov.125.client.all.raw_methods_pct -->6,043 / 8,356 (72.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.all.dead_m -->180<!-- /worldline:value --> | <!-- worldline:value cov.125.client.all.reach_methods_pct -->6,043 / 8,176 (73.9%)<!-- /worldline:value --> | +1.6pp |
| `1.2.5` | `worldgen` (<!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes, [worldgen](worldgen.md)) | <!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.branches.ratio_pct -->3,802 / 4,173 (91.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.worldgen.dead_b -->104<!-- /worldline:value --> | 0 | <!-- worldline:value cov.125.worldgen.reach_branches_pct -->3,802 / 4,069 (93.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.worldgen.reach_branches_pp -->+2.3pp<!-- /worldline:value --> | n/a | 13 | n/a | n/a |
| `1.2.5` | `saves` (34 classes, <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases, [saves](saves.md)) | <!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches.ratio_pct -->518 / 562 (92.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.saves.dead_b -->33<!-- /worldline:value --> | 0 | <!-- worldline:value cov.125.saves.reach_branches_pct -->518 / 529 (97.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.saves.reach_branches_pp -->+5.7pp<!-- /worldline:value --> | n/a | <!-- worldline:value cov.125.saves.dead_m -->9<!-- /worldline:value --> | n/a | n/a |

If the <!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value --> `nonterm-branch` guards in `World.canExistingBlockSeeTheSky` are also excluded from
terminating-run denominators on `b1.7.3` `server-simulation`, terminating-reachable coverage is
<!-- worldline:value cov.b173.server.all.term_reach_branches_pct -->11,546 / 11,659 (99.0%)<!-- /worldline:value --> all-server and <!-- worldline:value cov.b173.server.sim.term_reach_branches_pct -->8,227 / 8,228 (100.0%)<!-- /worldline:value --> over the <!-- worldline:value manifest.b173.vanilla.server-simulation.cases -->118<!-- /worldline:value -->-run simulation subset
(`7,673 / 8,376` = 91.6% over 44 runs; `7,771 / 8,376` = 92.8% over 51 runs).

Domains without committed JaCoCo totals (`1.2.5` rendering, `protocol`, and
`wire`) have no raw denominator committed in those domain PINs; their dead methods and branches are already indexed
in `unreachable.tsv` for future coverage runs.

### Beta 1.7.3 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Nonterm B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | ---: | --- |
| `block` | <!-- worldline:value cov.b173.server.bucket.block.raw_methods_pct -->650 / 726 (89.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.dead_m -->27<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.reach_methods_pct -->650 / 699 (93.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.raw_branches_pct -->2,672 / 2,929 (91.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.dead_b -->263<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.reach_branches_pct -->2,666 / 2,666 (100.0%)<!-- /worldline:value --> |
| `chunk` | <!-- worldline:value cov.b173.server.bucket.chunk.raw_methods_pct -->212 / 242 (87.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.dead_m -->20<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.reach_methods_pct -->210 / 222 (94.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.raw_branches_pct -->1,725 / 1,798 (95.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.dead_b -->84<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.reach_branches_pct -->1,713 / 1,714 (99.9%)<!-- /worldline:value --> |
| `entity` | <!-- worldline:value cov.b173.server.bucket.entity.raw_methods_pct -->582 / 627 (92.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.dead_m -->37<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.reach_methods_pct -->578 / 590 (98.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.raw_branches_pct -->2,537 / 2,714 (93.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.dead_b -->235<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.reach_branches_pct -->2,479 / 2,479 (100.0%)<!-- /worldline:value --> |
| `spawner` | <!-- worldline:value cov.b173.server.bucket.spawner.raw_methods_pct -->7 / 8 (87.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.dead_m -->1<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.reach_methods_pct -->7 / 7 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.raw_branches_pct -->111 / 114 (97.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.dead_b -->3<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.reach_branches_pct -->111 / 111 (100.0%)<!-- /worldline:value --> |
| `world` | <!-- worldline:value cov.b173.server.bucket.world.raw_methods_pct -->221 / 230 (96.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.dead_m -->9<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.reach_methods_pct -->221 / 221 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.raw_branches_pct -->1,278 / 1,324 (96.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.dead_b -->62<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.reach_branches_pct -->1,258 / 1,262 (99.7%)<!-- /worldline:value --> |
| **SIMULATION** | **<!-- worldline:value cov.b173.server.sim.raw_methods_pct -->1,672 / 1,833 (91.2%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.dead_m -->94<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,666 / 1,739 (95.8%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.raw_branches_pct -->8,323 / 8,879 (93.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.dead_b -->647<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->8,227 / 8,232 (99.9%)<!-- /worldline:value -->** |
| `items` | <!-- worldline:value cov.b173.server.bucket.items.raw_methods_pct -->402 / 423 (95.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.dead_m -->11<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.reach_methods_pct -->401 / 412 (97.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.raw_branches_pct -->1,409 / 1,466 (96.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.dead_b -->38<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.reach_branches_pct -->1,405 / 1,428 (98.4%)<!-- /worldline:value --> |
| `other` | <!-- worldline:value cov.b173.server.bucket.other.raw_methods_pct -->121 / 134 (90.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.dead_m -->9<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.reach_methods_pct -->121 / 125 (96.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.raw_branches_pct -->569 / 586 (97.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.dead_b -->18<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.reach_branches_pct -->568 / 568 (100.0%)<!-- /worldline:value --> |
| `server` | <!-- worldline:value cov.b173.server.bucket.server.raw_methods_pct -->111 / 114 (97.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.reach_methods_pct -->111 / 114 (97.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.raw_branches_pct -->612 / 614 (99.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.reach_branches_pct -->612 / 614 (99.7%)<!-- /worldline:value --> |
| `excluded` | <!-- worldline:value cov.b173.server.bucket.excluded.raw_methods_pct -->540 / 784 (68.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.dead_m -->49<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.reach_methods_pct -->540 / 735 (73.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.raw_branches_pct -->734 / 1,108 (66.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.dead_b -->287<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.reach_branches_pct -->734 / 821 (89.4%)<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.b173.server.all.raw_methods_pct -->2,846 / 3,288 (86.6%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.dead_m -->163<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,839 / 3,125 (90.8%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->11,647 / 12,653 (92.0%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.dead_b -->990<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.reach_branches_pct -->11,546 / 11,663 (99.0%)<!-- /worldline:value -->** |

Excluding the <!-- worldline:value cov.b173.server.bucket.world.nonterm_b -->4<!-- /worldline:value --> `nonterm-branch` guards in `world` gives <!-- worldline:value cov.b173.server.bucket.world.term_reach_branches_pct -->1,258 / 1,258 (100.0%)<!-- /worldline:value --> for `world`,
<!-- worldline:value cov.b173.server.sim.term_reach_branches_pct -->8,227 / 8,228 (100.0%)<!-- /worldline:value --> for `SIMULATION`, and <!-- worldline:value cov.b173.server.all.term_reach_branches_pct -->11,546 / 11,659 (99.0%)<!-- /worldline:value --> for `ALL`.

### Minecraft 1.2.5 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | --- |
| `block` | <!-- worldline:value cov.125.server.bucket.block.raw_methods_pct -->821 / 970 (84.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.dead_m -->45<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.reach_methods_pct -->821 / 925 (88.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.raw_branches_pct -->3,071 / 4,004 (76.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.dead_b -->358<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.reach_branches_pct -->3,071 / 3,646 (84.2%)<!-- /worldline:value --> |
| `chunk` | <!-- worldline:value cov.125.server.bucket.chunk.raw_methods_pct -->664 / 740 (89.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.dead_m -->33<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.reach_methods_pct -->664 / 707 (93.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.raw_branches_pct -->4,220 / 4,691 (90.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.dead_b -->128<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.reach_branches_pct -->4,220 / 4,563 (92.5%)<!-- /worldline:value --> |
| `entity` | <!-- worldline:value cov.125.server.bucket.entity.raw_methods_pct -->1,225 / 1,407 (87.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.dead_m -->59<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.reach_methods_pct -->1,225 / 1,348 (90.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.raw_branches_pct -->3,771 / 4,834 (78.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.dead_b -->282<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.reach_branches_pct -->3,771 / 4,552 (82.8%)<!-- /worldline:value --> |
| `spawner` | <!-- worldline:value cov.125.server.bucket.spawner.raw_methods_pct -->7 / 8 (87.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.dead_m -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.reach_methods_pct -->7 / 7 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.raw_branches_pct -->105 / 110 (95.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.dead_b -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.reach_branches_pct -->105 / 109 (96.3%)<!-- /worldline:value --> |
| `world` | <!-- worldline:value cov.125.server.bucket.world.raw_methods_pct -->315 / 338 (93.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.dead_m -->9<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.reach_methods_pct -->315 / 329 (95.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.raw_branches_pct -->1,373 / 1,700 (80.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.dead_b -->48<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.reach_branches_pct -->1,373 / 1,652 (83.1%)<!-- /worldline:value --> |
| **SIMULATION** | **<!-- worldline:value cov.125.server.sim.raw_methods_pct -->3,032 / 3,463 (87.6%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.dead_m -->147<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.reach_methods_pct -->3,032 / 3,316 (91.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.raw_branches_pct -->12,540 / 15,339 (81.8%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.dead_b -->817<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.reach_branches_pct -->12,540 / 14,522 (86.4%)<!-- /worldline:value -->** |
| `items` | <!-- worldline:value cov.125.server.bucket.items.raw_methods_pct -->527 / 620 (85.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.dead_m -->26<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.reach_methods_pct -->527 / 594 (88.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.raw_branches_pct -->1,530 / 2,396 (63.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.dead_b -->111<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.reach_branches_pct -->1,530 / 2,285 (67.0%)<!-- /worldline:value --> |
| `other` | <!-- worldline:value cov.125.server.bucket.other.raw_methods_pct -->307 / 366 (83.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.dead_m -->19<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.reach_methods_pct -->307 / 347 (88.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.raw_branches_pct -->752 / 1,116 (67.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.dead_b -->36<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.reach_branches_pct -->752 / 1,080 (69.6%)<!-- /worldline:value --> |
| `server` | <!-- worldline:value cov.125.server.bucket.server.raw_methods_pct -->109 / 124 (87.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.reach_methods_pct -->109 / 124 (87.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.raw_branches_pct -->630 / 778 (81.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.dead_b -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.reach_branches_pct -->630 / 777 (81.1%)<!-- /worldline:value --> |
| `excluded` | <!-- worldline:value cov.125.server.bucket.excluded.raw_methods_pct -->516 / 1,014 (50.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.dead_m -->34<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.reach_methods_pct -->516 / 980 (52.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.raw_branches_pct -->541 / 1,438 (37.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.dead_b -->129<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.reach_branches_pct -->541 / 1,309 (41.3%)<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.125.server.all.raw_methods_pct -->4,491 / 5,587 (80.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.dead_m -->226<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.reach_methods_pct -->4,491 / 5,361 (83.8%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.raw_branches_pct -->15,993 / 21,067 (75.9%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.dead_b -->1,094<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.reach_branches_pct -->15,993 / 19,973 (80.1%)<!-- /worldline:value -->** |

### Beta 1.7.3 `rendering` per-category breakdown ([rendering](rendering.md))

| Category | Classes | Raw branches | Dead B | Reachable branches | Dead M |
| --- | ---: | --- | ---: | --- | ---: |
| `core-render` | <!-- worldline:value cov.b173.render.cat.core-render.classes -->25<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.raw_branches_pct -->1,904 / 2,302 (82.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.dead_b -->112<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.reach_branches_pct -->1,904 / 2,190 (86.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.core-render.dead_m -->8<!-- /worldline:value --> |
| `entity-render` | <!-- worldline:value cov.b173.render.cat.entity-render.classes -->27<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.raw_branches_pct -->311 / 342 (90.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.dead_b -->2<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.reach_branches_pct -->311 / 340 (91.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.entity-render.dead_m -->0<!-- /worldline:value --> |
| `tile-render` | <!-- worldline:value cov.b173.render.cat.tile-render.classes -->5<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.raw_branches_pct -->45 / 52 (86.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.reach_branches_pct -->45 / 52 (86.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.tile-render.dead_m -->0<!-- /worldline:value --> |
| `models` | <!-- worldline:value cov.b173.render.cat.models.classes -->23<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.raw_branches_pct -->92 / 110 (83.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.dead_b -->5<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.reach_branches_pct -->92 / 105 (87.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.models.dead_m -->3<!-- /worldline:value --> |
| `textures` | <!-- worldline:value cov.b173.render.cat.textures.classes -->13<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.raw_branches_pct -->212 / 236 (89.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.dead_b -->3<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.reach_branches_pct -->212 / 233 (91.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.textures.dead_m -->3<!-- /worldline:value --> |
| `gui-screens` | <!-- worldline:value cov.b173.render.cat.gui-screens.classes -->30<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.raw_branches_pct -->395 / 520 (76.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.dead_b -->17<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.reach_branches_pct -->395 / 503 (78.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.gui-screens.dead_m -->4<!-- /worldline:value --> |
| `hud-widgets` | <!-- worldline:value cov.b173.render.cat.hud-widgets.classes -->16<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.raw_branches_pct -->380 / 464 (81.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.dead_b -->15<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.reach_branches_pct -->380 / 449 (84.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.hud-widgets.dead_m -->1<!-- /worldline:value --> |
| `settings` | <!-- worldline:value cov.b173.render.cat.settings.classes -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.raw_branches_pct -->119 / 126 (94.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.reach_branches_pct -->119 / 126 (94.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.render.cat.settings.dead_m -->1<!-- /worldline:value --> |
| **TOTAL** | **<!-- worldline:value render.b173.classes -->143<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.raw_branches_pct -->3,458 / 4,152 (83.3%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.dead_b -->154<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.reach_branches_pct -->3,458 / 3,998 (86.5%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.render.dead_m -->20<!-- /worldline:value -->** |

### Beta 1.7.3 `client-simulation` per-category breakdown ([client simulation](client-simulation.md))

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | <!-- worldline:value cov.b173.client.cat.logic.classes -->399<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.raw_methods_pct -->3,119 / 3,350 (93.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.dead_m -->100<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.reach_methods_pct -->3,112 / 3,250 (95.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.raw_branches_pct -->13,582 / 14,220 (95.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.dead_b -->628<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.logic.reach_branches_pct -->13,546 / 13,592 (99.7%)<!-- /worldline:value --> |
| `render` | <!-- worldline:value cov.b173.client.cat.render.classes -->108<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.render.raw_methods_pct -->500 / 526 (95.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.render.dead_m -->20<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.render.reach_methods_pct -->499 / 506 (98.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.render.raw_branches_pct -->2,765 / 2,900 (95.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.render.dead_b -->119<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.render.reach_branches_pct -->2,741 / 2,781 (98.6%)<!-- /worldline:value --> |
| `gl` | <!-- worldline:value cov.b173.client.cat.gl.classes -->18<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.gl.raw_methods_pct -->73 / 82 (89.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.gl.dead_m -->5<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.gl.reach_methods_pct -->69 / 77 (89.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.gl.raw_branches_pct -->192 / 194 (99.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.gl.dead_b -->6<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.gl.reach_branches_pct -->187 / 188 (99.5%)<!-- /worldline:value --> |
| `sound` | <!-- worldline:value cov.b173.client.cat.sound.classes -->72<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.sound.raw_methods_pct -->23 / 797 (2.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.sound.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.sound.reach_methods_pct -->23 / 797 (2.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.sound.raw_branches_pct -->88 / 3,355 (2.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.sound.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.sound.reach_branches_pct -->87 / 3,355 (2.6%)<!-- /worldline:value --> |
| `network` | <!-- worldline:value cov.b173.client.cat.network.classes -->79<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.network.raw_methods_pct -->441 / 556 (79.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.network.dead_m -->46<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.network.reach_methods_pct -->441 / 510 (86.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.network.raw_branches_pct -->584 / 622 (93.9%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.network.dead_b -->32<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.network.reach_branches_pct -->582 / 590 (98.6%)<!-- /worldline:value --> |
| `library` | <!-- worldline:value cov.b173.client.cat.library.classes -->41<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.library.raw_methods_pct -->164 / 207 (79.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.library.dead_m -->5<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.library.reach_methods_pct -->164 / 202 (81.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.library.raw_branches_pct -->126 / 202 (62.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.library.dead_b -->5<!-- /worldline:value --> | <!-- worldline:value cov.b173.client.cat.library.reach_branches_pct -->126 / 197 (64.0%)<!-- /worldline:value --> |
| **TOTAL** | **<!-- worldline:value cov.b173.client.all.classes -->717<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.client.all.raw_methods_pct -->4,320 / 5,518 (78.3%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.client.all.dead_m -->176<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.client.all.reach_methods_pct -->4,308 / 5,342 (80.6%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.client.all.raw_branches_pct -->17,337 / 21,493 (80.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.client.all.dead_b -->790<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.client.all.reach_branches_pct -->17,269 / 20,703 (83.4%)<!-- /worldline:value -->** |

### Minecraft 1.2.5 `client-simulation` per-category breakdown ([client simulation](client-simulation.md))

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | <!-- worldline:value cov.125.client.cat.logic.classes -->694<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.methods.ratio_pct -->4,880 / 5,741 (85.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.dead_m -->91<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.reach_methods_pct -->4,880 / 5,650 (86.4%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches.ratio_pct -->17,477 / 23,886 (73.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.dead_b -->582<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.reach_branches_pct -->17,477 / 23,304 (75.0%)<!-- /worldline:value --> |
| `network` | <!-- worldline:value cov.125.client.cat.network.classes -->89<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.methods.ratio_pct -->463 / 656 (70.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.dead_m -->55<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.reach_methods_pct -->463 / 601 (77.0%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.branches.ratio_pct -->454 / 843 (53.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.dead_b -->40<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.reach_branches_pct -->454 / 803 (56.5%)<!-- /worldline:value --> |
| `render` | <!-- worldline:value cov.125.client.cat.render.classes -->150<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.methods.ratio_pct -->676 / 743 (91.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.dead_m -->22<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.reach_methods_pct -->676 / 721 (93.8%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.branches.ratio_pct -->3,014 / 3,905 (77.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.dead_b -->136<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.reach_branches_pct -->3,014 / 3,769 (80.0%)<!-- /worldline:value --> |
| `gl` | <!-- worldline:value cov.125.client.cat.gl.classes -->21<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.gl.raw_methods_pct -->21 / 94 (22.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.gl.dead_m -->7<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.gl.reach_methods_pct -->21 / 87 (24.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.gl.raw_branches_pct -->11 / 218 (5.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.gl.dead_b -->7<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.gl.reach_branches_pct -->11 / 211 (5.2%)<!-- /worldline:value --> |
| `sound` | <!-- worldline:value cov.125.client.cat.sound.classes -->80<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.sound.raw_methods_pct -->3 / 914 (0.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.sound.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.sound.reach_methods_pct -->3 / 914 (0.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.sound.raw_branches_pct -->0 / 4,174 (0.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.sound.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.sound.reach_branches_pct -->0 / 4,174 (0.0%)<!-- /worldline:value --> |
| `library` | <!-- worldline:value cov.125.client.cat.library.classes -->42<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.library.raw_methods_pct -->0 / 208 (0.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.library.dead_m -->5<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.library.reach_methods_pct -->0 / 203 (0.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.library.raw_branches_pct -->0 / 202 (0.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.library.dead_b -->5<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.library.reach_branches_pct -->0 / 197 (0.0%)<!-- /worldline:value --> |
| **TOTAL** | **<!-- worldline:value cov.125.client.all.classes -->1,076<!-- /worldline:value -->** | **<!-- worldline:value cov.125.client.all.raw_methods_pct -->6,043 / 8,356 (72.3%)<!-- /worldline:value -->** | **<!-- worldline:value unreachable.125.client.dead_methods -->180<!-- /worldline:value -->** | **<!-- worldline:value cov.125.client.all.reach_methods_pct -->6,043 / 8,176 (73.9%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.client.all.raw_branches_pct -->20,956 / 33,228 (63.1%)<!-- /worldline:value -->** | **<!-- worldline:value unreachable.125.client.dead_branches -->770<!-- /worldline:value -->** | **<!-- worldline:value cov.125.client.all.reach_branches_pct -->20,956 / 32,458 (64.6%)<!-- /worldline:value -->** |

### Worldgen (`b1.7.3` & `1.2.5`, [worldgen](worldgen.md)) and saves (`b1.7.3` & `1.2.5`, [saves](saves.md))

- **Beta 1.7.3 `worldgen` (<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> classes):** <!-- worldline:value cov.b173.worldgen.dead_b -->203<!-- /worldline:value --> dead branches (`ChunkProviderSky` 144,
  `WorldGenBigTree` 8 via `const-field-init`, `const-call-arg`, `double-bound`, `call-arg-range`,
  and `fresh-single-use-zero`, `ChunkProviderHell` 7 via `nextInt(1)` and `int-range`,
  `MapGenCavesHell` 5 via `int-range` and `byte-array-value-set`, `WorldChunkManager` 4 via
  `double-bound` and `const-size-buffer`, `MapGenCaves` 3 via `int-range` and
  `byte-array-value-set`, `WorldGenDungeons` 3 via `int-range` and `const-nextint-range`,
  `WorldChunkManagerHell` 2 via `const-size-buffer`, `WorldGenTrees`/`WorldGenForest`/
  `WorldGenTaiga1`/`WorldGenTaiga2` 2 each via `int-range` height bounds, `ChunkProviderGenerate` 1
  via `double-bound`, `NoiseGeneratorPerlin` 1 via `double-bound`, and `WorldGenPumpkin` 1 via
  `implied-can-place`) and 14 dead methods (`ChunkProviderSky` 11, `MapGenBase` 1,
  `NoiseGenerator2#<init>()` 1, `NoiseGeneratorPerlin#<init>()` 1) move standalone branch coverage
  from **<!-- worldline:value cov.b173.worldgen.all42_raw_branches_pct -->1,400 / 1,614 (86.7%)<!-- /worldline:value -->** raw to **<!-- worldline:value cov.b173.worldgen.reach_branches_pct -->1,400 / 1,411 (99.2%)<!-- /worldline:value --> (<!-- worldline:value cov.b173.worldgen.reach_pp_all42 -->+12.5pp<!-- /worldline:value -->)** reachable, and
  `terrain ∪ server-simulation` union branch coverage from **<!-- worldline:value cov.b173.worldgen.union_all42_branches_pct -->1,407 / 1,614 (87.2%)<!-- /worldline:value -->** raw to
  **<!-- worldline:value cov.b173.worldgen.union_reach_branches_pct -->1,407 / 1,411 (99.7%)<!-- /worldline:value --> (`+11.4pp`)** reachable.
- **Minecraft 1.2.5 `worldgen` (<!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes):** <!-- worldline:value cov.125.worldgen.dead_b -->104<!-- /worldline:value --> dead branches (`ChunkProviderEnd` 11 via
  `pos-half-frac` and `byte-array-value-set`, `ComponentStrongholdRightTurn` 10,
  `ChunkProviderHell` 7, `WorldGenBigTree` 7, `MapGenRavine` 7 via `const-call-arg`, `local-const`,
  `int-range`, and `byte-array-value-set`, `GenLayerZoom` 6 via `prior-clause-eq`, `MapGenCavesHell`
  5, `MapGenCaves` 3, `WorldGenBigMushroom` 3 via `int-range`, `WorldGenDungeons` 3,
  `WorldGenTrees`/`WorldGenForest`/`WorldGenHugeTrees`/`WorldGenSwamp`/`WorldGenTaiga1`/
  `WorldGenTaiga2` 2 each via `int-range`, `ChunkProviderGenerate` 2 via `double-bound` and
  `nonnull-field`, `WorldChunkManager` 2 via `nonnull-ref`, `WorldChunkManagerHell` 2 via
  `nonnull-ref`, `BiomeDecorator` 1, `ComponentNetherBridgeNetherStalkRoom` 1 via `int-range`,
  `ComponentNetherBridgePiece` 1 via `nonnull-ref`, `ComponentStronghold` 1 via `nonnull-ref`,
  `ComponentStrongholdPortalRoom` 1 via `nonnull-ref`, `ComponentVillage` 1 via `nonnull-ref`, and
  `ComponentVillageWell` 1, `WorldGenPumpkin` 1 via `implied-can-place`) and 13 dead methods move standalone branch coverage over <!-- worldline:value worldgen.125.traces -->67<!-- /worldline:value --> runs from
  **<!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.branches.ratio_pct -->3,802 / 4,173 (91.1%)<!-- /worldline:value -->** raw to **<!-- worldline:value cov.125.worldgen.reach_branches -->3,802 / 4,069<!-- /worldline:value --> (<!-- worldline:value cov.125.worldgen.reach_branches.pct -->93.4%<!-- /worldline:value -->, <!-- worldline:value cov.125.worldgen.reach_branches_pp -->+2.3pp<!-- /worldline:value -->)** reachable:
  - Chunk providers & `WorldType` (5 cls): `294 / 336` (87.5%) -> `294 / 316` (93.0%)
  - `GenLayer` biome pipeline & `IntCache` (17 cls): `372 / 380` (97.9%) -> `372 / 374` (99.5%) (`-1` dead method)
  - Biome definitions & decorators (21 cls): `132 / 178` (74.2%) -> `132 / 173` (76.3%)
  - Noise, caves & ravines (`MapGen*`, 12 cls): `408 / 454` (89.9%) -> `408 / 439` (92.9%) (`-2` dead methods)
  - Structures (68 cls): `1,365 / 1,521` (89.7%) -> `1,365 / 1,505` (90.7%) (`-10` dead methods)
  - `WorldGenerator` features (30 cls): `1,231 / 1,304` (94.4%) -> `1,231 / 1,278` (96.3%)
- **Beta 1.7.3 `saves` (32 classes, <!-- worldline:value saves.b173.cases -->28<!-- /worldline:value --> cases):** <!-- worldline:value cov.b173.saves.dead_b -->49<!-- /worldline:value --> dead branches (`ChunkLoader` 30 — `26` from
  dead methods plus `4` via `const-call-ret` on `NibbleArray.isValid()` and `nonnull-field` on
  `Chunk.heightMap`, `RegionFile` 6 via `bitmask-range` and `const-call-ret` on `outOfBounds`,
  `MapStorage` 5 via `nonnull-ref`, `PlayerNBTManager` 2) and <!-- worldline:value cov.b173.saves.dead_m -->16<!-- /worldline:value --> dead methods move branch
  coverage from **<!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.ratio_pct -->354 / 408 (86.8%)<!-- /worldline:value -->** raw to **<!-- worldline:value cov.b173.saves.reach_branches -->354 / 359<!-- /worldline:value --> (<!-- worldline:value cov.b173.saves.reach_branches.pct -->98.6%<!-- /worldline:value -->, <!-- worldline:value cov.b173.saves.reach_branches_pp -->+11.8pp<!-- /worldline:value -->)** reachable.
- **Minecraft 1.2.5 `saves` (34 classes, <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases):** <!-- worldline:value cov.125.saves.dead_b -->33<!-- /worldline:value --> dead branches (`MapStorage` 5 via
  `nonnull-ref`, `NBTTagIntArray` 4 via `nonnull-field`, `RegionFile` 2 via `bitmask-range` on
  `outOfBounds`, `AnvilChunkLoader` 1 via `nonnull-ref`) and <!-- worldline:value cov.125.saves.dead_m -->9<!-- /worldline:value --> dead methods
  (`ChunkLoader#<init>()`, `CompressedStreamTools#<init>()`, `RegionFileCache#<init>()`, 3
  overridden-away `SaveFormatOld` methods, 2 overridden-away `SaveHandler` methods, and unused
  `WorldInfo(WorldInfo)`) move branch coverage from **<!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches.ratio_pct -->518 / 562 (92.2%)<!-- /worldline:value -->** raw to
  **<!-- worldline:value cov.125.saves.reach_branches -->518 / 529<!-- /worldline:value --> (<!-- worldline:value cov.125.saves.reach_branches.pct -->97.9%<!-- /worldline:value -->, <!-- worldline:value cov.125.saves.reach_branches_pp -->+5.7pp<!-- /worldline:value -->)** reachable.

## Branch account: tested, dead or listed (Beta 1.7.3)

Every branch of the two official Beta 1.7.3 JARs is counted once. It is **tested** (a frozen case
runs it), **dead** (a row of `unreachable.tsv` proves that nothing can run it), or **listed** in
`census/unreachable/untested.tsv` with a category and a reason. `UntestedLedgerCheck` runs in the
gate and fails when the three parts do not add up to the JAR's total. So no branch can go missing
from the account in silence.

A listed branch is **not** tested. Only "tested" says that the behaviour was compared with the
official game.

| Part | Branches | Tested | Of these, only by a direct call | Dead | Listed | Tested, of reachable |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Dedicated server | <!-- worldline:value account.b173.server.total -->12,653<!-- /worldline:value --> | <!-- worldline:value account.b173.server.tested -->11,658<!-- /worldline:value --> | <!-- worldline:value account.b173.server.called -->257<!-- /worldline:value --> | <!-- worldline:value account.b173.server.dead -->994<!-- /worldline:value --> | <!-- worldline:value account.b173.server.listed -->1<!-- /worldline:value --> | **<!-- worldline:value account.b173.server.tested_pct -->100.0%<!-- /worldline:value -->** |
| Client, game code | <!-- worldline:value account.b173.client.total -->18,030<!-- /worldline:value --> | <!-- worldline:value account.b173.client.tested -->17,240<!-- /worldline:value --> | <!-- worldline:value account.b173.client.called -->740<!-- /worldline:value --> | <!-- worldline:value account.b173.client.dead -->785<!-- /worldline:value --> | <!-- worldline:value account.b173.client.listed -->0<!-- /worldline:value --> | **<!-- worldline:value account.b173.client.tested_pct -->100.0%<!-- /worldline:value -->** |
| Client, bundled libraries | <!-- worldline:value account.b173.library.total -->3,469<!-- /worldline:value --> | <!-- worldline:value account.b173.library.tested -->126<!-- /worldline:value --> | <!-- worldline:value account.b173.library.called -->0<!-- /worldline:value --> | <!-- worldline:value account.b173.library.dead -->5<!-- /worldline:value --> | <!-- worldline:value account.b173.library.listed -->3,338<!-- /worldline:value --> | **<!-- worldline:value account.b173.library.tested_pct -->3.6%<!-- /worldline:value -->** |

The client game code has <!-- worldline:value account.b173.client.copies -->5<!-- /worldline:value --> more branches in repeated `finally` blocks, which JaCoCo
counts once. In the server and in the client's game code no branch is left without a test or a proof. The one
listed server branch does run, as its row says.

**What "only by a direct call" means.** Some branches check again what every caller already ensures,
or belong to the other program. No play, save or network fault reaches them, and no rule proves them dead.
For <!-- worldline:value account.b173.server.called -->257<!-- /worldline:value --> branches of the server and <!-- worldline:value account.b173.client.called -->740<!-- /worldline:value --> of the client, a case
calls the game's own method over a state made for that branch. The official and the mapped game must give
the same results and leave the same state. Such a test says what the method does. It does not say that
a player can get there. [Forced states](forced-states.md#calls-over-made-up-states) tells how.

| Category | Server | Client | Meaning |
| --- | ---: | ---: | --- |
| `library` | 0 | <!-- worldline:value account.b173.library.library -->3,338<!-- /worldline:value --> | Sound, Ogg Vorbis and JSON libraries inside the client JAR. They are not Minecraft's own code, and no test aims at them |
| `witnessed` | <!-- worldline:value account.b173.server.witnessed -->1<!-- /worldline:value --> | <!-- worldline:value account.b173.client.witnessed -->0<!-- /worldline:value --> | A frozen case runs it and its trace shows it. JaCoCo cannot record it: the block ends in an exception or in the exit of the program before the next probe |
| `rare-state` | <!-- worldline:value account.b173.server.rare_state -->0<!-- /worldline:value --> | <!-- worldline:value account.b173.client.rare_state -->0<!-- /worldline:value --> | **Known gap**: no proof and no case. A player may reach it |

The categories `guard`, `border`, `other-side`, `crafted-save`, `host-fault` and `real-window` have no rows now. A
new case set or game version may need them again: `guard` is a second check of what the callers ensure, `border`
lies past x or z 32,000,000 or outside layers 0 to 127, `other-side` is shared code that only the other
program runs, `crafted-save` needs a save the game does not write, `host-fault` needs a disk,
network, clock or memory fault, and `real-window` needs a display, a sound device or the login server.

Rules for `untested.tsv`:

- A reason other than `rare-state` comes from reading the code. It is not a mechanical proof. A claim
  that a tool can prove belongs in `unreachable.tsv`.
- When in doubt, the row is `rare-state`.
- A row names a method and its branches as `pc:index`. Index 0 falls through (a switch: its default).
  Index 1 and up jumps. A bundled library has one row per class, with `*`.
- "Tested" joins the coverage of the server lockstep, save and external-server protocol cases, and of the
  headless client, connect and render cases. Each ran on the official JAR under JaCoCo 0.8.12.
- A harness can force a branch that `unreachable.tsv` proves dead in the game. It counts as dead. JaCoCo still
  reports it as covered, so `census/unreachable/forced.tsv` holds the forced methods and branches of each class,
  and every "reachable" number leaves them out.

A new case that runs a listed branch does not break the gate. Lower the row's count and raise `tested`
in `census/unreachable/account.tsv` in the same change.

## Regeneration and verification

```bash
# Re-verify schema and bytecode proofs against all present official JARs (runs inside Gate.java)
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck

# Require all four official JARs to be present
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck --strict

# Regenerate census/unreachable/unreachable.tsv from local/artifacts/ + mappings.tiny
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck --generate

# Check the branch account (runs inside Gate.java)
java -Xmx1g -cp .worldline/gate/classes UntestedLedgerCheck
```
