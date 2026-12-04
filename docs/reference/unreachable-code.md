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
`UnreachableWrappedIfaceProofs`, `UnreachableWrappedIfaceStepper`, and
`UnreachableButtonListProofs` prove each row purely from official `.class` files:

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

`UnreachableLedgerCheck` fails closed if any row in `unreachable.tsv` cannot be re-proved against
the official JAR bytecode, if any row's dead method/branch counts disagree with the bytecode, or
if the ledger drifts from the analyzer output.

## Ledger summary (<!-- worldline:value unreachable.rows -->1,747<!-- /worldline:value --> rows across 4 official JARs)

### Totals by game and side

| Game | Side | Ledger rows | Dead classes | Dead methods (rows) | Dead branch guards (rows) | Dead handlers (rows) | Nonterm guards (rows) | Total dead methods | Total dead branches | Nonterm branches |
| --- | --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| `b1.7.3` | `server` | <!-- worldline:value unreachable.b173.server.rows -->390<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.classes -->5<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.methods_rows -->110<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.branches_rows -->267<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.handlers_rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.nonterm_rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.dead_methods -->137<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.dead_branches -->815<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.server.nonterm_branches -->4<!-- /worldline:value --> |
| `b1.7.3` | `client` | <!-- worldline:value unreachable.b173.client.rows -->334<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.classes -->7<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.methods_rows -->132<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.branches_rows -->191<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.handlers_rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.nonterm_rows -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.dead_methods -->169<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.dead_branches -->581<!-- /worldline:value --> | <!-- worldline:value unreachable.b173.client.nonterm_branches -->0<!-- /worldline:value --> |
| `1.2.5` | `server` | <!-- worldline:value unreachable.125.server.rows -->579<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.classes -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.methods_rows -->151<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.branches_rows -->422<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.handlers_rows -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.nonterm_rows -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.dead_methods -->168<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.dead_branches -->910<!-- /worldline:value --> | <!-- worldline:value unreachable.125.server.nonterm_branches -->0<!-- /worldline:value --> |
| `1.2.5` | `client` | <!-- worldline:value unreachable.125.client.rows -->444<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.classes -->6<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.methods_rows -->154<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.branches_rows -->281<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.handlers_rows -->3<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.nonterm_rows -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.dead_methods -->179<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.dead_branches -->503<!-- /worldline:value --> | <!-- worldline:value unreachable.125.client.nonterm_branches -->0<!-- /worldline:value --> |
| **Total** | **4 JARs** | **<!-- worldline:value unreachable.rows -->1,747<!-- /worldline:value -->** | **<!-- worldline:value unreachable.classes -->21<!-- /worldline:value -->** | **<!-- worldline:value unreachable.methods_rows -->547<!-- /worldline:value -->** | **<!-- worldline:value unreachable.branches_rows -->1,161<!-- /worldline:value -->** | **<!-- worldline:value unreachable.handlers_rows -->14<!-- /worldline:value -->** | **<!-- worldline:value unreachable.nonterm_rows -->4<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_methods -->653<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_branches -->2,809<!-- /worldline:value -->** | **<!-- worldline:value unreachable.nonterm_branches -->4<!-- /worldline:value -->** |

### Totals by proof category

