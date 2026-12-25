---
title: Recompile defects
description: Known bytecode divergences introduced when RetroMCP decompiles and recompiles official JARs.
status: stable
since: 2.0
---

# Recompile defects

The official Beta 1.7.3 JARs are the behavioral oracle. The RetroMCP-mapped build is a reading aid
produced by remapping (`RDInjector`), decompiling (Fernflower), and recompiling (`javac`). Any
instruction-level change introduced by that round-trip is a recompile defect, not a change in the
game.

## Confirmed defect: floating-point NaN-bias inversion

### Symptom and lockstep reproduction

In server lockstep, an explosion hitting a bare `EntityArrow` resting on a block face pushes the
arrow in the official JAR (`minecraft-b1.7.3-server.jar`) but leaves the arrow unmoved in the
RetroMCP-recompiled twin (`local/workspaces/b1.7.3/minecraft_server/bin`). Both twins are
deterministic on their own.

Minimal version-2 reproduction (`seed 17320110707`, `preload 196`, `mobs 0`, `anchor none`,
`nether 0`):

```text
@ 1 spawn 2 ~0 0 Arrow 0
@ 2 spawn 1 ~0 0 PrimedTnt 0
```

At tick 3 (immediately after `PrimedTnt` with `fuse=0` explodes):

- Official twin: `Arrow` at `(62.5, 67.0, 66.5)` gets velocity `motionX = 0x3fe8bc5631d6cd01`
  (`+0.7729903195780993`), `motionY = 0xbfda2935c765d002` (`-0.40876526329452656`).
- Recompiled twin: `Arrow` at `(62.5, 67.0, 66.5)` keeps `motionX = 0`,
  `motionY = 0xbf9eb851e0000000` (`-0.029999999329447746`).
- All destroyed blocks and spawned `Item` entities match byte-for-byte.

### Exact affected member and bisection

Single-method bytecode substitution from the official server JAR into the recompiled twin isolates
the divergence to a single method:

- Server: `net/minecraft/src/AxisAlignedBB.intersectsWith(Lnet/minecraft/src/AxisAlignedBB;)Z`
  (official `cz.a(Lcz;)Z`)
- Client: `net/minecraft/src/AxisAlignedBB.intersectsWith(Lnet/minecraft/src/AxisAlignedBB;)Z`
  (official `eq.a(Leq;)Z`)

Substituting only official `cz.a(Lcz;)Z` into the recompiled twin makes the 90-tick version-2
reproduction match the official trace byte-for-byte
(SHA-256 `fd6e3bf6f42dfa63fc109c82c1c017030a3ec45e2b6f9c8af513ee91d0530613`). Substituting any other
differing method of `AxisAlignedBB` (`isVecInXYZ`, `calculateXOffset`, `calculateYOffset`,
`calculateZOffset`, `func_706_a`, `isVecInYZ`, `isVecInXZ`, `isVecInXY`) still diverges at tick 3.

### Causal chain

1. **Tick 1–2**: `EntityArrow` spawns at `(62.5, 67.0, 66.5)` directly on top of the solid block at
   `(62, 66, 66)` with zero velocity. On tick 2, gravity sets `motionY = -0.03f`.
2. **Tick 3 (`EntityArrow.onUpdate`)**: Before `EntityTNTPrimed` ticks, `EntityArrow.onUpdate`
   raytraces from `(62.5, 67.0, 66.5)` to `(62.5, 66.97, 66.5)` via `World.func_28099_a`, hitting
   the top face of `(62, 66, 66)` at `hitVec = (62.5, 67.0, 66.5)`. Subtracting `pos` from `hitVec`
   yields zero velocity and `f1 = 0.0f`; the subsequent pullback divides `0.0 / 0.0`, setting
   `posX`, `posY`, and `posZ` to `Double.NaN`. At the end of `EntityArrow.onUpdate`,
   `Entity.setPosition` writes `NaN` into all six bounds of `EntityArrow.boundingBox`.
3. **Tick 3 (`World.updateEntityWithOptionalForce`)**: Immediately after `Entity.onUpdate` returns,
   `Double.isNaN` checks restore `posX`, `posY`, and `posZ` from `lastTickPosX/Y/Z`
   (`62.5, 67.0, 66.5`) without calling `setPosition`. The arrow therefore has finite coordinates
   paired with `boundingBox = box[NaN, NaN, NaN -> NaN, NaN, NaN]`.
