import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldInsnNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Indexes official Minecraft client and server JARs with ASM, mapping Mojang classes and members
 * through {@link TinyMappings} while recording bytecode-level facts (integer constants, field and
 * class references, and static array sizes) for empirical cross-era comparison.
 */
final class EraJarIndex {
  final TinyMappings mappings;
  final Map<String, ClassNode> clientRaw = new HashMap<>();
  final Map<String, Set<String>> clientRawMembers = new HashMap<>();
  final Map<String, EraDeltaModels.ClassInfo> namedClasses = new TreeMap<>();

  private EraJarIndex(TinyMappings mappings) {
    this.mappings = mappings;
  }

  static EraJarIndex load(Path clientJar, Path serverJar, TinyMappings mappings)
      throws IOException {
    EraJarIndex index = new EraJarIndex(mappings);
    if (clientJar != null && Files.isRegularFile(clientJar)) {
      index.ingestJar(clientJar, true);
    }
    if (serverJar != null && Files.isRegularFile(serverJar)) {
      index.ingestJar(serverJar, false);
    }
    return index;
  }

  private void ingestJar(Path jar, boolean client) throws IOException {
    ZipReader.ZipContents contents = ZipReader.readFile(jar, false);
    Map<String, ClassNode> sideRaw = new HashMap<>();
    for (Map.Entry<String, byte[]> entry : contents.classes().entrySet()) {
      ClassNode node = new ClassNode();
      new ClassReader(entry.getValue()).accept(
          node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
      if (isBundledLibrary(node.name)) continue;
      sideRaw.put(node.name, node);
      if (client) {
        clientRaw.put(node.name, node);
        Set<String> rawMems = new HashSet<>();
        if (node.fields != null) {
          for (FieldNode f : node.fields) rawMems.add("f:" + f.name + ":" + f.desc);
        }
        if (node.methods != null) {
          for (MethodNode m : node.methods) rawMems.add("m:" + m.name + ":" + m.desc);
        }
        clientRawMembers.put(node.name, rawMems);
      }
    }
    Map<String, String> c2n = client ? mappings.clientToNamed : mappings.serverToNamed;
    Map<String, String> f2n = client ? mappings.clientFieldToNamed : mappings.serverFieldToNamed;
    Map<String, String> m2n = client ? mappings.clientMethodToNamed : mappings.serverMethodToNamed;
    Map<String, Set<String>> altF = client
        ? mappings.extraClientFieldNames : mappings.extraServerFieldNames;
    Map<String, Set<String>> altM = client
        ? mappings.extraClientMethodNames : mappings.extraServerMethodNames;

    for (ClassNode node : sideRaw.values()) {
      String namedCls = c2n.getOrDefault(node.name, node.name);
      if (isBundledLibrary(namedCls)) continue;
      EraDeltaModels.ClassInfo info =
          namedClasses.computeIfAbsent(namedCls, EraDeltaModels.ClassInfo::new);
      if (client) info.clientObf = node.name;
      else info.serverObf = node.name;
      if (node.superName != null && info.superNamed == null) {
        info.superNamed = c2n.getOrDefault(node.superName, node.superName);
      }
      if (node.interfaces != null) {
        for (String iface : node.interfaces) {
          info.interfacesNamed.add(c2n.getOrDefault(iface, iface));
        }
      }
      ingestFields(node, info, c2n, f2n, altF, client);
      ingestMethods(node, info, sideRaw, c2n, f2n, m2n, altM, client);
    }
  }

  private static void ingestFields(
      ClassNode node,
      EraDeltaModels.ClassInfo info,
      Map<String, String> c2n,
      Map<String, String> f2n,
      Map<String, Set<String>> altF,
      boolean client) {
    if (node.fields == null) return;
    for (FieldNode field : node.fields) {
      String obfKey = node.name + "#" + field.name + ":" + field.desc;
      String mapped = f2n.getOrDefault(obfKey, field.name);
      String desc = TinyMappings.remapDescriptor(field.desc, c2n);
      Set<String> alts = altF.getOrDefault(obfKey, Set.of());
      mergeMember(info, "f", mapped, desc, field.name, alts,
          Set.of(), Set.of(), Set.of(), client);
    }
  }

  private static void ingestMethods(
      ClassNode node,
      EraDeltaModels.ClassInfo info,
      Map<String, ClassNode> sideRaw,
      Map<String, String> c2n,
      Map<String, String> f2n,
      Map<String, String> m2n,
      Map<String, Set<String>> altM,
      boolean client) {
    if (node.methods == null) return;
    for (MethodNode method : node.methods) {
      String mapped = resolveMethodName(node.name, method.name, method.desc, sideRaw, m2n);
      String desc = TinyMappings.remapDescriptor(method.desc, c2n);
      String obfKey = node.name + "#" + method.name + ":" + method.desc;
      Set<String> alts = altM.getOrDefault(obfKey, Set.of());
      Set<Integer> consts = new HashSet<>();
      Set<String> classes = new HashSet<>();
      Set<String> fields = new HashSet<>();
      scanMethodBytecode(method, c2n, f2n, consts, classes, fields, info.clinitArraySizes);
      mergeMember(info, "m", mapped, desc, method.name, alts, consts, classes, fields, client);
    }
  }

  private static void scanMethodBytecode(
      MethodNode method,
      Map<String, String> c2n,
      Map<String, String> f2n,
      Set<Integer> consts,
      Set<String> touchedClasses,
      Set<String> touchedFields,
      Map<String, Integer> clinitArrays) {
    if (method.instructions == null) return;
    boolean clinit = "<clinit>".equals(method.name);
    Integer lastInt = null;
    Integer allocSize = null;
    for (AbstractInsnNode insn = method.instructions.getFirst();
        insn != null; insn = insn.getNext()) {
      Integer ci = BytecodeCallExtractor.constInt(insn);
      if (ci != null) {
        consts.add(ci);
        lastInt = ci;
        continue;
      }
      int op = insn.getOpcode();
      if (clinit && (op == Opcodes.ANEWARRAY || op == Opcodes.NEWARRAY)) {
        allocSize = lastInt;
      } else if (insn instanceof FieldInsnNode fi) {
        String ownerNamed = c2n.getOrDefault(fi.owner, fi.owner);
        String fieldNamed = f2n.getOrDefault(fi.owner + "#" + fi.name + ":" + fi.desc, fi.name);
        touchedClasses.add(ownerNamed);
        touchedFields.add(ownerNamed + "#" + fieldNamed);
        if (clinit && op == Opcodes.PUTSTATIC && allocSize != null) {
          clinitArrays.putIfAbsent(fieldNamed, allocSize);
          allocSize = null;
        }
      } else if (insn instanceof MethodInsnNode mi) {
        touchedClasses.add(c2n.getOrDefault(mi.owner, mi.owner));
      }
      if (op != Opcodes.DUP) lastInt = null;
    }
  }

  private static void mergeMember(
      EraDeltaModels.ClassInfo info,
      String kind,
      String name,
      String desc,
      String obfName,
      Set<String> alts,
      Set<Integer> consts,
      Set<String> classes,
      Set<String> fields,
      boolean client) {
    String key = kind + ":" + name + ":" + desc;
    EraDeltaModels.MemberInfo prev = info.members.get(key);
    if (prev == null) {
      info.members.put(key, new EraDeltaModels.MemberInfo(
          kind, name, desc, client ? obfName : "-", client ? "-" : obfName,
          new TreeSet<>(alts), new HashSet<>(consts), new HashSet<>(classes),
          new HashSet<>(fields)));
      return;
    }
    Set<String> mergedAlts = new TreeSet<>(prev.altNames());
    mergedAlts.addAll(alts);
    Set<Integer> mergedConsts = new HashSet<>(prev.intConsts());
    mergedConsts.addAll(consts);
    Set<String> mergedClasses = new HashSet<>(prev.touchedClasses());
    mergedClasses.addAll(classes);
    Set<String> mergedFields = new HashSet<>(prev.touchedFields());
    mergedFields.addAll(fields);
    info.members.put(key, new EraDeltaModels.MemberInfo(
        kind, name, desc,
        client ? obfName : prev.clientObf(),
        client ? prev.serverObf() : obfName,
        mergedAlts, mergedConsts, mergedClasses, mergedFields));
  }

  String resolveClientMethodName(String obfCls, String name, String desc) {
    return resolveMethodName(obfCls, name, desc, clientRaw, mappings.clientMethodToNamed);
  }

  String findClientDeclaringClass(String startObf, String rawMemberKey) {
    Deque<String> queue = new ArrayDeque<>();
    Set<String> seen = new HashSet<>();
    queue.add(startObf);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) continue;
      Set<String> rawMems = clientRawMembers.get(cur);
      if (rawMems != null && rawMems.contains(rawMemberKey)) return cur;
      ClassNode node = clientRaw.get(cur);
      if (node != null) {
        if (node.superName != null) queue.add(node.superName);
        if (node.interfaces != null) queue.addAll(node.interfaces);
      }
    }
    return null;
  }

  List<EraDeltaModels.ClassInfo> namedHierarchy(String namedCls) {
    List<EraDeltaModels.ClassInfo> result = new ArrayList<>();
    Deque<String> queue = new ArrayDeque<>();
    Set<String> seen = new HashSet<>();
    queue.add(namedCls);
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) continue;
      EraDeltaModels.ClassInfo info = namedClasses.get(cur);
      if (info == null) continue;
      result.add(info);
      if (info.superNamed != null) queue.add(info.superNamed);
      queue.addAll(info.interfacesNamed);
    }
    return result;
  }

  static String resolveMethodName(
      String obfCls,
      String name,
      String desc,
      Map<String, ClassNode> sideRaw,
      Map<String, String> m2n) {
    if ("<init>".equals(name) || "<clinit>".equals(name)) return name;
    String direct = m2n.get(obfCls + "#" + name + ":" + desc);
    if (direct != null) return direct;
    Deque<String> queue = new ArrayDeque<>();
    Set<String> seen = new HashSet<>();
    ClassNode start = sideRaw.get(obfCls);
    if (start != null) {
      if (start.superName != null) queue.add(start.superName);
      if (start.interfaces != null) queue.addAll(start.interfaces);
    }
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) continue;
      String mapped = m2n.get(cur + "#" + name + ":" + desc);
      if (mapped != null) return mapped;
      ClassNode parent = sideRaw.get(cur);
      if (parent != null) {
        if (parent.superName != null) queue.add(parent.superName);
        if (parent.interfaces != null) queue.addAll(parent.interfaces);
      }
    }
    return name;
  }

  static boolean isBundledLibrary(String internal) {
    return internal.startsWith("com/jcraft/")
        || internal.startsWith("paulscode/")
        || internal.startsWith("argo/");
  }
}
