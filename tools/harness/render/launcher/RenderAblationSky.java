import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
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
 * The light, darkness, sky, vignette and smooth-lighting defects of {@link RenderAblation}: same
 * contract (mapped twin only, each transform fails closed when it finds no site).
 */
final class RenderAblationSky {
  private static final String SRC = "net/minecraft/src/";

  static final Map<String, List<RenderAblation.Site>> ENTRIES = Map.ofEntries(
      Map.entry("torch-light-15", List.of(
          new RenderAblation.Site(SRC + "Block", "<clinit>",
              m -> RenderAblation.floats(m, 1.0F, 0.9375F)))),
      Map.entry("light-floor", List.of(
          new RenderAblation.Site(SRC + "WorldProvider", "generateLightBrightnessTable",
              m -> RenderAblation.floats(m, 0.15F, 0.05F)))),
      Map.entry("night-skylight", List.of(
          new RenderAblation.Site(SRC + "World", "calculateSkylightSubtracted",
              m -> RenderAblation.floats(m, 8.0F, 11.0F)))),
      Map.entry("night-fog", List.of(
          new RenderAblation.Site(SRC + "WorldProvider", "func_4096_a",
              m -> RenderAblation.floats(m, 0.82F, 0.94F) + RenderAblation.floats(m, 0.18F, 0.06F)
                  + RenderAblation.floats(m, 0.79F, 0.91F)
                  + RenderAblation.floats(m, 0.21F, 0.09F)))),
      Map.entry("star-size", List.of(
          new RenderAblation.Site(SRC + "RenderGlobal", "renderStars",
              m -> RenderAblation.floats(m, 0.5F, 0.25F)))),
      Map.entry("star-count", List.of(
          new RenderAblation.Site(SRC + "RenderGlobal", "renderStars",
              RenderAblationSky::halfStars))),
      Map.entry("star-bright", List.of(
          new RenderAblation.Site(SRC + "World", "getStarBrightness",
              m -> RenderAblation.floats(m, 1.0F, 0.5F)))),
      Map.entry("stars-by-day", List.of(
          new RenderAblation.Site(SRC + "World", "getStarBrightness",
              m -> RenderAblation.beforeReturns(m, Opcodes.FRETURN, new InsnNode(Opcodes.POP),
                  new LdcInsnNode(Float.valueOf(0.5F)))))),
      Map.entry("sun-size", List.of(
          new RenderAblation.Site(SRC + "RenderGlobal", "renderSky",
              m -> storedFloat(m, 30.0F, 40.0F)))),
      Map.entry("moon-size", List.of(
          new RenderAblation.Site(SRC + "RenderGlobal", "renderSky",
              m -> storedFloat(m, 20.0F, 30.0F)))),
      Map.entry("celestial-linear", List.of(
          new RenderAblation.Site(SRC + "WorldProvider", "calculateCelestialAngle",
              RenderAblationSky::uneased))),
      Map.entry("vignette-inverted", List.of(
          new RenderAblation.Site(SRC + "GuiIngame", "renderVignette", m -> RenderAblation.prepend(m,
              new InsnNode(Opcodes.FCONST_1), new VarInsnNode(Opcodes.FLOAD, 1),
              new InsnNode(Opcodes.FSUB), new VarInsnNode(Opcodes.FSTORE, 1))))),
      Map.entry("vignette-fast", List.of(
          new RenderAblation.Site(SRC + "GuiIngame", "renderGameOverlay",
              RenderAblationSky::fancyAlways))),
      Map.entry("ao-face-weight", List.of(
          new RenderAblation.Site(SRC + "RenderBlocks", "renderStandardBlockWithAmbientOcclusion",
              RenderAblationSky::faceWeight))));

  private RenderAblationSky() {
  }

  /** {@code var = FROM}: only constants stored straight into a local (not the anaglyph mixes). */
  private static int storedFloat(MethodNode method, float from, float to) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Float value
          && value.floatValue() == from && insn.getNext().getOpcode() == Opcodes.FSTORE) {
        ldc.cst = Float.valueOf(to);
        hits++;
      }
    }
    return hits;
  }

  /** The 1500 star attempts of {@code renderStars} become 750. */
  private static int halfStars(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof IntInsnNode push && push.getOpcode() == Opcodes.SIPUSH
          && push.operand == 1500) {
        push.operand = 750;
        hits++;
      }
    }
    return hits;
  }

  /** Returns the time fraction kept before the cosine easing ({@code fload x; fstore y}). */
  private static int uneased(MethodNode method) {
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof VarInsnNode store && store.getOpcode() == Opcodes.FSTORE
          && insn.getPrevious() instanceof VarInsnNode load && load.getOpcode() == Opcodes.FLOAD) {
        return RenderAblation.beforeReturns(method, Opcodes.FRETURN, new InsnNode(Opcodes.POP),
            new VarInsnNode(Opcodes.FLOAD, store.var));
      }
    }
    return 0;
  }

  /** The overlay's {@code Minecraft.isFancyGraphicsEnabled()} check reads true. */
  private static int fancyAlways(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.name.equals("isFancyGraphicsEnabled")) {
        method.instructions.set(insn, new InsnNode(Opcodes.ICONST_1));
        hits++;
      }
    }
    return hits;
  }

  /** Each {@code (a + b + c + face) / 4} vertex average becomes {@code (a + b + c + 2 face) / 5}. */
  private static int faceWeight(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (!(insn instanceof LdcInsnNode ldc && Float.valueOf(4.0F).equals(ldc.cst)
          && insn.getNext().getOpcode() == Opcodes.FDIV)) {
        continue;
      }
      AbstractInsnNode at = insn.getPrevious();
      for (int back = 0; back < 12 && at != null; back++, at = at.getPrevious()) {
        if (at instanceof FieldInsnNode field && field.name.startsWith("aoLightValue")) {
          InsnList list = new InsnList();
          list.add(new VarInsnNode(Opcodes.ALOAD, 0));
          list.add(new FieldInsnNode(Opcodes.GETFIELD, field.owner, field.name, field.desc));
          list.add(new InsnNode(Opcodes.FADD));
          method.instructions.insertBefore(insn, list);
          ldc.cst = Float.valueOf(5.0F);
          hits++;
          break;
        }
      }
    }
    return hits == 24 ? hits : 0;
  }
}