4. **Tick 3 (`Explosion.doExplosion`)**: `Explosion.doExplosion` queries
   `World.getEntitiesWithinAABBExcludingEntity` -> `Chunk.getEntitiesWithinAABBForEntity`, which
   calls `entity.boundingBox.intersectsWith(blastAABB)` with `this = box[NaN -> NaN]`.
   - In the **official JAR**, `cz.a(Lcz;)Z` returns **`true`**. `Explosion.doExplosion` then calls
     `World.func_494_a` on the `NaN` box, which samples one `NaN` point whose raytrace returns
     `null`, giving exposure `1.0f`, and applies knockback using the restored finite `posX/Y/Z`.
   - In the **recompiled build**, `AxisAlignedBB.intersectsWith` returns **`false`**, so the arrow
     is excluded from the blast entity list and receives no impulse.

A floating arrow never hits at zero distance (`f1 != 0`), and mobs do not perform the `0.0 / 0.0`
pullback, so neither reaches `intersectsWith` with a `NaN` bounding box.

### Bytecode evidence (`javap -c`)

Official `cz.a(Lcz;)Z` in `minecraft-b1.7.3-server.jar` (and identically in RetroMCP's pre-decompile
`local/workspaces/b1.7.3/minecraft_server/jars/deobfuscated.jar`):

```text
  0: aload_1
  1: getfield  maxX:D
  4: aload_0
  5: getfield  minX:D
  8: dcmpg              // NaN -> +1 (not <= 0; falls through)
  9: ifle      24
 12: aload_1
 13: getfield  minX:D
 16: aload_0
 17: getfield  maxX:D
 20: dcmpl              // NaN -> -1 (< 0; skips return 0)
 21: iflt      26
 24: iconst_0
 25: ireturn
 ... (identical dcmpg/ifle + dcmpl/iflt pairs for Y at 26..51 and Z at 52..77) ...
 78: iconst_1           // returns true when any bound is NaN
 79: ireturn
```

RetroMCP-recompiled `net/minecraft/src/AxisAlignedBB.intersectsWith(Lnet/minecraft/src/AxisAlignedBB;)Z`:

```text
  0: aload_1
  1: getfield  maxX:D
  4: aload_0
  5: getfield  minX:D
  8: dcmpl              // NaN -> -1 (<= 0; jumps to return 0)
  9: ifle      84
 12: aload_1
 13: getfield  minX:D
 16: aload_0
 17: getfield  maxX:D
 20: dcmpg              // NaN -> +1 (>= 0; jumps to return 0)
 21: ifge      84
 ... (identical dcmpl/ifle + dcmpg/ifge pairs for Y at 24..47 and Z at 48..71) ...
 72: iconst_1
 73: goto      85
 76: iconst_0
 ...
 84: iconst_0           // returns false when any bound is NaN
 85: ireturn
```

### Root cause in RetroMCP / Fernflower

RetroMCP `9ece383d9bfe993d763d75b503e913f0dfbd8852` (v1.2.1) runs `RDInjector` (which preserves
`cz.a(Lcz;)Z` intact in `deobfuscated.jar`) and then decompiles with
`io.github.lassebq:fernflower:1.0.0`.

In JVM bytecode, every ordered floating-point comparison (`fcmpl`/`fcmpg`/`dcmpl`/`dcmpg` followed
by `iflt`/`ifge`/`ifgt`/`ifle`) encodes which branch `NaN` takes through the `l` (`-1` on `NaN`)
versus `g` (`+1` on `NaN`) variant:

| Java condition | False on `NaN`? | Complement (true on `NaN`) | Opcode (`L` vs `G`) |
| --- | --- | --- | --- |
| `a < b` | yes | `!(a < b)` | `fcmpg` / `dcmpg` (`iflt` / `ifge`) |
| `a <= b` | yes | `!(a <= b)` | `fcmpg` / `dcmpg` (`ifle` / `ifgt`) |
| `a > b` | yes | `!(a > b)` | `fcmpl` / `dcmpl` (`ifgt` / `ifle`) |
| `a >= b` | yes | `!(a >= b)` | `fcmpl` / `dcmpl` (`ifge` / `iflt`) |

Fernflower breaks this invariant in two places in
`de.fernflower.modules.decompiler.SecondaryFunctionsHelper`:

1. `identifySecondaryFunctions(Exprent, boolean)` (bytecode offsets 193–311) routes
   `FUNCTION_LCMP` (37), `FUNCTION_FCMPL` (38), `FUNCTION_FCMPG` (39), `FUNCTION_DCMPL` (40), and
   `FUNCTION_DCMPG` (41) through the same `mapNumComparisons` table, discarding the `L`/`G` NaN
   bias.
2. `propagateBoolNot(Exprent)` (bytecode offsets 59–282) applies `funcsnot` unconditionally to
   relational operators (`<` <-> `>=`, `>` <-> `<=`) without checking whether the operands are
   `float` or `double`. Combined with `IfHelper` merging guarded early returns, `!(a <= b)` is
   emitted as `a > b` and `!(a >= b)` is emitted as `a < b`, flipping `dcmpg`/`dcmpl` (and
   `fcmpg`/`fcmpl`) when `javac` recompiles the file.

