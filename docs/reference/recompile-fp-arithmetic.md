---
title: Float and double arithmetic recompile defects
description: Bytecode-verified catalog of float/double constant-unfolding and reassociation defects across official Beta 1.7.3 and 1.2.5 JARs versus RetroMCP-recompiled classes.
status: stable
since: 2.0
---

# Float and double arithmetic recompile defects

Alongside floating-point NaN-bias comparison inversions (see [Recompile defects](../concepts/recompile-defects.md)),
RetroMCP's `RDInjector` + Fernflower + `javac` pipeline alters floating-point arithmetic
evaluation trees in **13 methods across 21,905 checked methods** over all four official JARs
(`b1.7.3` server, `b1.7.3` client, `1.2.5` server, `1.2.5` client).

Worldline does **not** patch the decompiler for this defect class here; instead,
`tools/harness/BytecodeFpArithmetic.java`, `tools/harness/BytecodeFpStack.java`, and
`tools/harness/RecompileFpArithAudit.java` (invoked by `RecompileDefectCheck` on every
`java tools/harness/Gate.java` run) detect, classify, and enforce a strict 1-to-1 baseline in
`quality/recompile-fp-arith-defects.tsv` so every site is tracked for upstream decompiler fixes
and no new arithmetic divergence can enter silently.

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

| Game | Side | Official JAR vs RetroMCP `bin/` | Methods checked | Defects | Breakdown by kind |
| --- | --- | --- | ---: | ---: | --- |
| `b1.7.3` | `server` | `minecraft-b1.7.3-server.jar` vs `b1.7.3/minecraft_server/bin` | 3,417 | 2 | 2 `fp-reassociation` |
| `b1.7.3` | `client` | `minecraft-b1.7.3-client.jar` vs `b1.7.3/minecraft/bin` | 5,055 | 2 | 2 `fp-reassociation` |
| `1.2.5` | `server` | `minecraft-1.2.5-server.jar` vs `1.2.5/minecraft_server/bin` | 5,787 | 4 | 4 `fp-reassociation` |
| `1.2.5` | `client` | `minecraft-1.2.5-client.jar` vs `1.2.5/minecraft/bin` | 7,646 | 5 | 1 `constant-unfolding`, 4 `fp-reassociation` |
| **Total** | **4 targets** | **All official-vs-recompiled pairs** | **21,905** | **13** | **1 `constant-unfolding`, 12 `fp-reassociation`** |

Zero `literal-precision` and zero `op-sequence-diff` defects were found across all 21,905 methods
and all class-level `final` float/double field constants.

## Complete catalog of all 13 detected sites

Baseline source: `quality/recompile-fp-arith-defects.tsv`.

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
site #12 (`1.2.5` client `TextureFlamesFX.onTick()`), this combines with `RDInjector`'s constant
unfolder.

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

- **Fernflower decompiled source (`TextureFlamesFX.java:30`):**

```java
this.field_1132_h[var1 + var2 * 16] = var4 / ((float)var3 * 0.1F * 0.1F * 106.0F);
```

- **Recompiled `local/workspaces/1.2.5/minecraft/bin` (`TextureFlamesFX.onTick()`):**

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

- **Numerical impact (1 ULP live divergence during fire animation):**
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

- **Fernflower source (`Entity.java:369`):** `this.ySize = (float)((double)this.ySize + var41 + 0.01D);`
- **Recompiled (`b1.7.3` server `Entity.moveEntity`, offsets 1160–1173):**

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
- **Fernflower source (`WorldGenBigTree.java:53`):**
  `double var11 = this.field_751_j * (double)var8 * ((double)this.random0.nextFloat() + 0.328D);`
- **Recompiled (`b1.7.3` server `WorldGenBigTree.func_424_a`, offsets 205–226):** evaluates
  `(this.scaleWidth * (double)f) * ((double)this.rand.nextFloat() + 0.328D)` (`dmul; ... dadd; dmul`).
- **Numerical witness:** For vanilla `scaleWidth = 1.0D`, multiplication by `1.0D` is exact; for
  non-unit `scaleWidth` (e.g., `scaleWidth = 0.618D`, `f = 1.5F`, `r = 0.7F`), official produces
  `0x3fee7e9d8ee21102` while recompiled produces `0x3fee7e9d8ee21103` (1 ULP off).

### 4. `1.2.5` `EntityAIAttackOnCollide#updateTask()V` & `EntityAIOcelotAttack#updateTask()V` — `fp-reassociation`

- **Official (`1.2.5` server `bl.e`, offsets 107–126):**
  `(attacker.width * 2.0F) * (attacker.width * 2.0F)` (`getfield; fconst_2; fmul; getfield; fconst_2; fmul; fmul; f2d`).
- **Fernflower source:** `double var1 = (double)(this.field_48156_b.width * 2.0F * this.field_48156_b.width * 2.0F);`
- **Recompiled:** `((attacker.width * 2.0F) * attacker.width) * 2.0F` (`getfield; fconst_2; fmul; getfield; fmul; fconst_2; fmul; f2d`).
- **Numerical impact:** Because `2.0F` is an exact power of two, normal finite entity widths round
  identically; only values near float overflow/underflow boundaries can diverge.

## Running and enforcing

```bash
# Runs inside java tools/harness/Gate.java (both NaN-flip and FP arithmetic checks)
java -Xmx1g -cp .worldline/gate/classes RecompileDefectCheck

# Print every detected site with canonical official vs recompiled expression trees
java -Xmx1g -cp .worldline/gate/classes RecompileDefectCheck --report

# Fail closed if any FP NaN-flip or FP arithmetic defect exists
java -Xmx1g -cp .worldline/gate/classes RecompileDefectCheck --strict
```
