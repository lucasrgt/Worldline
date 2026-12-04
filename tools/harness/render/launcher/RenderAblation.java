import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;
import java.util.List;
import java.util.Map;

/**
 * Load-time deliberate defects for {@code RenderOracle.java calibrate}. Each ablation rewrites
 * RetroMCP-named classes of the mapped twin only (the official JAR has other names, and
 * {@code RenderLauncher} refuses an ablation for any other main class). A transform that finds
 * none of its sites fails closed, so a renamed method cannot turn an ablation into a no-op.
 */
final class RenderAblation {
  private static final String SRC = "net/minecraft/src/";
  private static final String HOOKS = "RenderAblationHooks";

  /** One method transform: returns how many sites it changed. */
  interface Edit {
    int apply(MethodNode method);
  }

  record Site(String owner, String method, Edit edit) {}

  /** GL-level ablations live in {@code org.lwjgl.opengl.GL11}; they need no class edits. */
  static final List<String> GL_LEVEL = List.of("no-fog", "no-vignette", "fog-color");

  private static final Map<String, List<Site>> CORE = Map.ofEntries(
      Map.entry("gui-item-light-flat", List.of(
          new Site(SRC + "GuiContainer", "drawScreen", RenderAblation::flatItemLight),
          new Site(SRC + "GuiIngame", "renderGameOverlay", RenderAblation::flatItemLight))),
      Map.entry("face-shade-flat", List.of(
          new Site(SRC + "RenderBlocks", "renderStandardBlockWithAmbientOcclusion",
              m -> floats(m, 1.0F, 0.5F, 0.6F, 0.8F)),
          new Site(SRC + "RenderBlocks", "renderStandardBlockWithColorMultiplier",
              m -> floats(m, 1.0F, 0.5F, 0.6F, 0.8F)))),
      Map.entry("light-linear", List.of(
          new Site(SRC + "WorldProvider", "generateLightBrightnessTable", RenderAblation::linear),
          new Site(SRC + "WorldProviderHell", "generateLightBrightnessTable",
              RenderAblation::linear))),
      Map.entry("ao-inverted", List.of(
          new Site("net/minecraft/client/Minecraft", "isAmbientOcclusionEnabled",
              m -> beforeReturns(m, Opcodes.IRETURN, new InsnNode(Opcodes.ICONST_1),
                  new InsnNode(Opcodes.IXOR))))),
      Map.entry("fog-start", List.of(
          new Site(SRC + "EntityRenderer", "setupFog", m -> floats(m, 0.5F, 0.25F)))),
      Map.entry("sky-temperature", List.of(
          new Site(SRC + "World", "func_4079_a", RenderAblation::fixedSkyTemperature))),
      Map.entry("sunrise-off", List.of(
          new Site(SRC + "WorldProvider", "calcSunriseSunsetColors",
              m -> beforeReturns(m, Opcodes.ARETURN, new InsnNode(Opcodes.POP),
                  new InsnNode(Opcodes.ACONST_NULL))))),
      Map.entry("water-ice-pass0", List.of(
          new Site(SRC + "BlockFluid", "getRenderBlockPass", RenderAblation::passZero),
          new Site(SRC + "BlockIce", "getRenderBlockPass", RenderAblation::passZero))),
      Map.entry("leaves-fast", List.of(
          new Site(SRC + "BlockLeaves", "setGraphicsLevel", m -> prepend(m,
              new InsnNode(Opcodes.ICONST_0), new VarInsnNode(Opcodes.ISTORE, 1))))),
      Map.entry("cloud-height", List.of(
          new Site(SRC + "WorldProvider", "getCloudHeight", m -> floats(m, 128.0F, 108.0F)))),
      Map.entry("cloud-speed", List.of(
          new Site(SRC + "RenderGlobal", "renderClouds", m -> floats(m, 0.06F, 0.03F)),
          new Site(SRC + "RenderGlobal", "renderCloudsFancy", m -> floats(m, 0.06F, 0.03F)))),
      Map.entry("item-spin", List.of(
          new Site(SRC + "RenderItem", "doRenderItem", m -> floats(m, 10.0F, 20.0F)))),
      Map.entry("item-bob", List.of(
          new Site(SRC + "RenderItem", "doRenderItem", m -> floats(m, 5.0F, 10.0F)))),
      Map.entry("hotbar-offset", List.of(
          new Site(SRC + "GuiIngame", "renderGameOverlay", RenderAblation::hotbarOffset))),
      Map.entry("font-shadow-off", List.of(
          new Site(SRC + "FontRenderer", "drawStringWithShadow", RenderAblation::noShadow))),
      Map.entry("hurt-tint-off", List.of(
          new Site(SRC + "RenderLiving", "doRenderLiving", m -> floats(m, 0.0F, 0.4F)))),
      Map.entry("crack-reverse", List.of(
          new Site(SRC + "RenderGlobal", "drawBlockBreaking", RenderAblation::reverseCrack))));

  private static final Map<String, List<Site>> ABLATIONS = merged();

  private RenderAblation() {
  }

  private static Map<String, List<Site>> merged() {
    Map<String, List<Site>> all = new java.util.HashMap<>(CORE);
    for (Map<String, List<Site>> extra : List.of(RenderAblationSky.ENTRIES,
        RenderAblationVulkan.ENTRIES)) {
      for (Map.Entry<String, List<Site>> entry : extra.entrySet()) {
        if (all.put(entry.getKey(), entry.getValue()) != null) {
          throw new IllegalStateException("duplicate ablation " + entry.getKey());
        }
      }
    }
    return Map.copyOf(all);
  }