None of the `IFernflowerPreferences` options disables either pass.

## Standalone reproduction

The clean, self-contained Java class below reproduces the bug directly through RetroMCP's bundled
Fernflower (`io.github.lassebq:fernflower:1.0.0`):

```java
public final class FloatNegationRepro {
    public static boolean overlaps(double minA, double maxA, double minB, double maxB) {
        if (maxB <= minA || minB >= maxA) {
            return false;
        }
        return true;
    }

    public static boolean withinUnit(double t) {
        if (t < 0.0D || t > 1.0D) {
            return false;
        }
        return true;
    }

    public static boolean aboveThreshold(float x, float limit) {
        return !(x < limit);
    }

    public static void main(String[] args) {
        System.out.println("overlaps(NaN): " + overlaps(Double.NaN, Double.NaN, 0.0, 1.0));
        System.out.println("withinUnit(NaN): " + withinUnit(Double.NaN));
        System.out.println("aboveThreshold(NaN): " + aboveThreshold(Float.NaN, 1.0f));
    }
}
```

Compiled with `javac --release 8`:

- Output: `overlaps(NaN): true`, `withinUnit(NaN): true`, `aboveThreshold(NaN): true`.
- `overlaps`: `dcmpg; ifle 14; ... dcmpl; iflt 16`.
- `withinUnit`: `dcmpg; iflt 12; ... dcmpl; ifle 14`.
- `aboveThreshold`: `fcmpg; iflt 10`.

After decompiling with `de.fernflower.main.decompiler.BaseDecompiler` from `RetroMCP-CLI.jar` and
recompiling with `javac --release 8`:

- Fernflower emits `return var6 > var0 && var4 < var2;`, `return var0 >= 0.0D && var0 <= 1.0D;`,
  and `return var0 >= var1;`.
- Output flips to: `overlaps(NaN): false`, `withinUnit(NaN): false`, `aboveThreshold(NaN): false`.
- `overlaps`: `dcmpl; ifle 18; ... dcmpg; ifge 18`.
- `withinUnit`: `dcmpl; iflt 16; ... dcmpg; ifgt 16`.
- `aboveThreshold`: `fcmpl; iflt 10`.

## Full scan of Beta 1.7.3 server and client JARs

Scanning every class and method in the official Beta 1.7.3 JARs against the RetroMCP 1.2.1
recompiled `bin/` directories (`RecompileDefectCheck` + cross-check with ASM) finds:

- **Server** (`minecraft-b1.7.3-server.jar` vs `minecraft_server/bin`): 444/444 classes,
  3,417/3,417 methods matched; **18 classes, 25 methods, 59 flipped comparison sites** (0 count
  mismatches, 0 cut changes, 0 non-branch FP comparisons).
- **Client** (`minecraft-b1.7.3-client.jar` vs `minecraft/bin`): 678/678 Minecraft classes
  (69 third-party `com/jcraft` and `paulscode/sound` classes ignored by RetroMCP), 5,055/5,055
  methods matched; **23 classes, 31 methods, 73 flipped comparison sites** (0 count mismatches,
  0 cut changes, 0 non-branch FP comparisons).

24 methods are shared between server and client, 1 is server-only (`PlayerManager.func_543_c`), and
7 are client-only.

### Server affected members (25 methods, 59 sites)

