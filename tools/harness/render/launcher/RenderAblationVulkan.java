import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.InsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;
import java.util.List;
import java.util.Map;

/**
 * Extended Vulkan-port defect ablations for {@link RenderAblation}: armor pass, held map canvas,
 * anaglyph color-channel write mask, projected entity shadows, biome grass tint, redstone wire
 * power tint, metadata-driven stair orientation, GUI tooltip backdrop, and particle vertex tint.
 */
final class RenderAblationVulkan {
  private static final String SRC = "net/minecraft/src/";

  static final Map<String, List<RenderAblation.Site>> ENTRIES = Map.ofEntries(
      Map.entry("armor-off", List.of(
          new RenderAblation.Site(SRC + "RenderPlayer", "setArmorModel",
              m -> RenderAblation.beforeReturns(m, Opcodes.IRETURN, new InsnNode(Opcodes.POP),
                  new InsnNode(Opcodes.ICONST_0))))),
      Map.entry("map-canvas-off", List.of(
          new RenderAblation.Site(SRC + "ItemRenderer", "renderItemInFirstPerson",
              RenderAblationVulkan::skipMapCanvas))),
      Map.entry("anaglyph-mask-off", List.of(
          new RenderAblation.Site(SRC + "EntityRenderer", "renderWorld",
              RenderAblationVulkan::unmaskAnaglyph))),
      Map.entry("entity-shadow-off", List.of(
          new RenderAblation.Site(SRC + "Render", "doRenderShadowAndFire",
              RenderAblationVulkan::zeroShadowSize))),
      Map.entry("biome-tint-off", List.of(
          new RenderAblation.Site(SRC + "BlockGrass", "colorMultiplier",
              m -> RenderAblation.beforeReturns(m, Opcodes.IRETURN, new InsnNode(Opcodes.POP),
                  new LdcInsnNode(Integer.valueOf(0xFFFFFF)))))),
      Map.entry("redstone-tint-off", List.of(
          new RenderAblation.Site(SRC + "RenderBlocks", "renderBlockRedstoneWire",
              m -> RenderAblation.floats(m, 10000.0F, 15.0F)))),
      Map.entry("stair-orient-flat", List.of(
          new RenderAblation.Site(SRC + "RenderBlocks", "renderBlockStairs",
              RenderAblationVulkan::zeroBlockMetadata))),
      Map.entry("gui-tooltip-bg-off", List.of(
          new RenderAblation.Site(SRC + "GuiContainer", "drawScreen",
              RenderAblationVulkan::transparentTooltipBg))),
      Map.entry("particle-tint-white", List.of(
          new RenderAblation.Site(SRC + "EntityReddustFX", "<init>",
              RenderAblationVulkan::whiteParticleTint))));

  private RenderAblationVulkan() {
  }

  /** Drops the {@code MapItemRenderer.func_28157_a(EntityPlayer,RenderEngine,MapData)} call. */
  private static int skipMapCanvas(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.owner.equals(SRC + "MapItemRenderer")
          && call.name.equals("func_28157_a")) {
        InsnList list = new InsnList();
        list.add(new InsnNode(Opcodes.POP2));
        list.add(new InsnNode(Opcodes.POP2));
        method.instructions.insert(insn, list);
        method.instructions.remove(insn);
        hits++;
      }
    }
    return hits;
  }

  /** Forces {@code this.shadowSize} to {@code 0.0F} inside {@code doRenderShadowAndFire}. */
  private static int zeroShadowSize(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD
          && field.name.equals("shadowSize") && field.desc.equals("F")) {
        InsnList list = new InsnList();
        list.add(new InsnNode(Opcodes.POP));
        list.add(new InsnNode(Opcodes.FCONST_0));
        method.instructions.insert(insn, list);
        method.instructions.remove(insn);
        hits++;
      }
    }
    return hits;
  }

  /** Every {@code GL11.glColorMask(r,g,b,a)} in {@code renderWorld} becomes {@code (true,true,true,true)}. */
  private static int unmaskAnaglyph(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.owner.equals("org/lwjgl/opengl/GL11")
          && call.name.equals("glColorMask") && call.desc.equals("(ZZZZ)V")) {
        InsnList list = new InsnList();
        for (int i = 0; i < 4; i++) {
          list.add(new InsnNode(Opcodes.POP));
        }
        for (int i = 0; i < 4; i++) {
          list.add(new InsnNode(Opcodes.ICONST_1));
        }
        method.instructions.insertBefore(insn, list);
        hits++;
      }
    }
    return hits;
  }

  /** Forces {@code blockAccess.getBlockMetadata(x, y, z)} to return {@code 0}. */
  private static int zeroBlockMetadata(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof MethodInsnNode call && call.name.equals("getBlockMetadata")
          && call.desc.equals("(III)I")) {
        InsnList list = new InsnList();
        list.add(new InsnNode(Opcodes.POP));
        list.add(new InsnNode(Opcodes.ICONST_0));
        method.instructions.insert(insn, list);
        hits++;
      }
    }
    return hits;
  }

  /** Replaces the {@code 0xC0000000} tooltip backdrop gradient color with {@code 0x00000000}. */
  private static int transparentTooltipBg(MethodNode method) {
    int hits = 0;
    for (AbstractInsnNode insn : method.instructions.toArray()) {
      if (insn instanceof LdcInsnNode ldc && Integer.valueOf(-1073741824).equals(ldc.cst)) {
        ldc.cst = Integer.valueOf(0);
        hits++;
      }
    }
    return hits;
  }

  /** Forces {@code EntityReddustFX} RGB fields to {@code (1, 1, 1)} before returning from init. */
  private static int whiteParticleTint(MethodNode method) {
    if (!"(Lnet/minecraft/src/World;DDDFFFF)V".equals(method.desc)) {
      return 0;
    }
    String fx = SRC + "EntityFX";
    return RenderAblation.beforeReturns(method, Opcodes.RETURN,
        new VarInsnNode(Opcodes.ALOAD, 0), new InsnNode(Opcodes.FCONST_1),
        new FieldInsnNode(Opcodes.PUTFIELD, fx, "particleRed", "F"),
        new VarInsnNode(Opcodes.ALOAD, 0), new InsnNode(Opcodes.FCONST_1),
        new FieldInsnNode(Opcodes.PUTFIELD, fx, "particleGreen", "F"),
        new VarInsnNode(Opcodes.ALOAD, 0), new InsnNode(Opcodes.FCONST_1),
        new FieldInsnNode(Opcodes.PUTFIELD, fx, "particleBlue", "F"));
  }
}