  /** Names of every load-time and GL-level ablation, for the calibrate runner's checks. */
  static boolean known(String name) {
    return ABLATIONS.containsKey(name) || GL_LEVEL.contains(name);
  }

  /** Rewrites {@code bytes} for ablation {@code name}; untouched classes come back unchanged. */
  static byte[] apply(String name, byte[] bytes) {
    if (GL_LEVEL.contains(name)) {
      return bytes;
    }
    List<Site> sites = ABLATIONS.get(name);
    if (sites == null) {
      throw new IllegalStateException("unknown ablation " + name);
    }
    ClassNode node = new ClassNode();
    new ClassReader(bytes).accept(node, 0);
    int changed = 0;
    for (Site site : sites) {
      if (!site.owner.equals(node.name)) {
        continue;
      }
      int hits = 0;
      for (MethodNode method : node.methods) {
        if (method.name.equals(site.method)) {
          hits += site.edit.apply(method);
        }
      }
      if (hits == 0) {
        throw new IllegalStateException("ablation " + name + " found no site in "
            + site.owner + "." + site.method);
      }
      System.out.println("ablation " + name + " " + site.owner + "." + site.method
          + " sites=" + hits);
      changed += hits;
    }
    if (changed == 0) {
      return bytes;
    }
    ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
    node.accept(writer);
    return writer.toByteArray();
  }

  static int floats(MethodNode method, float to, float... from) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Float value) {
        for (float f : from) {
          if (value.floatValue() == f) {
            method.instructions.set(insn, new LdcInsnNode(Float.valueOf(to)));
            hits++;
            break;
          }
        }
      }
    }
    return hits;
  }

  static int beforeReturns(MethodNode method, int opcode, AbstractInsnNode... code) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn.getOpcode() == opcode) {
        InsnList list = new InsnList();
        for (AbstractInsnNode c : code) {
          list.add(c.clone(null));
        }
        method.instructions.insertBefore(insn, list);
        hits++;
      }
    }
    return hits;
  }

  static int prepend(MethodNode method, AbstractInsnNode... code) {
    InsnList list = new InsnList();
    for (AbstractInsnNode c : code) {
      list.add(c);
    }
    method.instructions.insert(list);
    return 1;
  }

  /** The two GUI item-light calls become the lighting-off call: every face gets one colour. */
  private static int flatItemLight(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.owner.equals(SRC + "RenderHelper")
          && call.name.equals("enableStandardItemLighting")) {
        call.name = "disableStandardItemLighting";
        hits++;
      }
    }
    return hits;
  }

  /** Beta's light curve replaced by a straight line between the same end points. */
  private static int linear(MethodNode method) {
    return beforeReturns(method, Opcodes.RETURN, new VarInsnNode(Opcodes.ALOAD, 0),
        new FieldInsnNode(Opcodes.GETFIELD, SRC + "WorldProvider", "lightBrightnessTable", "[F"),
        new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, "linearLight", "([F)V", false));
  }

  /** The biome temperature argument of the sky colour replaced by 0 (one sky for every biome). */
  private static int fixedSkyTemperature(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.name.equals("getSkyColorByTemp")) {
        InsnList list = new InsnList();
        list.add(new InsnNode(Opcodes.POP));
        list.add(new InsnNode(Opcodes.FCONST_0));
        method.instructions.insertBefore(insn, list);
        hits++;
      }
    }
    return hits;
  }

  /** Water and ice drawn in the opaque pass: no blending, alpha-tested like solid blocks. */
  private static int passZero(MethodNode method) {
    return beforeReturns(method, Opcodes.IRETURN, new InsnNode(Opcodes.POP),
        new InsnNode(Opcodes.ICONST_0));
  }

  /** {@code w / 2 - 91 - 1 + slot * 20}: the {@code - 1} dropped, two pixels right at scale 2. */
  private static int hotbarOffset(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      AbstractInsnNode sub = insn.getNext();
      AbstractInsnNode one = sub == null ? null : sub.getNext();
      AbstractInsnNode sub2 = one == null ? null : one.getNext();
      if (insn instanceof IntInsnNode push && push.getOpcode() == Opcodes.BIPUSH
          && push.operand == 91 && sub.getOpcode() == Opcodes.ISUB
          && one.getOpcode() == Opcodes.ICONST_1 && sub2 != null
          && sub2.getOpcode() == Opcodes.ISUB) {
        method.instructions.set(one, new InsnNode(Opcodes.ICONST_0));
        hits++;
      }
    }
    return hits;
  }

  /** {@code drawStringWithShadow} skips its shadow {@code renderString} call (six argument slots). */
  private static int noShadow(MethodNode method) {
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.name.equals("renderString")) {
        InsnList list = new InsnList();
        for (int i = 0; i < 3; i++) {
          list.add(new InsnNode(Opcodes.POP2));
        }
        method.instructions.insert(insn, list);
        method.instructions.remove(insn);
        return 1;
      }
    }
    return 0;
  }

  /** {@code 240 + (int) (damagePartialTime * 10)} becomes {@code 240 + (9 - stage)}. */
  private static int reverseCrack(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      AbstractInsnNode next = insn.getNext();
      if (insn.getOpcode() == Opcodes.F2I && next != null && next.getOpcode() == Opcodes.IADD) {
        InsnList list = new InsnList();
        list.add(new IntInsnNode(Opcodes.BIPUSH, 9));
        list.add(new InsnNode(Opcodes.SWAP));
        list.add(new InsnNode(Opcodes.ISUB));
        method.instructions.insert(insn, list);
        hits++;
      }
    }
    return hits;
  }
}