| Mapped class and method | Official | Flips | Opcode transitions (official -> recompiled) |
| --- | --- | --- | --- |
| `AxisAlignedBB.calculateXOffset(AxisAlignedBB, double) -> double` | `cz.a` | 4 | 2x `dcmpg/ifle->dcmpl/ifle`, 2x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.calculateYOffset(AxisAlignedBB, double) -> double` | `cz.b` | 4 | 2x `dcmpg/ifle->dcmpl/ifle`, 2x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.calculateZOffset(AxisAlignedBB, double) -> double` | `cz.c` | 4 | 2x `dcmpg/ifle->dcmpl/ifle`, 2x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.intersectsWith(AxisAlignedBB) -> boolean` | `cz.a` | 6 | 3x `dcmpg/ifle->dcmpl/ifle`, 3x `dcmpl/iflt->dcmpg/ifge` |
| `AxisAlignedBB.isVecInXYZ(Vec3D) -> boolean` | `cz.a` | 6 | 3x `dcmpg/ifle->dcmpl/ifle`, 3x `dcmpl/iflt->dcmpg/ifge` |
| `Block.dropBlockAsItemWithChance(World, int, int, int, int, float) -> void` | `na.a` | 1 | `fcmpl/ifle->fcmpg/ifgt` |
| `BlockPistonBase.getBlockTextureFromSideAndMetadata(int, int) -> int` | `gi.a` | 6 | 3x `dcmpl/ifgt->dcmpg/ifgt`, 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpg/ifge->dcmpl/iflt` |
| `ContainerWorkbench.canInteractWith(EntityPlayer) -> boolean` | `fu.b` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `Entity.moveFlying(float, float, float) -> void` | `lq.a` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `EntityLiving.onUpdate() -> void` | `hl.m_` | 1 | `fcmpg/ifgt->fcmpl/ifle` |
| `EntityMinecart.canInteractWith(EntityPlayer) -> boolean` | `pr.a_` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `InventoryPlayer.canInteractWith(EntityPlayer) -> boolean` | `fx.a_` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `MapGenCaves.releaseEntitySkin(int, int, byte[], double, double, double, float, float, float, int, int, double) -> void` | `lt.a` | 4 | 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifgt->dcmpg/ifgt`, `dcmpl/ifle->dcmpg/ifgt` |
| `MapGenCavesHell.func_4105_a(int, int, byte[], double, double, double, float, float, float, int, int, double) -> void` | `jo.a` | 4 | 2x `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifgt->dcmpg/ifgt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Path.sortBack(int) -> void` | `hd.a` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `Path.sortForward(int) -> void` | `hd.b` | 2 | 2x `fcmpg/ifge->fcmpl/iflt` |
| `PlayerManager.func_543_c(EntityPlayerMP) -> void` | `oo.c` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `SpawnerAnimals.performSpawning(World, boolean, boolean) -> int` | `bp.a` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `TileEntityChest.canInteractWith(EntityPlayer) -> boolean` | `gk.a_` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `TileEntityDispenser.canInteractWith(EntityPlayer) -> boolean` | `ak.a_` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `TileEntityFurnace.canInteractWith(EntityPlayer) -> boolean` | `ln.a_` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `Vec3D.getIntermediateWithXValue(Vec3D, double) -> Vec3D` | `ba.a` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Vec3D.getIntermediateWithYValue(Vec3D, double) -> Vec3D` | `ba.b` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Vec3D.getIntermediateWithZValue(Vec3D, double) -> Vec3D` | `ba.c` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `WorldGenBigTree.func_430_c(int) -> boolean` | `fn.c` | 1 | `dcmpg/ifge->dcmpl/iflt` |

### Additional client-only affected members (7 methods, 15 sites)

The client JAR shares 24 of the 25 server methods above (every server method except
`PlayerManager.func_543_c`, with client mapped names `AxisAlignedBB.isVecInside`,
`ContainerWorkbench.isUsableByPlayer`, `MapGenCavesHell.func_4128_a`, and
`WorldGenBigTree.func_527_c`, totaling 58 sites), plus these 7 client-only methods:

| Mapped class and method | Official | Flips | Opcode transitions (official -> recompiled) |
| --- | --- | --- | --- |
| `ClippingHelper.isBoxInFrustum(double, double, double, double, double, double) -> boolean` | `dr.a` | 8 | 8x `dcmpl/ifle->dcmpg/ifgt` |
| `EntityRenderer.hurtCameraEffect(float) -> void` | `px.e` | 1 | `fcmpg/ifge->fcmpl/iflt` |
| `EntityRenderer.renderRainSnow(float) -> void` | `px.c` | 1 | `fcmpg/ifgt->fcmpl/ifle` |
| `GuiAchievement.updateAchievementWindow() -> void` | `vu.a` | 2 | `dcmpg/iflt->dcmpl/iflt`, `dcmpl/ifle->dcmpg/ifgt` |
| `Render.renderShadowOnBlock(Block, double, double, double, int, int, int, float, float, double, double, double) -> void` | `bw.a` | 1 | `dcmpg/ifge->dcmpl/iflt` |
| `RenderGlobal.spawnParticle(String, double, double, double, double, double, double) -> void` | `n.a` | 1 | `dcmpl/ifle->dcmpg/ifgt` |
| `RenderLiving.renderLivingLabel(EntityLiving, String, double, double, double, int) -> void` | `gv.a` | 1 | `fcmpl/ifle->fcmpg/ifgt` |

### Highest-risk candidates beyond `AxisAlignedBB.intersectsWith`

- `AxisAlignedBB.calculateXOffset`, `calculateYOffset`, `calculateZOffset`, and
  `isVecInXYZ`/`isVecInside`: share the same `AxisAlignedBB` bounds; any entity with a `NaN`
  bounding box (such as the bare arrow above) passes all four inverted guards differently.
- `Vec3D.getIntermediateWithXValue/YValue/ZValue`: flip `[0.0, 1.0]` interval checks on `NaN`,
  affecting ray-face intersection whenever a ray coordinate is `NaN` or `Infinity`.
- `ClippingHelper.isBoxInFrustum` (client): flips all 8 frustum plane tests on `NaN` bounding
  boxes, changing whether an entity with a `NaN` AABB is culled.

## Known defect: a `finally` around a loop moves inside it

`NetworkWriterThread.run` and `NetworkReaderThread.run` count themselves in, loop inside `try`, and count
themselves out in `finally`. Fernflower prints the `try` and `finally` inside the loop. The recompiled thread
therefore lowers its counter once a turn, ten times a second in Beta 1.7.3. The official one lowers it once, at its
end.

- **Where.** These two classes, on the client and on the server, in Beta 1.7.3 and in 1.2.5. The 1.2.5 server has a
  third, `RConThreadClient`, whose `finally` closes the remote console's socket. An earlier search looked only for
  a `finally` with a guard flag and missed it. Decompiling the four JARs with the fixed decompiler changes no other
  behaviour: three more 1.2.5 classes (`RConThreadMain`, `RConThreadQuery`, `Minecraft`) only get other text.
- **Effect.** `NetworkManager.numReadThreads` and `numWriteThreads`. Only the statistics panel of the server
  window reads them, for its line `Threads: 1 + 1`. No packet, world state or save depends on them. In 1.2.5 the
  recompiled server also drops a remote console after its first request. No 1.2.5 case opens one.
- **Found by.** The client case `fault-parts-net`, which runs both threads to their end: 0 on the official
  JAR, and -7 on the recompiled twin. The case counts as a known difference, not as a match: its trace is equal
  on both twins only without this number.
- **State.** Fixed in the decompiler, open in the evidence. The official JAR is the oracle, and its traces are right. The case requires a count of
  exactly 0 from the official JAR and a negative count from the recompiled twin. The wrong count has no fixed
  size: it is the number of 100 ms turns until the case stops the thread by the clock. So the case fails if
  the game's count is ever wrong, and also when a new decompiler removes the defect. The third patch
  below removes it. The workspaces are not built again yet, because that voids every 4/4 proof.

## Automated gate check

`oracles/harness/BytecodeFpComparisons.java`, `oracles/harness/BytecodeFpArithmetic.java`, and
`gate/RecompileDefectCheck.java` decode `Code` attributes directly (pure Java, no
internal ASM) and compare official JARs against RetroMCP's recompiled `bin/` directories:

- Ordered floating-point comparison NaN-bias inversions are enforced by the shrink-only ratchet
  in `gate/quality/recompile-fp-nan-defects.properties` (cleared to **0** entries for Beta 1.7.3).
- Float/double constant-unfolding, reassociation, and literal-precision divergences across both
  Beta 1.7.3 and 1.2.5 are enforced by the strict baseline in
  `gate/quality/recompile-fp-arith-defects.tsv` (cleared from 13 sites to **0** across 21,905 methods by
  the reassociation patch below) and documented in
  [Float and double arithmetic recompile defects](../reference/recompile-fp-arithmetic.md).

- `java gate/Gate.java` runs `RecompileDefectCheckTest` in `harness-self-tests` and runs
  `RecompileDefectCheck` against local JARs when present.
- Any new FP NaN-flip regression, comparison count mismatch, or cut change fails closed.
- `java gate/RecompileDefectCheck.java --strict` fails if any FP NaN-flip site exists.
- `java gate/RecompileDefectCheck.java --report` prints every flipped method and its
  opcode transitions.

## Resolution on Worldline's side

Worldline resolves this defect locally while keeping the upstream RetroMCP 1.2.1 checkout clean at
its pinned commit (`9ece383d9bfe993d763d75b503e913f0dfbd8852`).

### Decompiler comparison

Two approaches were evaluated empirically against Beta 1.7.3:

| Criterion | Patched `io.github.lassebq:fernflower:1.0.0` (`34881414f593a28d7e3f952540c16f149cbb4155`) | Pinned Vineflower `1.11.2` (`e1e2415e7f78b34960402c4beddfc88e033d7842a23ecd132a8ec2eadd54f6bf`) |
| --- | --- | --- |
| RetroMCP 1.2.1 drop-in compatibility | Yes (`de.fernflower.*` classpath precedence, no RetroMCP fork) | No (`org.jetbrains.java.decompiler.*` package and API; RetroMCP hardcodes `de.fernflower.*`) |
| Server `.java` files changed (of 444) | 19 (the 18 FP-NaN classes + `World.java` `try/finally` layout) | 434 / 444 |
| Client `.java` files changed (of 678) | 24 (the 23 FP-NaN classes + `World.java`) | Not viable without RetroMCP rewrite |
| `javac --release 8` recompilation | 0 errors (server and client) | 49 errors on server (RDInjector LVT names such as `pathPoint;1` and `itemStack;3`) |
| `RecompileDefectCheck --strict` (8,472 methods) | **0 FP NaN-flip sites** | Does not compile out of the box |

Patched `io.github.lassebq:fernflower:1.0.0` achieves 0 inverted sites with the smallest change to
the decompiled sources and keeps RetroMCP unmodified.

### Minimal patches

`toolchains/artifacts/fernflower.properties` lists the patches in `patch.path` and their SHA-256
values in `patch.sha256`, comma-separated and applied in order:

| Order | Patch | SHA-256 | Fixes |
| ---: | --- | --- | --- |
| 1 | `toolchains/fernflower-fp-nan.patch` | `3668693eee4ae94a69085f5b98fedcb28e04519d4abb41dfc04066683762652e` | FP comparison NaN-bias inversion |
| 2 | `toolchains/fernflower-fp-assoc.patch` | `2e4173c30615869e6ebe8cf2f9da221557e194fd7b39ce437417c7e069d39415` | FP `+`/`*` reassociation |
| 3 | `toolchains/fernflower-finally-loop.patch` | `f7e21670f5fc69955415c97b6e097584aa86148a8ee88296de5564ada3d9c5dd` | A `finally` around a loop runs once a turn |

`toolchains/fernflower-fp-nan.patch` (SHA-256
`3668693eee4ae94a69085f5b98fedcb28e04519d4abb41dfc04066683762652e`) backports upstream JetBrains
Fernflower's NaN handling into `src/de/fernflower/modules/decompiler/SecondaryFunctionsHelper.java`:

1. In `identifySecondaryFunctions(Exprent, boolean)`: when folding `FCMPL`/`FCMPG`/`DCMPL`/`DCMPG`
   into ordered relational comparisons (`<`, `<=`, `>`, `>=`), compute
   `oneForNan = (DCMPL || FCMPL)`, `trueForOne = (LT || LE)`, and
   `trueForNan = (oneForNan == trueForOne)`. When `trueForNan` is true, emit
   `!(op_not(a, b))` (`FUNCTION_BOOL_NOT`) instead of `op(a, b)`.
2. In `propagateBoolNot(Exprent)`: before negating `<`, `<=`, `>`, or `>=` through `funcsnot`, check
   `VarType.getCommonSupertype(left, right)` and allow simplification only when the common supertype
   is non-null and neither `TYPE_FLOAT` nor `TYPE_DOUBLE`.

`toolchains/fernflower-fp-assoc.patch` changes `FunctionExprent.wrapOperandString` in
`src/de/fernflower/modules/decompiler/exps/FunctionExprent.java`. Fernflower dropped the
parentheses of a right operand that is the same associative operator, so `a + (b + c)` came out
as `a + b + c`. It now keeps them when the expression type is `float` or `double`, the way it
already keeps them for `-` and `/`. Integer nesting still prints without parentheses. The
upstream equivalent of the NaN patch is `MCPHackers/Fernflower@1178fac`; that revision still
drops these parentheses. See
[Float and double arithmetic recompile defects](../reference/recompile-fp-arithmetic.md).

`toolchains/fernflower-finally-loop.patch` changes `FinallyProcessor`. A loop at the very start of a `try` jumps back
to the first instruction of that `try`. Fernflower may then print the loop around the `try`. It guards a `finally`
with a flag that each exit clears, but it did not count that jump as an exit. It also dropped the flag when all exits
repeat the `finally` code. Now the jump clears the flag, and a `try` with such a jump always has one.

### Reproducible build and SHA-256 pin

`toolchains/artifacts/fernflower.properties` and `toolchains/FernflowerBuild.java` build the
patched decompiler deterministically into
`local/toolchains/fernflower-patched/build/fernflower-patched.jar` (never committed to git):

- Upstream checkout: `https://github.com/lassebq/fernflower.git` at
  `34881414f593a28d7e3f952540c16f149cbb4155` (clean `src/` SHA-256
  `c5d17f9ad9cdb07aa0ab5225508cdbb7291ea22d10c17e7f83216bb17a7f8fae`).
