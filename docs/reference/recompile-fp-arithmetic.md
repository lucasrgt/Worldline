---
title: Float and double arithmetic recompile defects
description: Bytecode-verified catalog of the float/double reassociation defects RetroMCP's Fernflower introduced in Beta 1.7.3 and 1.2.5, and the decompiler patch that removes them.
status: stable
since: 2.0
---

# Float and double arithmetic recompile defects

Alongside floating-point NaN-bias comparison inversions (see [Recompile defects](../concepts/recompile-defects.md)),
RetroMCP's `RDInjector` + Fernflower + `javac` pipeline used to alter floating-point arithmetic
evaluation trees in **13 methods across 21,905 checked methods** over all four official JARs
(`b1.7.3` server, `b1.7.3` client, `1.2.5` server, `1.2.5` client).

All 13 sites came from one Fernflower bug: it dropped the parentheses of a right-nested `+` or
`*` of the same type, so `a + (b + c)` came out as `a + b + c`. IEEE-754 addition and
multiplication are not associative, so `javac` compiled a different evaluation order. Worldline's
patched decompiler now keeps those parentheses for `float` and `double`
(`tools/toolchains/fernflower-fp-assoc.patch`, see [Decompiler patch](#decompiler-patch)). With
the four workspaces rebuilt by it, the audit finds **0 sites**.

`oracles/harness/BytecodeFpArithmetic.java`, `oracles/harness/BytecodeFpStack.java`, and
`oracles/harness/RecompileFpArithAudit.java` (invoked by `RecompileDefectCheck` on every
`java tools/harness/Gate.java` run) still detect, classify, and enforce a strict 1-to-1 baseline in
`quality/recompile-fp-arith-defects.tsv`, which is now empty. Any new arithmetic divergence fails
the gate.

## Detection methodology and filtered benign patterns

For every matched class and method across official JARs and RetroMCP `bin/` directories,
`BytecodeFpArithmetic` performs basic-block symbolic stack simulation to build canonical
floating-point expression trees containing every `float`/`double` operation (`fadd`, `fsub`,
`fmul`, `fdiv`, `frem`, `dadd`, `dsub`, `dmul`, `ddiv`, `drem`, `fneg`, `dneg`, and FP
conversions) and exact IEEE-754 hex bit patterns for every float/double constant (`F(val:0x...)`,
`D(val:0x...)`). It also compares class-level `final` FP field constants (`ConstantValue` and
unconditional `<init>` constant assignments).

Three classes of harmless compiler/decompiler differences are normalized without masking real
IEEE-754 changes:

1. **Local-slot numbering and basic-block order:** expressions are compared as multisets of root
   trees with typed leaf placeholders (`Fv`, `Dv`, `Ff`, `Df`, `Fc`, `Dc`), making the comparison
   invariant to local variable renumbering and `if`/`else` block swapping.
2. **Commutative single-operator operand order (`fadd`, `dadd`, `fmul`, `dmul`):** immediate child
   pairs of a single commutative binary opcode are sorted lexicographically so `a + b` matches
   `b + a` (filtering benign operand flips in 1.2.5 client `RenderEnderCrystal` and
   `RenderEndPortal`), while non-associative nesting `a + (b + c)` versus `(a + b) + c` remains
   distinct.
3. **Own-class `final` constant-field inlining:** `final float`/`final double` fields with a
   `ConstantValue` attribute or an unconditional constant assignment in every `<init>` are
   resolved to their IEEE-754 constant at own-class reads. This filters benign `getfield` versus
   `ldc 0.75f` inlining in `MCHash`, `PlayerHash`, `IntHashMap`, and `LongHashMap` while still
   flagging any literal precision change.

Detected differences are classified into four kinds:

- `constant-unfolding`: both FP op multiset and IEEE-754 constant multiset differ (for example,
  a single constant unfolded into multiple runtime operations).
- `fp-reassociation`: identical FP op multiset and identical IEEE-754 constants, but different
  evaluation parenthesization.
- `literal-precision`: identical expression tree shape and operations, differing only in one or
  more IEEE-754 constant bit patterns (including class-level `final` FP field constants).
- `op-sequence-diff`: any other FP arithmetic operation sequence difference.

## Scan totals across all 4 targets

| Game | Side | Official JAR vs RetroMCP `bin/` | Methods checked | Defects before | Defects now |
| --- | --- | --- | ---: | ---: | ---: |
| `b1.7.3` | `server` | `minecraft-b1.7.3-server.jar` vs `b1.7.3/minecraft_server/bin` | 3,417 | 2 `fp-reassociation` | 0 |
| `b1.7.3` | `client` | `minecraft-b1.7.3-client.jar` vs `b1.7.3/minecraft/bin` | 5,055 | 2 `fp-reassociation` | 0 |
| `1.2.5` | `server` | `minecraft-1.2.5-server.jar` vs `1.2.5/minecraft_server/bin` | 5,787 | 4 `fp-reassociation` | 0 |
| `1.2.5` | `client` | `minecraft-1.2.5-client.jar` vs `1.2.5/minecraft/bin` | 7,646 | 1 `constant-unfolding`, 4 `fp-reassociation` | 0 |
| **Total** | **4 targets** | **All official-vs-recompiled pairs** | **21,905** | **13** | **0** |

Zero `literal-precision` and zero `op-sequence-diff` defects were found across all 21,905 methods
and all class-level `final` float/double field constants, before and after the patch.

## Catalog of the 13 fixed sites

These sites were in `quality/recompile-fp-arith-defects.tsv` before the patch. They are kept
here as the record of what the patch fixed.

| # | Game | Side | Obf | Mapped class & method | Kind | Official -> Recompiled expression |
| ---: | --- | --- | --- | --- | --- | --- |
| 1 | `b1.7.3` | `server` | `lq` | `Entity#moveEntity(DDD)V` | `fp-reassociation` | `d2f(dadd(dadd(0.01D,Dv),f2d(Ff)))` -> `d2f(dadd(0.01D,dadd(Dv,f2d(Ff))))` |
| 2 | `b1.7.3` | `server` | `fn` | `WorldGenBigTree#func_424_a()V` | `fp-reassociation` | `dmul(Df,dmul(dadd(0.328D,f2d(Fc)),f2d(Fv)))` -> `dmul(dadd(0.328D,f2d(Fc)),dmul(Df,f2d(Fv)))` |
| 3 | `b1.7.3` | `client` | `sn` | `Entity#moveEntity(DDD)V` | `fp-reassociation` | `d2f(dadd(dadd(0.01D,Dv),f2d(Ff)))` -> `d2f(dadd(0.01D,dadd(Dv,f2d(Ff))))` |
| 4 | `b1.7.3` | `client` | `ih` | `WorldGenBigTree#func_521_a()V` | `fp-reassociation` | `dmul(Df,dmul(dadd(0.328D,f2d(Fc)),f2d(Fv)))` -> `dmul(dadd(0.328D,f2d(Fc)),dmul(Df,f2d(Fv)))` |
| 5 | `1.2.5` | `server` | `tv` | `Entity#moveEntity(DDD)V` | `fp-reassociation` | `d2f(dadd(dadd(0.01D,Dv),f2d(Ff)))` -> `d2f(dadd(0.01D,dadd(Dv,f2d(Ff))))` |
| 6 | `1.2.5` | `server` | `bl` | `EntityAIAttackOnCollide#updateTask()V` | `fp-reassociation` | `f2d(fmul(fmul(2.0F,Ff),fmul(2.0F,Ff)))` -> `f2d(fmul(2.0F,fmul(Ff,fmul(2.0F,Ff))))` |
| 7 | `1.2.5` | `server` | `ct` | `EntityAIOcelotAttack#updateTask()V` | `fp-reassociation` | `f2d(fmul(fmul(2.0F,Ff),fmul(2.0F,Ff)))` -> `f2d(fmul(2.0F,fmul(Ff,fmul(2.0F,Ff))))` |
| 8 | `1.2.5` | `server` | `jy` | `WorldGenBigTree#generateLeafNodeList()V` | `fp-reassociation` | `dmul(Df,dmul(dadd(0.328D,f2d(Fc)),f2d(Fv)))` -> `dmul(dadd(0.328D,f2d(Fc)),dmul(Df,f2d(Fv)))` |
| 9 | `1.2.5` | `client` | `nn` | `Entity#moveEntity(DDD)V` | `fp-reassociation` | `d2f(dadd(dadd(0.01D,Dv),f2d(Ff)))` -> `d2f(dadd(0.01D,dadd(Dv,f2d(Ff))))` |
| 10 | `1.2.5` | `client` | `ax` | `EntityAIAttackOnCollide#updateTask()V` | `fp-reassociation` | `f2d(fmul(fmul(2.0F,Ff),fmul(2.0F,Ff)))` -> `f2d(fmul(2.0F,fmul(Ff,fmul(2.0F,Ff))))` |
| 11 | `1.2.5` | `client` | `ut` | `EntityAIOcelotAttack#updateTask()V` | `fp-reassociation` | `f2d(fmul(fmul(2.0F,Ff),fmul(2.0F,Ff)))` -> `f2d(fmul(2.0F,fmul(Ff,fmul(2.0F,Ff))))` |
| 12 | `1.2.5` | `client` | `nh` | `TextureFlamesFX#onTick()V` | `constant-unfolding` | `fdiv(Fv,fmul(1.0600001F,i2f(Iv)))` -> `fdiv(Fv,fmul(106.0F,fmul(0.1F,fmul(0.1F,i2f(Iv)))))` |
| 13 | `1.2.5` | `client` | `zz` | `WorldGenBigTree#generateLeafNodeList()V` | `fp-reassociation` | `dmul(Df,dmul(dadd(0.328D,f2d(Fc)),f2d(Fv)))` -> `dmul(dadd(0.328D,f2d(Fc)),dmul(Df,f2d(Fv)))` |

## Detailed bytecode diffs and upstream root cause

All 13 sites trace back to **one shared Fernflower bug**: `FunctionExprent` treats `+` and `*`
as associative regardless of operand type, dropping parentheses on the right-hand side of
`a + (b + c)` and `a * (b * c)` even when the operands are IEEE-754 `float` or `double`. In
site #12 (`1.2.5` client `TextureFlamesFX.onTick()`), this combines with RDI's constant
unfolder (see [Where the TextureFlamesFX unfolding comes from](#where-the-textureflamesfx-unfolding-comes-from)).

### 1. `1.2.5` client `TextureFlamesFX#onTick()V` (`nh#a()V`) — `constant-unfolding`

- **Official `minecraft-1.2.5-client.jar` (`nh.a()`):**

```text
  139: fload         4
  141: iload_3
  142: i2f
  143: ldc           #2   // float 1.0600001f (0x3f87ae15)
  145: fmul
  146: fdiv
```

- **RetroMCP intermediate `deobfuscated.jar` (`RDInjector`):**

```text
  139: fload         4
  141: iload_3
  142: i2f
  143: ldc           #32  // float 0.1f (0x3dcccccd)
  145: ldc           #32  // float 0.1f (0x3dcccccd)
  147: fmul               // 0.1f * 0.1f = 0.010000001f (0x3c23d70b)
  148: ldc           #33  // float 106.0f (0x42d40000)
  150: fmul               // (0.1f * 0.1f) * 106.0f = 1.0600001f (0x3f87ae15)
  151: fmul
  152: fdiv
```

- **Fernflower decompiled source before the patch (`TextureFlamesFX.java:30`):**

```java
this.field_1132_h[var1 + var2 * 16] = var4 / ((float)var3 * 0.1F * 0.1F * 106.0F);
```

- **Recompiled before the patch (`TextureFlamesFX.onTick()`):**

```text
  135: fload_2
  136: iload_1
  137: i2f
  138: ldc           #28  // float 0.1f (0x3dcccccd)
  140: fmul               // ((float)var3 * 0.1f)
  141: ldc           #28  // float 0.1f (0x3dcccccd)
  143: fmul               // (((float)var3 * 0.1f) * 0.1f)
  144: ldc           #29  // float 106.0f (0x42d40000)
  146: fmul               // ((((float)var3 * 0.1f) * 0.1f) * 106.0f)
  147: fdiv
```

- **After the patch:** Fernflower prints
  `var4 / ((float)var3 * (0.1F * 0.1F * 106.0F))` and the recompiled class reads
  `fload_2; iload_1; i2f; ldc 1.0600001f; fmul; fdiv`, the same tree as the official JAR.
- **Numerical impact before the patch (1 ULP live divergence during fire animation):**
  In `onTick()`, `var3` starts at `18` and increments up to `24`. Because Fernflower dropped the
  parentheses around `(0.1F * 0.1F * 106.0F)`, `javac` evaluates left-to-right instead of folding
  the constant, producing a **1 ULP** error in the divisor on active ticks:
  - `var3 = 18`: official `19.080001831054688` (`0x4198a3d8`) vs recompiled `19.079999923706055` (`0x4198a3d7`)
  - `var3 = 19`: official `20.14000129699707` (`0x41a11eb9`) vs recompiled `20.139999389648438` (`0x41a11eb8`)
  - `var3 = 24`: official `25.44000244140625` (`0x41cb8520`) vs recompiled `25.440000534057617` (`0x41cb851f`)
  (Beta 1.7.3 `TextureFlamesFX` used `1.06F` = `0x3f87ae14` in official bytecode, which `RDInjector`
  did not unfold.)

### 2. `Entity#moveEntity(DDD)V` (`b1.7.3` `lq`/`sn`, `1.2.5` `tv`/`nn`) — `fp-reassociation`

- **Official (`b1.7.3` server `lq.a`, offsets 1141–1155):**

```text
  1141: aload_0
  1142: dup
  1143: getfield      #151  // Field ySize:F
  1146: f2d
  1147: dload         28    // stepY
  1149: ldc2_w        #66   // double 0.01d (0x3f847ae147ae147b)
  1152: dadd                // stepY + 0.01D
  1153: dadd                // (double)ySize + (stepY + 0.01D)
  1154: d2f
  1155: putfield      #151  // Field ySize:F
```

- **Fernflower source before the patch (`Entity.java:369`):** `this.ySize = (float)((double)this.ySize + var41 + 0.01D);`
  After the patch: `this.ySize = (float)((double)this.ySize + (var41 + 0.01D));`
- **Recompiled before the patch (`b1.7.3` server `Entity.moveEntity`, offsets 1160–1173):**

```text
  1160: aload_0
  1161: getfield      #73   // Field ySize:F
  1164: f2d
  1165: dload         30    // stepY
  1167: dadd                // (double)ySize + stepY
  1168: ldc2_w        #345  // double 0.01d (0x3f847ae147ae147b)
  1171: dadd                // ((double)ySize + stepY) + 0.01D
  1172: d2f
  1173: putfield      #73   // Field ySize:F
```

- **Numerical witness:** At `ySize = 0.75F` (`0x3f400000`), `stepY = 0.4D`, the intermediate
  double differs by 1 ULP: official `0x3ff28f5c28f5c290` vs recompiled `0x3ff28f5c28f5c28f`.

### 3. `WorldGenBigTree` (`b1.7.3` `fn.a`/`ih.a`, `1.2.5` `jy.a`/`zz.a`) — `fp-reassociation`

- **Official (`b1.7.3` server `fn.a`, offsets 205–226):** evaluates
  `this.scaleWidth * ((double)f * ((double)this.rand.nextFloat() + 0.328D))` (`dadd; dmul; dmul`).
- **Fernflower source before the patch (`WorldGenBigTree.java:53`):**
  `double var11 = this.field_751_j * (double)var8 * ((double)this.random0.nextFloat() + 0.328D);`
  After the patch: `double var11 = this.field_751_j * ((double)var8 * ((double)this.random0.nextFloat() + 0.328D));`
- **Recompiled before the patch (`b1.7.3` server `WorldGenBigTree.func_424_a`, offsets 205–226):** evaluates
  `(this.scaleWidth * (double)f) * ((double)this.rand.nextFloat() + 0.328D)` (`dmul; ... dadd; dmul`).
- **Numerical witness:** For vanilla `scaleWidth = 1.0D`, multiplication by `1.0D` is exact; for
  non-unit `scaleWidth` (e.g., `scaleWidth = 0.618D`, `f = 1.5F`, `r = 0.7F`), official produces
  `0x3fee7e9d8ee21102` while recompiled produces `0x3fee7e9d8ee21103` (1 ULP off).

### 4. `1.2.5` `EntityAIAttackOnCollide#updateTask()V` & `EntityAIOcelotAttack#updateTask()V` — `fp-reassociation`

- **Official (`1.2.5` server `bl.e`, offsets 107–126):**
  `(attacker.width * 2.0F) * (attacker.width * 2.0F)` (`getfield; fconst_2; fmul; getfield; fconst_2; fmul; fmul; f2d`).
- **Fernflower source before the patch:** `double var1 = (double)(this.field_48156_b.width * 2.0F * this.field_48156_b.width * 2.0F);`
  After the patch: `double var1 = (double)(this.field_48156_b.width * 2.0F * (this.field_48156_b.width * 2.0F));`
- **Recompiled before the patch:** `((attacker.width * 2.0F) * attacker.width) * 2.0F` (`getfield; fconst_2; fmul; getfield; fmul; fconst_2; fmul; f2d`).
- **Numerical impact:** Because `2.0F` is an exact power of two, normal finite entity widths round
  identically; only values near float overflow/underflow boundaries can diverge.

## Where the TextureFlamesFX unfolding comes from

The unfolding is not Fernflower and not `javac`. It is the `rdi` stage of RetroMCP's decompile
task, before Fernflower runs:

- RetroMCP 1.2.1 (`9ece383d9bfe993d763d75b503e913f0dfbd8852`),
  `src/main/java/org/mcphackers/mcp/tasks/TaskDecompile.java`, `applyInjector()`, line 161:
  `injector.addTransform(Transform::replaceCommonConstants);`. It runs for every side and has no
  option to turn it off.
- The transform lives in RDI `org.mcphackers.rdi:rdi:1.1` (pinned in RetroMCP's
  `gradle/libs.versions.toml`). `org.mcphackers.rdi.injector.transform.Transform.replaceCommonConstants`
  walks every `ldc` and asks each entry of
  `org.mcphackers.rdi.injector.data.constants.ConstantPool.CONSTANTS` to replace it.
- `ConstantPool.<clinit>` registers `constant().set(0.1F).multiply(0.1F).multiply(106.0F)`. Its
  value is `1.0600001F` (`0x3f87ae15`), so RDI rewrites `ldc 1.0600001f` into
  `ldc 0.1f; ldc 0.1f; fmul; ldc 106.0f; fmul` in `jars/deobfuscated.jar`. The same pool holds
  other readable forms (`0.1F * 0.1F * 100.0F`, `0.1F * 0.1F * 58.8F`, `546.0F * 0.1F * 0.1F * 0.1F`,
  colour fractions such as `192.0F / 255.0F`, and pi forms).

On its own this rewrite is harmless: the expanded sequence yields the same bits, and
`(float)var3 * (0.1F * 0.1F * 106.0F)` is a constant expression that `javac` folds back to
`1.0600001F`. The defect appeared only because Fernflower then printed
`(float)var3 * 0.1F * 0.1F * 106.0F`, which `javac` evaluates left to right. With the
parenthesization patch Fernflower prints `(float)var3 * (0.1F * 0.1F * 106.0F)`, the recompiled
class loads `1.0600001F` again, and the site is gone. RetroMCP is not modified.

## Decompiler patch

`tools/toolchains/fernflower-fp-assoc.patch` changes one condition in
`de.fernflower.modules.decompiler.exps.FunctionExprent.wrapOperandString`. When the right operand
is the same associative operator as its parent, Fernflower used to drop the parentheses. It now
keeps them when the parent expression type is `float` or `double`:

```java
// IEEE-754 + and * are not associative: keep a + (b + c) for float and double
int type = getExprType().type;
parentheses = !ASSOCIATIVITY.contains(funcType) ||
              type == CodeConstants.TYPE_FLOAT || type == CodeConstants.TYPE_DOUBLE;
```

The parent type is the widest operand type, so a `double` parent also keeps `d + (i + j)`.
Integer, long, boolean, bitwise and string-concatenation nesting still prints without
parentheses. Left nesting `(a + b) + c` still prints as `a + b + c`.

`java tools/toolchains/FernflowerOutputCheck.java` (also run by `Bootstrap.java fernflower`,
`retromcp` and `workspace`) compiles a small fixture, decompiles it with the pinned JAR, and fails
unless it reads `var0 + (var2 + var4)` and `var0 * (var2 * var4)` for `double`,
`var0 + (var1 + var2)` and `var0 * (var1 * var2)` for `float`, `var0 + var1 + var2` and
`var0 * var1 * var2` for `int`, and `!(var0 <= var2)` for the NaN patch.

## Running and enforcing

```bash
# Runs inside java tools/harness/Gate.java (both NaN-flip and FP arithmetic checks)
java -Xmx1g -cp .worldline/gate/classes RecompileDefectCheck

# Print every detected site with canonical official vs recompiled expression trees
java -Xmx1g -cp .worldline/gate/classes RecompileDefectCheck --report

# Fail closed if any FP NaN-flip or FP arithmetic defect exists
java -Xmx1g -cp .worldline/gate/classes RecompileDefectCheck --strict

# Check the patched decompiler's output on the fixture
java -Xmx1g tools/toolchains/FernflowerOutputCheck.java
```
