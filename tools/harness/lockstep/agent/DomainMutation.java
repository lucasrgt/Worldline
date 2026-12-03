import java.util.Map;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.InsnList;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;
import jdk.internal.org.objectweb.asm.tree.VarInsnNode;

/** First-party faults at individual mapped Beta boundaries; selected only in the candidate child. */
final class DomainMutation {
  private static final String MC = "net/minecraft/src/";
  private static final String GEN = "(L" + MC + "World;Ljava/util/Random;III)Z";

  private static final class Site {
    final String owner, method, descriptor, member, hook;
    final int slot;
    Site(String owner, String method, String descriptor, String member, int slot, String hook) {
      this.owner = owner; this.method = method; this.descriptor = descriptor;
      this.member = member; this.slot = slot; this.hook = hook;
    }
    String owner() { return owner; }
    String method() { return method; }
    String descriptor() { return descriptor; }
    String member() { return member; }
    int slot() { return slot; }
    String hook() { return hook; }
  }
  private static Site arg(String owner, String method, String desc, int slot, String hook) {
    return new Site(owner, method, desc, "", slot, hook);
  }
  private static Site insn(String owner, String method, String desc, String member, String hook) {
    return new Site(owner, method, desc, member, -1, hook);
  }

  private static final String WRITE = "(Ljava/io/DataOutputStream;)V";
  private static final Map<String, Site> SITES = sites();

  private static Map<String, Site> sites() { // Java 8 API: the agent also runs in Temurin 8 twins
    Map<String, Site> sites = new java.util.HashMap<String, Site>();
    sites.put("client-swing", insn("EntityPlayer", "swingItem", "()V", "swingProgressInt", "integer"));
    sites.put("client-wheel", arg("InventoryPlayer", "changeCurrentItem", "(I)V", 1, "integer"));
    sites.put("client-jump", insn("EntityLiving", "jump", "()V", "motionY", "jump"));
    sites.put("client-pitch", arg("World", "playSoundAtEntity",
          "(L" + MC + "Entity;Ljava/lang/String;FF)V", 4, "pitch"));
    sites.put("client-damage", arg("EntityPlayer", "damageEntity", "(I)V", 1, "integer"));
    sites.put("wire-time", insn("Packet4UpdateTime", "writePacketData", WRITE, "time", "wide"));
    sites.put("wire-spawn-y", insn("Packet6SpawnPosition", "writePacketData", WRITE, "yPosition", "integer"));
    sites.put("wire-health", insn("Packet8UpdateHealth", "writePacketData", WRITE, "healthMP", "integer"));
    sites.put("wire-prechunk-z", insn("Packet50PreChunk", "writePacketData", WRITE, "yPosition", "integer"));
    sites.put("save-stack-count", arg("NBTTagCompound", "setByte", "(Ljava/lang/String;B)V", 2, "stackCount"));
    sites.put("save-time", arg("NBTTagCompound", "setLong", "(Ljava/lang/String;J)V", 2, "timeTag"));
    sites.put("save-key-order", insn("NBTTagCompound", "writeTagContents",
          "(Ljava/io/DataOutput;)V", "iterator", "keys"));
    sites.put("terrain-ore-size", arg("WorldGenMinable", "<init>", "(II)V", 2, "integer"));
    sites.put("terrain-lake-material", arg("WorldGenLakes", "<init>", "(I)V", 1, "integer"));
    sites.put("terrain-tree-height", insn("WorldGenTrees", "generate", GEN, "nextInt", "integer"));
    sites.put("terrain-cave-seed", insn("MapGenBase", "func_667_a", "(L" + MC + "IChunkProvider;L" + MC
          + "World;II[B)V", "nextLong", "wide"));
    sites.put("terrain-surface", insn("ChunkProviderGenerate", "replaceBlocksForBiome", "(II[B[L"
          + MC + "BiomeGenBase;)V", "topBlock", "integer"));
    sites.put("terrain-decoration-rng", insn("ChunkProviderGenerate", "populate", "(L" + MC + "IChunkProvider;II)V",
          "nextInt", "draw"));
    return sites;
  }

  static boolean supports(String mutant) {
    return SITES.containsKey(mutant);
  }

  static boolean targets(String mutant, String owner) {
    return owner.equals(MC + SITES.get(mutant).owner());
  }

  static int change(String mutant, MethodNode method) {
    Site site = SITES.get(mutant);
    if (!method.name.equals(site.method()) || !method.desc.equals(site.descriptor())) return 0;
    if (site.slot() >= 0) {
      Type type = site.hook().equals("pitch") ? Type.FLOAT_TYPE
          : site.hook().equals("timeTag") ? Type.LONG_TYPE : Type.INT_TYPE;
      InsnList code = new InsnList();
      code.add(new VarInsnNode(type.getOpcode(Opcodes.ILOAD), site.slot()));
      boolean tagged = site.hook().equals("stackCount") || site.hook().equals("timeTag");
      if (tagged) code.add(new VarInsnNode(Opcodes.ALOAD, 1));
      code.add(new LdcInsnNode(mutant));
      code.add(hook(site.hook(), "(" + type + (tagged ? "Ljava/lang/String;" : "") + "Ljava/lang/String;)" + type));
      code.add(new VarInsnNode(type.getOpcode(Opcodes.ISTORE), site.slot()));
      method.instructions.insert(code);
      return 1;
    }
    for (AbstractInsnNode op : method.instructions.toArray()) {
      if (op instanceof FieldInsnNode && ((FieldInsnNode) op).name.equals(site.member())) {
        FieldInsnNode field = (FieldInsnNode) op;
        boolean store = mutant.equals("client-jump") || mutant.equals("client-swing");
        if (field.getOpcode() != (store ? Opcodes.PUTFIELD : Opcodes.GETFIELD)) continue;
        String type = field.desc.equals("B") ? "I" : field.desc;
        InsnList code = callWithName(site, mutant, type, type);
        if (store) method.instructions.insertBefore(op, code);
        else method.instructions.insert(op, code);
        return 1;
      }
      if (!(op instanceof MethodInsnNode) || !((MethodInsnNode) op).name.equals(site.member())) continue;
      MethodInsnNode call = (MethodInsnNode) op;
      if (site.hook().equals("keys") && call.owner.equals("java/util/Collection")
          && call.desc.equals("()Ljava/util/Iterator;")) {
        method.instructions.insertBefore(op, new LdcInsnNode(mutant));
        method.instructions.set(op, hook("keys", "(Ljava/util/Collection;Ljava/lang/String;)Ljava/util/Iterator;"));
        return 1;
      }
      if (!call.owner.equals("java/util/Random")) continue;
      if (site.hook().equals("draw") && call.desc.equals("(I)I")) {
        method.instructions.insertBefore(op, new LdcInsnNode(mutant));
        method.instructions.set(op, hook("draw", "(Ljava/util/Random;ILjava/lang/String;)I"));
        return 1;
      }
      String type = call.desc.equals("(I)I") ? "I" : call.desc.equals("()J") ? "J" : null;
      if (type != null) {
        method.instructions.insert(op, callWithName(site, mutant, type, type));
        return 1;
      }
    }
    return 0;
  }

  private static InsnList callWithName(Site site, String mutant, String input, String output) {
    InsnList code = new InsnList();
    code.add(new LdcInsnNode(mutant));
    code.add(hook(site.hook(), "(" + input + "Ljava/lang/String;)" + output));
    return code;
  }

  private static MethodInsnNode hook(String name, String desc) {
    return new MethodInsnNode(Opcodes.INVOKESTATIC, "DomainHooks", name, desc, false);
  }

  private DomainMutation() {}
}