- Patches applied in order in an isolated `git init` staging copy and checked against
  `patched.source.sha256` (`6d639775f5469b04aaa28f78fef300076d224b87075133956096f98133b7b4d3`).
- Compiled with pinned JDK 21 (`--release 8`) and packaged with sorted ZIP entries, fixed manifest
  bytes, default compression, and fixed UTC timestamp `1980-01-01T00:00:00`.
- Pinned artifact: `local/toolchains/fernflower-patched/build/fernflower-patched-finally-loop.jar`,
  **551,243 bytes**, SHA-256 `ddb47019bfebaf424092ed09c0187170fe4ab7ca76a7cd88f1c99cc405d53636`
  (verified byte-identical across clean rebuilds in `TZ=UTC` and `TZ=America/Sao_Paulo` via
  `java toolchains/FernflowerBuild.java --verify-reproducible`). The NaN-only JAR
  (`build/fernflower-patched.jar`, 551,096 bytes, SHA-256
  `3c6149e914b7f81a53fd577944142d91a2b0c945d969a6d159c55f8423be557a`) keeps its own name, so
  checkouts that still pin it keep verifying.
- `java toolchains/FernflowerOutputCheck.java` decompiles a small fixture with the pinned
  JAR and fails unless float and double nesting keeps its parentheses, int nesting does not, and
  `!(a <= b)` survives. It also decompiles, recompiles and runs three methods with a loop inside `try`/`finally`,
  which must print the same as the class they came from. `Bootstrap.java` runs it after every Fernflower build.