| Proof category | Rows | Dead methods | Dead branches | Nonterm branches |
| --- | ---: | ---: | ---: | ---: |
| `dead-branch:const-field-zero` | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.rows -->403<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.dead_branches -->591<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-zero.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-method:rta-zero-callers` | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.rows -->339<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.dead_methods -->339<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.dead_branches -->600<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.rta-zero-callers.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-method:overridden-away` | <!-- worldline:value unreachable.proof.dead-method.overridden-away.rows -->208<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.overridden-away.dead_methods -->208<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.overridden-away.dead_branches -->30<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-method.overridden-away.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:nonnull-ref` | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.rows -->141<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.dead_branches -->141<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-ref.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:int-range` | <!-- worldline:value unreachable.proof.dead-branch.int-range.rows -->112<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-range.dead_branches -->128<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-call-ret` | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.rows -->92<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.dead_branches -->94<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-ret.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-call-arg` | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.rows -->83<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.dead_branches -->105<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-call-arg.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-field-init` | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.rows -->62<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.dead_branches -->118<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-field-init.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:bitmask-range` | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.rows -->45<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.dead_branches -->45<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:nonnull-field` | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.rows -->44<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.dead_branches -->56<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.nonnull-field.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:double-bound` | <!-- worldline:value unreachable.proof.dead-branch.double-bound.rows -->22<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.double-bound.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.double-bound.dead_branches -->22<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.double-bound.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:byte-array-value-set` | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.rows -->20<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.dead_branches -->36<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.byte-array-value-set.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-list-id` | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.rows -->20<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.dead_branches -->20<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-list-id.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-class:rta-unreachable` | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.rows -->20<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.dead_methods -->101<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.dead_branches -->674<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.rta-unreachable.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:dead-instanceof` | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.rows -->17<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.dead_branches -->17<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.dead-instanceof.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-handler:unthrowable-catch` | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.rows -->14<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.dead_branches -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-handler.unthrowable-catch.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:call-arg-range` | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.rows -->12<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.dead_branches -->12<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.call-arg-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-ref-field` | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.rows -->12<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.dead_branches -->12<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-ref-field.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:arg-type` | <!-- worldline:value unreachable.proof.dead-branch.arg-type.rows -->9<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.arg-type.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.arg-type.dead_branches -->19<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.arg-type.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-nextint-range` | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.rows -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.dead_branches -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-nextint1` | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.rows -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.dead_branches -->8<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-nextint1.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:bitmask-switch` | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.rows -->6<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.dead_branches -->6<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.bitmask-switch.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-size-buffer` | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.rows -->6<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.dead_branches -->6<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-size-buffer.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:implied-can-place` | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.dead_branches -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.implied-can-place.nonterm_branches -->0<!-- /worldline:value --> |
| `nonterm-branch:border-light-loop` | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.rows -->4<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.dead_branches -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.nonterm-branch.border-light-loop.nonterm_branches -->4<!-- /worldline:value --> |
| `dead-branch:fresh-single-use-zero` | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.rows -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.dead_branches -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.fresh-single-use-zero.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:int-field-range` | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.rows -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.dead_branches -->14<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.int-field-range.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:load-excl-field` | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.rows -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.dead_branches -->10<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.load-excl-field.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-branch:const-factory-arg` | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.rows -->1<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.dead_methods -->0<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.dead_branches -->1<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-branch.const-factory-arg.nonterm_branches -->0<!-- /worldline:value --> |
| `dead-class:const-factory-arg` | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.rows -->1<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.dead_methods -->5<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.dead_branches -->2<!-- /worldline:value --> | <!-- worldline:value unreachable.proof.dead-class.const-factory-arg.nonterm_branches -->0<!-- /worldline:value --> |
| **Total** | **<!-- worldline:value unreachable.rows -->1,747<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_methods -->653<!-- /worldline:value -->** | **<!-- worldline:value unreachable.dead_branches -->2,809<!-- /worldline:value -->** | **<!-- worldline:value unreachable.nonterm_branches -->4<!-- /worldline:value -->** |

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
against both committed per-class TSVs (`tools/harness/lockstep/evidence/coverage.tsv` and
`evidence/1.2.5/vanilla/server-simulation/coverage.tsv`) produces 0 conflicts (no covered method
or branch in any class is ever marked dead or non-terminating). The per-domain tables below record
the committed 1,640-row domain snapshot prior to rule 17; the ledger summary tables above reflect
all <!-- worldline:value unreachable.rows -->1,747<!-- /worldline:value --> current rows.

### Cross-domain summary

