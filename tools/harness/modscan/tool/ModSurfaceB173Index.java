import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.IntInsnNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Official Minecraft Beta 1.7.3 client/server bytecode index, RetroMCP mappings, Babric
 * intermediary bridge, loader/mod hierarchy bridge, and Protocol 14 packet ID table.
 */
final class ModSurfaceB173Index {
  final TinyMappings mappings;
  final Map<String, ClassNode> clientJar;
  final Map<String, ClassNode> serverJar;
  final Map<String, Set<String>> clientMembers;
  final Map<String, Set<String>> serverMembers;
  final Map<String, Set<String>> serverNamedMembers;
  final Set<String> clientNamedClasses = new HashSet<String>();
  final Set<String> serverNamedClasses = new HashSet<String>();
  final ModSurfaceB173Intermediary inter;
  final Map<String, List<String>> clientBridgeSupers = new HashMap<String, List<String>>();
  final Map<String, List<String>> serverBridgeSupers = new HashMap<String, List<String>>();
  final Map<Integer, String> packetIdToNamed = new HashMap<Integer, String>();

  ModSurfaceB173Index(
      Path clientJarPath, Path serverJarPath, Path retroTiny, Path babricIntermediaryJar)
      throws IOException {
    this.mappings = TinyMappings.loadRetroMcp(retroTiny);
    ModSurface125Index base = new ModSurface125Index(clientJarPath, serverJarPath, mappings);
    this.clientJar = base.clientJar;
    this.serverJar = base.serverJar;
    this.clientMembers = base.clientMembers;
    this.serverMembers = base.serverMembers;
    this.serverNamedMembers = base.serverNamedMembers;
    for (String obf : clientJar.keySet()) {
      clientNamedClasses.add(ModSurface125Index.mapOrSelf(mappings.clientToNamed, obf));
    }
    for (String obf : serverJar.keySet()) {
      serverNamedClasses.add(ModSurface125Index.mapOrSelf(mappings.serverToNamed, obf));
    }
    this.inter = new ModSurfaceB173Intermediary(
        babricIntermediaryJar, mappings, clientJar, serverJar, clientMembers, serverMembers);
    extractPacketIds();
  }

  void addHierarchyBridge(ModSurfaceB173Corpus.LoadedCorpus corpus) throws IOException {
    for (ModSurfaceB173Corpus.ArchiveEntry loader : corpus.loaders) {
      ingestBridgeClasses(loader.classes, loader.namespace);
      if (ModSurfaceB173Corpus.NS_INTERMEDIARY.equals(loader.namespace)) {
        ZipReader.ZipContents full = ZipReader.readFile(loader.primaryPath, true);
        for (byte[] nested : full.nestedArchives().values()) {
          ingestBridgeClasses(
              ZipReader.readBytes(nested, false).classes(), ModSurfaceB173Corpus.NS_INTERMEDIARY);
        }
      }
    }
    for (ModSurfaceB173Corpus.ArchiveEntry mod : corpus.mods) {
      ingestBridgeClasses(mod.classes, mod.namespace);
    }
  }