### Fail-closed bootstrap enforcement

- `java toolchains/Bootstrap.java retromcp` ensures both RetroMCP and the patched Fernflower
  JAR are built and hash-verified.
- `java toolchains/Bootstrap.java workspace [all|client|server]` (via
  `toolchains/WorkspaceBootstrap.java`) verifies `patch.sha256`, `expected.bytes`, and
  `expected.sha256` of `fernflower-patched.jar`, verifies the clean RetroMCP revision and official
  Beta 1.7.3 JARs, pins `workingDir` inside the current worktree's `local/workspaces/b1.7.3`, and
  invokes `org.mcphackers.mcp.main.MainCLI decompile <side>` with `fernflower-patched.jar` ahead of
  `RetroMCP-CLI-all.jar` on `-cp`. Any hash mismatch fails closed before decompilation starts.
- `WorkspaceBootstrap.java` handles only `local/workspaces/b1.7.3`. `local/workspaces/1.2.5` is
  rebuilt the same way by hand: run `org.mcphackers.mcp.main.MainCLI decompile client` and
  `decompile server` inside the workspace with the pinned JAR ahead of `RetroMCP-CLI-all.jar`.
- `oracles/harness/RuntimeCheck.java` verifies `patch.sha256` on every gate run and verifies the built
  JAR's `expected.bytes` and `expected.sha256` whenever present or under `--required`.