| Game | Domain (committed source) | Raw branches | Dead B | Nonterm B | Reachable branches | Delta | Raw methods | Dead M | Reachable methods | Delta |
| --- | --- | --- | ---: | ---: | --- | ---: | --- | ---: | --- | ---: |
| `b1.7.3` | `server-simulation` (all server, `coverage.tsv`) | <!-- worldline:value cov.b173.server.all.raw_branches_pct -->10,059 / 12,653 (79.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.dead_b -->815<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_branches_pct -->10,059 / 11,838 (85.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_branches_pp -->+5.5pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.raw_methods_pct -->2,665 / 3,288 (81.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.dead_m -->137<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,665 / 3,151 (84.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.all.reach_methods_pp -->+3.5pp<!-- /worldline:value --> |
| `b1.7.3` | `server-simulation` (simulation subset, `coverage.tsv`) | <!-- worldline:value cov.b173.server.sim.raw_branches_pct -->7,673 / 8,879 (86.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.dead_b -->499<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_branches_pct -->7,673 / 8,380 (91.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_branches_pp -->+5.2pp<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.raw_methods_pct -->1,639 / 1,833 (89.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.dead_m -->78<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,639 / 1,755 (93.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.sim.reach_methods_pp -->+4.0pp<!-- /worldline:value --> |
| `b1.7.3` | `worldgen` (<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> classes, standalone, [worldgen](worldgen.md)) | <!-- worldline:value cov.b173.worldgen.all42_raw_branches_pct -->1,400 / 1,614 (86.7%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.worldgen.dead_b -->187<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.worldgen.reach_branches_pct -->1,400 / 1,427 (98.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.worldgen.reach_pp_all42 -->+11.4pp<!-- /worldline:value --> | n/a | 14 | n/a | n/a |
| `b1.7.3` | `worldgen` (<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> classes, union w/ server-sim, [worldgen](worldgen.md)) | `1,407 / 1,614` (87.2%) | <!-- worldline:value cov.b173.worldgen.dead_b -->187<!-- /worldline:value --> | 0 | `1,407 / 1,427` (98.6%) | +11.4pp | n/a | 14 | n/a | n/a |
| `b1.7.3` | `saves` (32 classes, <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases, [saves](saves.md)) | <!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.ratio_pct -->354 / 408 (86.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.saves.dead_b -->45<!-- /worldline:value --> | 0 | <!-- worldline:value cov.b173.saves.reach_branches_pct -->354 / 363 (97.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.saves.reach_branches_pp -->+10.7pp<!-- /worldline:value --> | n/a | <!-- worldline:value cov.b173.saves.dead_m -->15<!-- /worldline:value --> | n/a | n/a |
| `b1.7.3` | `rendering` (<!-- worldline:value render.b173.classes -->143<!-- /worldline:value --> classes, [rendering](rendering.md)) | `2,438 / 4,150` (58.7%) | 69 | 0 | `2,438 / 4,081` (59.7%) | +1.0pp | n/a | 18 | n/a | n/a |
| `b1.7.3` | `client-simulation` (`logic` 406 cls, [client simulation](client-simulation.md)) | `9,146 / 14,138` (64.7%) | 327 | 0 | `9,146 / 13,811` (66.2%) | +1.5pp | `2,364 / 3,370` (70.1%) | 74 | `2,364 / 3,296` (71.7%) | +1.6pp |
| `b1.7.3` | `client-simulation` (all 717 cls, [client simulation](client-simulation.md)) | `10,846 / 21,493` (50.5%) | 403 | 0 | `10,846 / 21,090` (51.4%) | +0.9pp | `2,729 / 5,518` (49.5%) | 144 | `2,729 / 5,374` (50.8%) | +1.3pp |
| `1.2.5` | `server-simulation` (all server, `coverage.tsv`) | <!-- worldline:value cov.125.server.all.raw_branches_pct -->15,990 / 21,067 (75.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.dead_b -->910<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_branches_pct -->15,990 / 20,157 (79.3%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_branches_pp -->+3.4pp<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.raw_methods_pct -->4,490 / 5,587 (80.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.dead_m -->168<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_methods_pct -->4,490 / 5,419 (82.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.all.reach_methods_pp -->+2.5pp<!-- /worldline:value --> |
| `1.2.5` | `server-simulation` (simulation subset, `coverage.tsv`) | <!-- worldline:value cov.125.server.sim.raw_branches_pct -->12,537 / 15,339 (81.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.dead_b -->690<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_branches_pct -->12,537 / 14,649 (85.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_branches_pp -->+3.9pp<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.raw_methods_pct -->3,031 / 3,463 (87.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.dead_m -->111<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_methods_pct -->3,031 / 3,352 (90.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.sim.reach_methods_pp -->+2.9pp<!-- /worldline:value --> |
| `1.2.5` | `worldgen` (<!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes, [worldgen](worldgen.md)) | <!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.branches.ratio_pct -->3,802 / 4,173 (91.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.worldgen.dead_b -->88<!-- /worldline:value --> | 0 | <!-- worldline:value cov.125.worldgen.reach_branches_pct -->3,802 / 4,085 (93.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.worldgen.reach_branches_pp -->+2.0pp<!-- /worldline:value --> | n/a | 13 | n/a | n/a |
| `1.2.5` | `saves` (34 classes, <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases, [saves](saves.md)) | <!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches.ratio_pct -->518 / 562 (92.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.saves.dead_b -->29<!-- /worldline:value --> | 0 | <!-- worldline:value cov.125.saves.reach_branches_pct -->518 / 533 (97.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.saves.reach_branches_pp -->+5.0pp<!-- /worldline:value --> | n/a | <!-- worldline:value cov.125.saves.dead_m -->9<!-- /worldline:value --> | n/a | n/a |

If the <!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value --> `nonterm-branch` guards in `World.canExistingBlockSeeTheSky` are also excluded from
terminating-run denominators on `b1.7.3` `server-simulation`, terminating-reachable coverage is
<!-- worldline:value cov.b173.server.all.term_reach_branches_pct -->10,059 / 11,834 (85.0%)<!-- /worldline:value --> all-server and <!-- worldline:value cov.b173.server.sim.term_reach_branches_pct -->7,673 / 8,376 (91.6%)<!-- /worldline:value --> over the 44-run simulation subset
(`7,771 / 8,377` = 92.8% over 51 runs; `7,825 / 8,377` = 93.4% over 59 runs).

Domains without committed JaCoCo totals (`1.2.5` rendering, `protocol`, and
`wire`) have no raw denominator committed in those domain PINs; their dead methods and branches are already indexed
in `unreachable.tsv` for future coverage runs.

### Beta 1.7.3 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Nonterm B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | ---: | --- |
| `block` | <!-- worldline:value cov.b173.server.bucket.block.raw_methods_pct -->643 / 726 (88.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.dead_m -->24<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.reach_methods_pct -->643 / 702 (91.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.raw_branches_pct -->2,503 / 2,929 (85.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.dead_b -->224<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.block.reach_branches_pct -->2,503 / 2,705 (92.5%)<!-- /worldline:value --> |
| `chunk` | <!-- worldline:value cov.b173.server.bucket.chunk.raw_methods_pct -->199 / 242 (82.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.dead_m -->14<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.reach_methods_pct -->199 / 228 (87.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.raw_branches_pct -->1,673 / 1,798 (93.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.dead_b -->54<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.chunk.reach_branches_pct -->1,673 / 1,744 (95.9%)<!-- /worldline:value --> |
| `entity` | <!-- worldline:value cov.b173.server.bucket.entity.raw_methods_pct -->572 / 627 (91.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.dead_m -->31<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.reach_methods_pct -->572 / 596 (96.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.raw_branches_pct -->2,280 / 2,714 (84.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.dead_b -->202<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.entity.reach_branches_pct -->2,280 / 2,512 (90.8%)<!-- /worldline:value --> |
| `spawner` | <!-- worldline:value cov.b173.server.bucket.spawner.raw_methods_pct -->7 / 8 (87.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.dead_m -->1<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.reach_methods_pct -->7 / 7 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.raw_branches_pct -->91 / 114 (79.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.spawner.reach_branches_pct -->91 / 114 (79.8%)<!-- /worldline:value --> |
| `world` | <!-- worldline:value cov.b173.server.bucket.world.raw_methods_pct -->218 / 230 (94.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.dead_m -->8<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.reach_methods_pct -->218 / 222 (98.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.raw_branches_pct -->1,126 / 1,324 (85.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.dead_b -->19<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.nonterm_b -->4<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.world.reach_branches_pct -->1,126 / 1,305 (86.3%)<!-- /worldline:value --> |
| **SIMULATION** | **<!-- worldline:value cov.b173.server.sim.raw_methods_pct -->1,639 / 1,833 (89.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.dead_m -->78<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.reach_methods_pct -->1,639 / 1,755 (93.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.raw_branches_pct -->7,673 / 8,879 (86.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.dead_b -->499<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.sim.reach_branches_pct -->7,673 / 8,380 (91.6%)<!-- /worldline:value -->** |
| `items` | <!-- worldline:value cov.b173.server.bucket.items.raw_methods_pct -->387 / 423 (91.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.dead_m -->3<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.reach_methods_pct -->387 / 420 (92.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.raw_branches_pct -->1,013 / 1,466 (69.1%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.dead_b -->24<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.items.reach_branches_pct -->1,013 / 1,442 (70.2%)<!-- /worldline:value --> |
| `other` | <!-- worldline:value cov.b173.server.bucket.other.raw_methods_pct -->117 / 134 (87.3%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.dead_m -->9<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.reach_methods_pct -->117 / 125 (93.6%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.raw_branches_pct -->485 / 586 (82.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.dead_b -->14<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.other.reach_branches_pct -->485 / 572 (84.8%)<!-- /worldline:value --> |
| `server` | <!-- worldline:value cov.b173.server.bucket.server.raw_methods_pct -->99 / 114 (86.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.reach_methods_pct -->99 / 114 (86.8%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.raw_branches_pct -->517 / 614 (84.2%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.server.reach_branches_pct -->517 / 614 (84.2%)<!-- /worldline:value --> |
| `excluded` | <!-- worldline:value cov.b173.server.bucket.excluded.raw_methods_pct -->423 / 784 (54.0%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.dead_m -->47<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.reach_methods_pct -->423 / 737 (57.4%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.raw_branches_pct -->371 / 1,108 (33.5%)<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.dead_b -->278<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.nonterm_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.b173.server.bucket.excluded.reach_branches_pct -->371 / 830 (44.7%)<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.b173.server.all.raw_methods_pct -->2,665 / 3,288 (81.1%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.dead_m -->137<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.reach_methods_pct -->2,665 / 3,151 (84.6%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.raw_branches_pct -->10,059 / 12,653 (79.5%)<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.dead_b -->815<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.nonterm_b -->4<!-- /worldline:value -->** | **<!-- worldline:value cov.b173.server.all.reach_branches_pct -->10,059 / 11,838 (85.0%)<!-- /worldline:value -->** |

Excluding the <!-- worldline:value cov.b173.server.bucket.world.nonterm_b -->4<!-- /worldline:value --> `nonterm-branch` guards in `world` gives <!-- worldline:value cov.b173.server.bucket.world.term_reach_branches_pct -->1,126 / 1,301 (86.5%)<!-- /worldline:value --> for `world`,
<!-- worldline:value cov.b173.server.sim.term_reach_branches_pct -->7,673 / 8,376 (91.6%)<!-- /worldline:value --> for `SIMULATION`, and <!-- worldline:value cov.b173.server.all.term_reach_branches_pct -->10,059 / 11,834 (85.0%)<!-- /worldline:value --> for `ALL`.

### Minecraft 1.2.5 `server-simulation` per-bucket breakdown (`coverage.tsv`)

| Bucket | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | --- | ---: | --- | --- | ---: | --- |
| `block` | <!-- worldline:value cov.125.server.bucket.block.raw_methods_pct -->821 / 970 (84.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.dead_m -->44<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.reach_methods_pct -->821 / 926 (88.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.raw_branches_pct -->3,070 / 4,004 (76.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.dead_b -->325<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.block.reach_branches_pct -->3,070 / 3,679 (83.4%)<!-- /worldline:value --> |
| `chunk` | <!-- worldline:value cov.125.server.bucket.chunk.raw_methods_pct -->663 / 740 (89.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.dead_m -->18<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.reach_methods_pct -->663 / 722 (91.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.raw_branches_pct -->4,219 / 4,691 (89.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.dead_b -->102<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.chunk.reach_branches_pct -->4,219 / 4,589 (91.9%)<!-- /worldline:value --> |
| `entity` | <!-- worldline:value cov.125.server.bucket.entity.raw_methods_pct -->1,225 / 1,407 (87.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.dead_m -->42<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.reach_methods_pct -->1,225 / 1,365 (89.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.raw_branches_pct -->3,771 / 4,834 (78.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.dead_b -->241<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.entity.reach_branches_pct -->3,771 / 4,593 (82.1%)<!-- /worldline:value --> |
| `spawner` | <!-- worldline:value cov.125.server.bucket.spawner.raw_methods_pct -->7 / 8 (87.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.dead_m -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.reach_methods_pct -->7 / 7 (100.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.raw_branches_pct -->105 / 110 (95.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.dead_b -->1<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.spawner.reach_branches_pct -->105 / 109 (96.3%)<!-- /worldline:value --> |
| `world` | <!-- worldline:value cov.125.server.bucket.world.raw_methods_pct -->315 / 338 (93.2%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.dead_m -->6<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.reach_methods_pct -->315 / 332 (94.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.raw_branches_pct -->1,372 / 1,700 (80.7%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.dead_b -->21<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.world.reach_branches_pct -->1,372 / 1,679 (81.7%)<!-- /worldline:value --> |
| **SIMULATION** | **<!-- worldline:value cov.125.server.sim.raw_methods_pct -->3,031 / 3,463 (87.5%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.dead_m -->111<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.reach_methods_pct -->3,031 / 3,352 (90.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.raw_branches_pct -->12,537 / 15,339 (81.7%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.dead_b -->690<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.sim.reach_branches_pct -->12,537 / 14,649 (85.6%)<!-- /worldline:value -->** |
| `items` | <!-- worldline:value cov.125.server.bucket.items.raw_methods_pct -->527 / 620 (85.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.dead_m -->6<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.reach_methods_pct -->527 / 614 (85.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.raw_branches_pct -->1,530 / 2,396 (63.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.dead_b -->74<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.items.reach_branches_pct -->1,530 / 2,322 (65.9%)<!-- /worldline:value --> |
| `other` | <!-- worldline:value cov.125.server.bucket.other.raw_methods_pct -->307 / 366 (83.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.dead_m -->19<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.reach_methods_pct -->307 / 347 (88.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.raw_branches_pct -->752 / 1,116 (67.4%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.dead_b -->28<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.other.reach_branches_pct -->752 / 1,088 (69.1%)<!-- /worldline:value --> |
| `server` | <!-- worldline:value cov.125.server.bucket.server.raw_methods_pct -->109 / 124 (87.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.dead_m -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.reach_methods_pct -->109 / 124 (87.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.raw_branches_pct -->630 / 778 (81.0%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.dead_b -->0<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.server.reach_branches_pct -->630 / 778 (81.0%)<!-- /worldline:value --> |
| `excluded` | <!-- worldline:value cov.125.server.bucket.excluded.raw_methods_pct -->516 / 1,014 (50.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.dead_m -->32<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.reach_methods_pct -->516 / 982 (52.5%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.raw_branches_pct -->541 / 1,438 (37.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.dead_b -->118<!-- /worldline:value --> | <!-- worldline:value cov.125.server.bucket.excluded.reach_branches_pct -->541 / 1,320 (41.0%)<!-- /worldline:value --> |
| **ALL** | **<!-- worldline:value cov.125.server.all.raw_methods_pct -->4,490 / 5,587 (80.4%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.dead_m -->168<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.reach_methods_pct -->4,490 / 5,419 (82.9%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.raw_branches_pct -->15,990 / 21,067 (75.9%)<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.dead_b -->910<!-- /worldline:value -->** | **<!-- worldline:value cov.125.server.all.reach_branches_pct -->15,990 / 20,157 (79.3%)<!-- /worldline:value -->** |

### Beta 1.7.3 `rendering` per-category breakdown ([rendering](rendering.md))

| Category | Classes | Raw branches | Dead B | Reachable branches | Dead M |
| --- | ---: | --- | ---: | --- | ---: |
| `core-render` | <!-- worldline:value cov.b173.render.cat.core-render.classes -->25<!-- /worldline:value --> | `1,477 / 2,300` (64.2%) | 54 | `1,477 / 2,246` (65.8%) | 7 |
| `entity-render` | <!-- worldline:value cov.b173.render.cat.entity-render.classes -->27<!-- /worldline:value --> | `227 / 342` (66.4%) | 0 | `227 / 342` (66.4%) | 0 |
| `tile-render` | <!-- worldline:value cov.b173.render.cat.tile-render.classes -->5<!-- /worldline:value --> | `37 / 52` (71.2%) | 0 | `37 / 52` (71.2%) | 0 |
| `models` | <!-- worldline:value cov.b173.render.cat.models.classes -->23<!-- /worldline:value --> | `82 / 110` (74.5%) | 5 | `82 / 105` (78.1%) | 3 |
| `textures` | <!-- worldline:value cov.b173.render.cat.textures.classes -->13<!-- /worldline:value --> | `203 / 236` (86.0%) | 0 | `203 / 236` (86.0%) | 3 |
| `gui-screens` | <!-- worldline:value cov.b173.render.cat.gui-screens.classes -->30<!-- /worldline:value --> | `128 / 520` (24.6%) | 3 | `128 / 517` (24.8%) | 4 |
| `hud-widgets` | <!-- worldline:value cov.b173.render.cat.hud-widgets.classes -->16<!-- /worldline:value --> | `176 / 464` (37.9%) | 7 | `176 / 457` (38.5%) | 0 |
| `settings` | <!-- worldline:value cov.b173.render.cat.settings.classes -->4<!-- /worldline:value --> | `108 / 126` (85.7%) | 0 | `108 / 126` (85.7%) | 1 |
| **TOTAL** | **<!-- worldline:value render.b173.classes -->143<!-- /worldline:value -->** | **`2,438 / 4,150` (58.7%)** | **69** | **`2,438 / 4,081` (59.7%)** | **18** |

### Beta 1.7.3 `client-simulation` per-category breakdown ([client simulation](client-simulation.md))

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | 406 | `2,364 / 3,370` (70.1%) | 74 | `2,364 / 3,296` (71.7%) | `9,146 / 14,138` (64.7%) | 327 | `9,146 / 13,811` (66.2%) |
| `render` | 104 | `319 / 509` (62.7%) | 16 | `319 / 493` (64.7%) | `1,613 / 2,896` (55.7%) | 55 | `1,613 / 2,841` (56.8%) |
| `gl` | 17 | `13 / 79` (16.5%) | 5 | `13 / 74` (17.6%) | `3 / 188` (1.6%) | 6 | `3 / 182` (1.6%) |
| `sound` | 71 | `1 / 783` (0.1%) | 0 | `1 / 783` (0.1%) | `0 / 3,281` (0.0%) | 0 | `0 / 3,281` (0.0%) |
| `network` | 75 | `0 / 518` (0.0%) | 44 | `0 / 474` (0.0%) | `0 / 550` (0.0%) | 10 | `0 / 540` (0.0%) |
| `library` | 44 | `32 / 259` (12.4%) | 5 | `32 / 254` (12.6%) | `84 / 440` (19.1%) | 5 | `84 / 435` (19.3%) |
| **TOTAL** | **717** | **`2,729 / 5,518` (49.5%)** | **144** | **`2,729 / 5,374` (50.8%)** | **`10,846 / 21,493` (50.5%)** | **403** | **`10,846 / 21,090` (51.4%)** |

Over the full JaCoCo `report.xml` (`417` `logic` classes), `logic` branch coverage moves from
`9,225 / 14,220` (64.9%) to `9,225 / 13,893` (66.4%, `+1.5pp`).

### Minecraft 1.2.5 `client-simulation` per-category breakdown ([client simulation](client-simulation.md))

| Category | Classes | Raw methods | Dead M | Reachable methods | Raw branches | Dead B | Reachable branches |
| --- | ---: | --- | ---: | --- | --- | ---: | --- |
| `logic` | 694 | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.methods.ratio_pct -->4,866 / 5,741 (84.8%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.dead_m -->91<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.reach_methods_pct -->4,866 / 5,650 (86.1%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.logic.branches.ratio_pct -->17,459 / 23,886 (73.1%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.dead_b -->400<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.logic.reach_branches_pct -->17,459 / 23,486 (74.3%)<!-- /worldline:value --> |
| `network` | 89 | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.methods.ratio_pct -->463 / 656 (70.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.dead_m -->54<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.reach_methods_pct -->463 / 602 (76.9%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.network.branches.ratio_pct -->454 / 843 (53.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.dead_b -->21<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.network.reach_branches_pct -->454 / 822 (55.2%)<!-- /worldline:value --> |
| `render` | 150 | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.methods.ratio_pct -->673 / 743 (90.6%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.dead_m -->22<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.reach_methods_pct -->673 / 721 (93.3%)<!-- /worldline:value --> | <!-- worldline:value pin.125.vanilla.client-simulation.cov.official.render.branches.ratio_pct -->3,002 / 3,905 (76.9%)<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.dead_b -->70<!-- /worldline:value --> | <!-- worldline:value cov.125.client.cat.render.reach_branches_pct -->3,002 / 3,835 (78.3%)<!-- /worldline:value --> |
| `gl` | 21 | `21 / 94` (22.3%) | <!-- worldline:value cov.125.client.cat.gl.dead_m -->7<!-- /worldline:value --> | `21 / 87` (24.1%) | `11 / 218` (5.0%) | <!-- worldline:value cov.125.client.cat.gl.dead_b -->7<!-- /worldline:value --> | `11 / 211` (5.2%) |
| `sound` | 80 | `3 / 914` (0.3%) | <!-- worldline:value cov.125.client.cat.sound.dead_m -->0<!-- /worldline:value --> | `3 / 914` (0.3%) | `0 / 4,174` (0.0%) | <!-- worldline:value cov.125.client.cat.sound.dead_b -->0<!-- /worldline:value --> | `0 / 4,174` (0.0%) |
| `library` | 42 | `0 / 208` (0.0%) | <!-- worldline:value cov.125.client.cat.library.dead_m -->5<!-- /worldline:value --> | `0 / 203` (0.0%) | `0 / 202` (0.0%) | <!-- worldline:value cov.125.client.cat.library.dead_b -->5<!-- /worldline:value --> | `0 / 197` (0.0%) |
| **TOTAL** | **1,076** | **`6,026 / 8,356` (72.1%)** | **<!-- worldline:value unreachable.125.client.dead_methods -->179<!-- /worldline:value -->** | **`6,026 / 8,178` (73.7%)** | **`20,926 / 33,228` (63.0%)** | **<!-- worldline:value unreachable.125.client.dead_branches -->503<!-- /worldline:value -->** | **`20,926 / 32,769` (63.9%)** |

### Worldgen (`b1.7.3` & `1.2.5`, [worldgen](worldgen.md)) and saves (`b1.7.3` & `1.2.5`, [saves](saves.md))

- **Beta 1.7.3 `worldgen` (<!-- worldline:value worldgen.b173.classes -->42<!-- /worldline:value --> classes):** <!-- worldline:value cov.b173.worldgen.dead_b -->187<!-- /worldline:value --> dead branches (`ChunkProviderSky` 144,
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
  from **<!-- worldline:value cov.b173.worldgen.all42_raw_branches_pct -->1,400 / 1,614 (86.7%)<!-- /worldline:value -->** raw to **<!-- worldline:value cov.b173.worldgen.reach_branches_pct -->1,400 / 1,427 (98.1%)<!-- /worldline:value --> (<!-- worldline:value cov.b173.worldgen.reach_pp_all42 -->+11.4pp<!-- /worldline:value -->)** reachable, and
  `terrain ∪ server-simulation` union branch coverage from **`1,407 / 1,614` (87.2%)** raw to
  **`1,407 / 1,427` (98.6%, +11.4pp)** reachable.
- **Minecraft 1.2.5 `worldgen` (<!-- worldline:value worldgen.125.classes -->153<!-- /worldline:value --> classes):** <!-- worldline:value cov.125.worldgen.dead_b -->88<!-- /worldline:value --> dead branches (`ChunkProviderEnd` 11 via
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
  **<!-- worldline:value pin.125.vanilla.worldgen.cov.mapped.branches.ratio_pct -->3,802 / 4,173 (91.1%)<!-- /worldline:value -->** raw to **<!-- worldline:value cov.125.worldgen.reach_branches -->3,802 / 4,085<!-- /worldline:value --> (<!-- worldline:value cov.125.worldgen.reach_branches.pct -->93.1%<!-- /worldline:value -->, <!-- worldline:value cov.125.worldgen.reach_branches_pp -->+2.0pp<!-- /worldline:value -->)** reachable:
  - Chunk providers & `WorldType` (5 cls): `294 / 336` (87.5%) -> `294 / 316` (93.0%)
  - `GenLayer` biome pipeline & `IntCache` (17 cls): `372 / 380` (97.9%) -> `372 / 374` (99.5%) (`-1` dead method)
  - Biome definitions & decorators (21 cls): `132 / 178` (74.2%) -> `132 / 173` (76.3%)
  - Noise, caves & ravines (`MapGen*`, 12 cls): `408 / 454` (89.9%) -> `408 / 439` (92.9%) (`-2` dead methods)
  - Structures (68 cls): `1,365 / 1,521` (89.7%) -> `1,365 / 1,505` (90.7%) (`-10` dead methods)
  - `WorldGenerator` features (30 cls): `1,231 / 1,304` (94.4%) -> `1,231 / 1,278` (96.3%)
- **Beta 1.7.3 `saves` (32 classes, <!-- worldline:value saves.b173.cases -->27<!-- /worldline:value --> cases):** <!-- worldline:value cov.b173.saves.dead_b -->45<!-- /worldline:value --> dead branches (`ChunkLoader` 30 — `26` from
  dead methods plus `4` via `const-call-ret` on `NibbleArray.isValid()` and `nonnull-field` on
  `Chunk.heightMap`, `RegionFile` 6 via `bitmask-range` and `const-call-ret` on `outOfBounds`,
  `MapStorage` 5 via `nonnull-ref`, `PlayerNBTManager` 2) and <!-- worldline:value cov.b173.saves.dead_m -->15<!-- /worldline:value --> dead methods move branch
  coverage from **<!-- worldline:value pin.b173.vanilla.saves.cov.mapped.branches.ratio_pct -->354 / 408 (86.8%)<!-- /worldline:value -->** raw to **<!-- worldline:value cov.b173.saves.reach_branches -->354 / 363<!-- /worldline:value --> (<!-- worldline:value cov.b173.saves.reach_branches.pct -->97.5%<!-- /worldline:value -->, <!-- worldline:value cov.b173.saves.reach_branches_pp -->+10.7pp<!-- /worldline:value -->)** reachable.
- **Minecraft 1.2.5 `saves` (34 classes, <!-- worldline:value saves.125.cases -->29<!-- /worldline:value --> cases):** <!-- worldline:value cov.125.saves.dead_b -->29<!-- /worldline:value --> dead branches (`MapStorage` 5 via
  `nonnull-ref`, `NBTTagIntArray` 4 via `nonnull-field`, `RegionFile` 2 via `bitmask-range` on
  `outOfBounds`, `AnvilChunkLoader` 1 via `nonnull-ref`) and <!-- worldline:value cov.125.saves.dead_m -->9<!-- /worldline:value --> dead methods
  (`ChunkLoader#<init>()`, `CompressedStreamTools#<init>()`, `RegionFileCache#<init>()`, 3
  overridden-away `SaveFormatOld` methods, 2 overridden-away `SaveHandler` methods, and unused
  `WorldInfo(WorldInfo)`) move branch coverage from **<!-- worldline:value pin.125.vanilla.saves.cov.mapped.branches.ratio_pct -->518 / 562 (92.2%)<!-- /worldline:value -->** raw to
  **<!-- worldline:value cov.125.saves.reach_branches -->518 / 533<!-- /worldline:value --> (<!-- worldline:value cov.125.saves.reach_branches.pct -->97.2%<!-- /worldline:value -->, <!-- worldline:value cov.125.saves.reach_branches_pp -->+5.0pp<!-- /worldline:value -->)** reachable.

## Regeneration and verification

```bash
# Re-verify schema and bytecode proofs against all present official JARs (runs inside Gate.java)
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck

# Require all four official JARs to be present
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck --strict

# Regenerate tools/harness/subsystems/unreachable.tsv from local/artifacts/ + mappings.tiny
java -Xmx1g -cp .worldline/gate/classes UnreachableLedgerCheck --generate
```
