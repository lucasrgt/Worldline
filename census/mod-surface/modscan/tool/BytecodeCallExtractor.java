import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Extracts registration calls, numeric default IDs, packets, and dependencies from method
 * instruction streams across ModLoader, ModLoaderMp, Forge (b1.7.3 &amp; 1.2.5), and StationAPI.
 */
final class BytecodeCallExtractor {
  private BytecodeCallExtractor() {
  }

  record Sink(
      ScanModels.ArchiveUnit unit,
      String ownerMod,
      Set<String> blocks,
      Set<String> items,
      Set<String> entities,
      Set<String> tileEntities,
      Set<String> packets,
      Set<String> deps,
      Set<String> loaderHints,
      List<ScanModels.IdClaim> claims) {
  }

  static void scanMethod(ClassNode node, MethodNode method, Sink sink) {
    List<Object> window = new ArrayList<>();
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      Object lit = literalOf(insn);
      if (lit != null) {
        window.add(lit);
        if (window.size() > 6) window.remove(0);
        continue;
      }
      if (!(insn instanceof MethodInsnNode call)) continue;
      handleCall(node, call, window, sink);
      window.clear();
    }
  }

  private static void handleCall(
      ClassNode node, MethodInsnNode call, List<Object> w, Sink s) {
    String o = call.owner;
    String n = call.name;
    if ("ModLoader".equals(o)) {
      handleModLoader(node, n, w, s);
      return;
    }
    if ("ModLoaderMp".equals(o)) {
      handleModLoaderMp(node, n, w, s);
      return;
    }
    if ("Packet230ModLoader".equals(o)) {
      s.packets().add("0xE6:Packet230ModLoader");
      s.deps().add("ModLoaderMp");
    } else if ("ki".equals(o) && "a".equals(n) && call.desc.startsWith("(I")
        && call.desc.contains("Ljava/lang/Class;")) {
      Integer id = firstInt(w);
      String cls = lastClass(w);
      if (id != null) {
        s.packets().add(String.format(Locale.ROOT, "0x%02X(%d):%s", id, id, cls != null ? cls : "?"));
        s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
            s.ownerMod(), "packet", cls != null ? cls : node.name, id.toString(), "bytecode"));
      }
    } else if ("forge/Configuration".equals(o)) {
      handleForgeConfig(n, w, s);
    } else if (o.startsWith("forge/")) {
      s.loaderHints().add("Forge");
      s.deps().add("Forge");
      if ("registerEntity".equals(n)) {
        String cls = lastClass(w);
        Integer id = firstInt(w);
        if (cls != null) s.entities().add(cls);
        if (id != null) {
          s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
              s.ownerMod(), "entity", cls != null ? cls : node.name, id.toString(), "bytecode"));
        }
      }
    } else {
      handleOtherApis(node, call, w, s);
    }
  }

  private static final Set<String> ML_125_RENAMED = Set.of(
      "registerBlock", "registerEntityID", "registerTileEntity", "registerPacketChannel",
      "addName", "addRecipe", "addShapelessRecipe", "addSmelting", "addLocalization",
      "addArmor", "addSpawn", "addAchievementDesc", "openGUI", "setInGameHook", "setInGUIHook");

  private static void handleModLoader(ClassNode node, String n, List<Object> w, Sink s) {
    if (ML_125_RENAMED.contains(n)) {
      s.loaderHints().add("ModLoader-1.2.5");
    } else if (Character.isUpperCase(n.charAt(0))) {
      s.loaderHints().add("ModLoader-b1.7.3");
    } else {
      s.loaderHints().add("ModLoader");
    }
    s.deps().add("ModLoader");
    if ("isModLoaded".equals(n)) {
      String mod = lastString(w);
      if (mod != null) s.deps().add("mod:" + mod);
    } else if ("RegisterEntityID".equals(n) || "registerEntityID".equals(n)) {
      String name = lastString(w);
      Integer id = lastInt(w);
      String cls = lastClass(w);
      s.entities().add(name != null ? name : (cls != null ? cls : "entity"));
      if (id != null) {
        s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
            s.ownerMod(), "entity", name != null ? name : (cls != null ? cls : node.name),
            id.toString(), "bytecode"));
      }
    } else if ("RegisterTileEntity".equals(n) || "registerTileEntity".equals(n)) {
      String name = lastString(w);
      String cls = lastClass(w);
      s.tileEntities().add(name != null ? name : (cls != null ? cls : "tile"));
    } else if ("registerPacketChannel".equals(n)) {
      String ch = lastString(w);
      s.packets().add("0xFA:" + (ch != null ? ch : "channel"));
      if (ch != null) {
        s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
            s.ownerMod(), "packet-channel", ch, ch, "bytecode"));
      }
    }
  }

  private static void handleModLoaderMp(ClassNode node, String n, List<Object> w, Sink s) {
    s.loaderHints().add("ModLoaderMp");
    s.deps().add("ModLoaderMp");
    if ("SendPacket".equals(n)) s.packets().add("0xE6:Packet230ModLoader");
    if ("RegisterNetClientHandlerEntity".equals(n)) {
      Integer id = lastInt(w);
      String cls = lastClass(w);
      if (cls != null) s.entities().add(cls);
      if (id != null) {
        s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
            s.ownerMod(), "entity-mp", cls != null ? cls : node.name, id.toString(), "bytecode"));
      }
    }
  }

  private static void handleForgeConfig(String n, List<Object> w, Sink s) {
    s.loaderHints().add("Forge");
    s.deps().add("Forge");
    if ("getOrCreateBlockIdProperty".equals(n)) {
      String key = lastString(w);
      Integer id = lastInt(w);
      if (key != null && id != null) {
        s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
            s.ownerMod(), "block", key, id.toString(), "forge-cfg-default"));
      }
    } else if ("getOrCreateIntProperty".equals(n)) {
      String key = firstString(w);
      String cat = secondString(w);
      Integer id = lastInt(w);
      if (key != null && id != null) {
        String kind = ConfigParser.inferIdKind(key, cat == null ? "" : cat, id);
        if (kind != null) {
          s.claims().add(new ScanModels.IdClaim(s.unit().archiveId(), s.unit().displayName(),
              s.ownerMod(), kind, key, id.toString(), "forge-cfg-default"));
        }
      }
    }
  }

  private static void handleOtherApis(
      ClassNode node, MethodInsnNode call, List<Object> w, Sink s) {
    String o = call.owner;
    String n = call.name;
    if (o.equals("SAPI") || o.startsWith("shockahpi/")) s.deps().add("ShockAhPI");
    else if (o.equals("PlayerAPI") || o.equals("PlayerBase")) s.deps().add("PlayerAPI");
    else if (o.equals("ModSettingScreen") || o.equals("GuiApiHelper")) s.deps().add("GuiAPI");
    else if (o.equals("IDResolver")) s.deps().add("IDResolver");
    else if (o.equals("OverrideAPI")) s.deps().add("OverrideAPI");
    else if (o.startsWith("codechicken/core/")) {
      s.deps().add("CodeChickenCore");
      if (o.equals("codechicken/core/PacketCustom")) s.packets().add("0xFA:PacketCustom");
    } else if ("setTranslationKey".equals(n)) {
      String key = lastString(w);
      if (key != null && call.desc.endsWith("Lnet/minecraft/class_17;")) {
        s.blocks().add("id:" + key);
      } else if (key != null && call.desc.endsWith("Lnet/minecraft/class_124;")) {
        s.items().add("id:" + key);
      }
    } else if (o.endsWith("BlockEntityRegisterEvent") && "register".equals(n)) {
      String id = lastString(w);
      String cls = lastClass(w);
      s.tileEntities().add(id != null ? id : (cls != null ? cls : "be"));
    } else if (o.endsWith("EntityRegisterEvent") && "register".equals(n)) {
      String id = lastString(w);
      String cls = lastClass(w);
      s.entities().add(id != null ? id : (cls != null ? cls : "entity"));
    } else if (o.endsWith("/MessagePacket") || o.endsWith("/PacketHelper")
        || o.endsWith("/PacketTypeRegistry")) {
      s.packets().add("stapi:MessagePacket/PacketType");
    } else if (o.endsWith("/Namespace") && "id".equals(n)) {
      String id = lastString(w);
      if (id != null && node.name.toLowerCase(Locale.ROOT).contains("packet")) {
        s.packets().add("stapi:" + id);
      }
    }
  }

  static Integer constInt(AbstractInsnNode insn) {
    int op = insn.getOpcode();
    if (op >= Opcodes.ICONST_M1 && op <= Opcodes.ICONST_5) return op - Opcodes.ICONST_0;
    if (insn instanceof IntInsnNode ii && (op == Opcodes.BIPUSH || op == Opcodes.SIPUSH)) {
      return ii.operand;
    }
    if (insn instanceof LdcInsnNode ldc && ldc.cst instanceof Integer iv) return iv;
    return null;
  }

  private static Object literalOf(AbstractInsnNode insn) {
    Integer iv = constInt(insn);
    if (iv != null) return iv;
    if (insn instanceof LdcInsnNode ldc
        && (ldc.cst instanceof String || ldc.cst instanceof Type || ldc.cst instanceof Integer)) {
      return ldc.cst;
    }
    return null;
  }

  private static String firstString(List<Object> w) {
    for (Object o : w) if (o instanceof String s) return s;
    return null;
  }

  private static String secondString(List<Object> w) {
    int seen = 0;
    for (Object o : w) if (o instanceof String s && ++seen == 2) return s;
    return null;
  }

  private static String lastString(List<Object> w) {
    for (int i = w.size() - 1; i >= 0; i--) if (w.get(i) instanceof String s) return s;
    return null;
  }

  private static Integer firstInt(List<Object> w) {
    for (Object o : w) if (o instanceof Integer iv) return iv;
    return null;
  }

  private static Integer lastInt(List<Object> w) {
    for (int i = w.size() - 1; i >= 0; i--) if (w.get(i) instanceof Integer iv) return iv;
    return null;
  }

  private static String lastClass(List<Object> w) {
    for (int i = w.size() - 1; i >= 0; i--) {
      if (w.get(i) instanceof Type t) return t.getInternalName();
    }
    return null;
  }
}