### Workspace rebuild

On 2026-12-01 all four workspaces (`b1.7.3` and `1.2.5`, client and server) were re-decompiled
with the two-patch JAR in staging copies, audited there, and swapped in with an atomic directory
exchange. The previous workspaces are kept as `local/workspaces/b1.7.3.fernflower-fp-nan-20261201`
(NaN patch only) and `local/workspaces/1.2.5.fernflower-1.0.0-20261201` (unpatched Fernflower; the
1.2.5 workspace had never been rebuilt). The earlier unpatched b1.7.3 workspace is still
`local/workspaces/b1.7.3.fernflower-1.0.0-20261130`.

| Audit | Before | After |
| --- | ---: | ---: |
| `RecompileDefectCheck` FP NaN flips, b1.7.3 (8,472 methods) | 0 | 0 |
| `Mc125Smoke.java audit` FP NaN flips, 1.2.5 (13,433 methods) | 197 sites (91 server, 106 client) | 0 |
| `RecompileFpArithAudit` FP arithmetic, all 4 targets (21,905 methods) | 13 | 0 |

Source changes from the rebuild: 3 files per b1.7.3 side (`Entity`, `WorldGenBigTree`, and the
known `World` `try/finally` layout), 41 server and 47 client files for 1.2.5 (mostly the NaN
patch, which 1.2.5 had not received).

After the swap every twin verify still matched 4/4 with unchanged frozen hashes: server-simulation
(26 b1.7.3 and 7 1.2.5 scripts), client-simulation (35 scripts), worldgen (56 b1.7.3 and 43 1.2.5
traces), saves (7 b1.7.3 and 8 1.2.5 cases with 21 and 30 schemas) and render (172 scenes, 831
frames). The 1.2.5 bare-arrow explosion now matches as well (see
[server lockstep](../reference/server-simulation.md)).

### Verification results

- **`RecompileDefectCheck --strict`** on re-decompiled `local/workspaces/b1.7.3`:
  `2 side(s), 8472 methods checked, 0 recorded FP NaN-flip sites matched baseline`.
  `gate/quality/recompile-fp-nan-defects.properties` was lowered to 0 entries.
- **Recompiled `AxisAlignedBB.intersectsWith`**: emits `!(var1.maxX <= this.minX) && !(var1.minX >= this.maxX) ...`
  and compiles to `dcmpg/ifle` + `dcmpl/ifge` (returns `true` when any bound is `NaN`).