  private void ingestBridgeClasses(Map<String, byte[]> classes, String ns) {
    boolean isInter = ModSurfaceB173Corpus.NS_INTERMEDIARY.equals(ns);
    Map<String, List<String>> target = isInter
        ? inter.bridgeSupers
        : (ModSurfaceB173Corpus.NS_SERVER.equals(ns) ? serverBridgeSupers : clientBridgeSupers);
    Map<String, ClassNode> vanilla = ModSurfaceB173Corpus.NS_SERVER.equals(ns)
        ? serverJar : clientJar;
    for (byte[] bytes : classes.values()) {
      try {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG);
        if (isInter ? inter.interToNamed.containsKey(cn.name) : vanilla.containsKey(cn.name)) {
          continue;
        }
        List<String> parents = new ArrayList<String>();
        if (cn.superName != null) {
          parents.add(cn.superName);
        }
        if (cn.interfaces != null) {
          parents.addAll(cn.interfaces);
        }
        target.put(cn.name, parents);
      } catch (Exception ignored) {
        // Ignore malformed entries.
      }
    }
  }

  String findObfDeclaringThroughBridge(
      String startOwner, String rawKey, Map<String, ClassNode> modNodes, boolean clientSide) {
    if (startOwner == null || startOwner.startsWith("[")) {
      return null;
    }
    Map<String, ClassNode> jar = clientSide ? clientJar : serverJar;
    Map<String, Set<String>> mems = clientSide ? clientMembers : serverMembers;
    Map<String, List<String>> bridge = clientSide ? clientBridgeSupers : serverBridgeSupers;
    Deque<String> queue = new ArrayDeque<String>();
    Set<String> seen = new HashSet<String>();
    queue.add(startOwner);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) {
        continue;
      }
      ClassNode mn = modNodes.get(cur);
      if (mn != null && !jar.containsKey(cur)) {
        if (hasRawMember(mn, rawKey)) {
          return null;
        }
        enqueueParents(queue, mn);
        continue;
      }
      if (jar.containsKey(cur)) {
        String decl = ModSurface125Index.findDeclaring(cur, rawKey, jar, mems);
        if (decl != null) {
          return decl;
        }
        continue;
      }
      if (bridge.containsKey(cur)) {
        queue.addAll(bridge.get(cur));
      }
    }
    return null;
  }

  String findObfOverrideThroughBridge(
      ClassNode cn, String rawKey, Map<String, ClassNode> modNodes, boolean clientSide) {
    Map<String, ClassNode> jar = clientSide ? clientJar : serverJar;
    Map<String, Set<String>> mems = clientSide ? clientMembers : serverMembers;
    Map<String, List<String>> bridge = clientSide ? clientBridgeSupers : serverBridgeSupers;
    Deque<String> queue = new ArrayDeque<String>();
    Set<String> seen = new HashSet<String>();
    enqueueParents(queue, cn);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) {
        continue;
      }
      if (jar.containsKey(cur)) {
        String decl = ModSurface125Index.findDeclaring(cur, rawKey, jar, mems);
        if (decl != null) {
          return decl;
        }
        continue;
      }
      ClassNode mod = modNodes.get(cur);
      if (mod != null) {
        enqueueParents(queue, mod);
      }
      if (bridge.containsKey(cur)) {
        queue.addAll(bridge.get(cur));
      }
    }
    return null;
  }

  static boolean hasRawMember(ClassNode cn, String rawKey) {
    if (rawKey.startsWith("f:") && cn.fields != null) {
      for (FieldNode f : cn.fields) {
        if (("f:" + f.name + ":" + f.desc).equals(rawKey)) {
          return true;
        }
      }
    } else if (rawKey.startsWith("m:") && cn.methods != null) {
      for (MethodNode m : cn.methods) {
        if (("m:" + m.name + ":" + m.desc).equals(rawKey)) {
          return true;
        }
      }
    }
    return false;
  }

  private static void enqueueParents(Deque<String> queue, ClassNode cn) {
    if (cn.superName != null) {
      queue.add(cn.superName);
    }
    if (cn.interfaces != null) {
      queue.addAll(cn.interfaces);
    }
  }

  private void extractPacketIds() {
    String packetObf = mappings.namedToClient.get("net/minecraft/src/Packet");
    ClassNode cn = packetObf == null ? null : clientJar.get(packetObf);
    if (cn == null || cn.methods == null) {
      return;
    }
    for (MethodNode mn : cn.methods) {
      if (!"<clinit>".equals(mn.name) || mn.instructions == null) {
        continue;
      }
      for (AbstractInsnNode insn = mn.instructions.getFirst();
          insn != null; insn = insn.getNext()) {
        if (!(insn instanceof MethodInsnNode)) {
          continue;
        }
        MethodInsnNode mi = (MethodInsnNode) insn;
        if (!packetObf.equals(mi.owner) || !"(IZZLjava/lang/Class;)V".equals(mi.desc)) {
          continue;
        }
        String pktObf = null;
        Integer id = null;
        AbstractInsnNode p = insn.getPrevious();
        for (int s = 0; s < 8 && p != null; s++, p = p.getPrevious()) {
          if (pktObf == null && p instanceof LdcInsnNode
              && ((LdcInsnNode) p).cst instanceof Type) {
            pktObf = ((Type) ((LdcInsnNode) p).cst).getInternalName();
          } else if (p.getOpcode() == Opcodes.BIPUSH || p.getOpcode() == Opcodes.SIPUSH) {
            id = Integer.valueOf(((IntInsnNode) p).operand);
          } else if (p.getOpcode() >= Opcodes.ICONST_0 && p.getOpcode() <= Opcodes.ICONST_5
              && s >= 2) {
            id = Integer.valueOf(p.getOpcode() - Opcodes.ICONST_0);
          } else if (p instanceof LdcInsnNode && ((LdcInsnNode) p).cst instanceof Integer) {
            id = (Integer) ((LdcInsnNode) p).cst;
          }
        }
        if (pktObf != null && id != null && clientJar.containsKey(pktObf)) {
          packetIdToNamed.put(id, ModSurface125Index.mapOrSelf(mappings.clientToNamed, pktObf));
        }
      }
    }
  }
}