- **Bare-arrow explosion reproduction**: mapped and official twins now agree byte-for-byte across
  all 90 ticks, including tick 3 knockback (`motionX = 0x3fe8bc5631d6cd01`,
  `motionY = 0xbfda2935c765d002`). Bare `Arrow` spawns are re-enabled in
  `oracles/server-simulation/generator/GeneratedWorldInputs.java`, and the reproduction is frozen as
  `evidence/b1.7.3/vanilla/server-simulation/arrow-explosion.script` (SHA-256
  `2151344762d9ac0d50b2aea7f2d751c3bfe696b338325a70994f9bce31ef63c0`).
- **Domain oracle regression check**: all existing frozen official hashes remain unchanged with 4/4
  twin agreement across `server-simulation` (9/9 scripts), `worldgen` (12/12 traces), `saves` (7/7
  cases + 17 schemas), and `render` (19/19 scenes).

## Upstream bug report for RetroMCP

The text below is ready to file against `MCPHackers/RetroMCP-Java` (and upstream
`io.github.lassebq:fernflower:1.0.0`):

```text
Title: Fernflower inverts floating-point comparisons across NaN (dcmpg/dcmpl and fcmpg/fcmpl)

Environment:
- RetroMCP-Java 1.2.1 (commit 9ece383d9bfe993d763d75b503e913f0dfbd8852)
- Bundled decompiler: io.github.lassebq:fernflower:1.0.0
- Target verified: Minecraft Beta 1.7.3 dedicated server and client JARs

Summary:
Decompiling and recompiling bytecode that uses early-exit floating-point guards
(e.g., `if (a <= b || c >= d) return false; return true;`) flips the NaN branch semantics
because Fernflower rewrites `!(a <= b)` to `a > b` and `!(c >= d)` to `c < d`.
For IEEE-754 NaN operands, `!(NaN <= b)` is `true` while `NaN > b` is `false`.
When recompiled with `javac`, `dcmpg; ifle` becomes `dcmpl; ifle` and `dcmpl; iflt`
becomes `dcmpg; ifge` (and similarly for `fcmpg`/`fcmpl`).

Root cause in Fernflower (`de.fernflower.modules.decompiler.SecondaryFunctionsHelper`):
1. `identifySecondaryFunctions` treats `FUNCTION_LCMP`, `FUNCTION_FCMPL`, `FUNCTION_FCMPG`,
   `FUNCTION_DCMPL`, and `FUNCTION_DCMPG` identically via `mapNumComparisons`, discarding the
   `L` (-1 on NaN) vs `G` (+1 on NaN) distinction.
2. `propagateBoolNot` applies `funcsnot` (`<` <-> `>=`, `>` <-> `<=`) unconditionally to
   comparisons without checking whether the operand type is `float` or `double`.

Minimal standalone reproduction:
Compile the following class with `javac --release 8`:

    public final class FloatNegationRepro {
        public static boolean overlaps(double minA, double maxA, double minB, double maxB) {
            if (maxB <= minA || minB >= maxA) return false;
            return true;
        }
        public static boolean aboveThreshold(float x, float limit) {
            return !(x < limit);
        }
        public static void main(String[] args) {
            System.out.println(overlaps(Double.NaN, Double.NaN, 0.0, 1.0));
            System.out.println(aboveThreshold(Float.NaN, 1.0f));
        }
    }

- Original class prints `true`, `true` (`dcmpg/ifle`, `dcmpl/iflt`, `fcmpg/iflt`).
- Decompiled with `RetroMCP-CLI.jar` (`BaseDecompiler`) and recompiled with `javac`,
  it emits `return var6 > var0 && var4 < var2;` and `return var0 >= var1;`, and prints
  `false`, `false` (`dcmpl/ifle`, `dcmpg/ifge`, `fcmpl/iflt`).

Observed gameplay divergence (Beta 1.7.3):
In `AxisAlignedBB.intersectsWith` (server `cz.a`, client `eq.a`), all 6 double comparisons
have their NaN bias flipped. When an arrow hits a block face at zero distance and receives
a NaN bounding box while `World.updateEntityWithOptionalForce` restores its finite `posX/Y/Z`,
the official server's `intersectsWith` returns `true` (so an explosion knocks the arrow back),
while the RetroMCP-recompiled server returns `false` (leaving the arrow unmoved).
Across Beta 1.7.3, 25 server methods (59 sites) and 31 client methods (73 sites) share this
bytecode inversion.

Expected fix:
Preserve the `L`/`G` NaN bias of `fcmpl`/`fcmpg`/`dcmpl`/`dcmpg` when folding comparisons in
`SecondaryFunctionsHelper.identifySecondaryFunctions` and do not invert `<`, `<=`, `>`, `>=`
via `funcsnot` in `SecondaryFunctionsHelper.propagateBoolNot` when operands are floating-point
(emit `!(a <= b)` instead of `a > b`, or keep the original early-exit guard).
```
