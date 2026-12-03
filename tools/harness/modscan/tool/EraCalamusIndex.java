import java.io.IOException;
import java.nio.charset.StandardCharsets;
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
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.Opcodes;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.FieldNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Indexes one era's official client and server JARs in Calamus gen2 intermediary names. A Calamus
 * file names a method only on the class that declares it first, so an override takes its name
 * from the nearest supertype of the same JAR that maps the same official name and descriptor, as
 * the Fabric remapper does. Feather gives the readable name of each intermediary class and member;
 * RetroMCP gives the name the existing era-delta matching uses, for the cross-check.
 */
final class EraCalamusIndex {
  /** A declared member; {@code key} is the identity across eras (see {@link #identity}). */
  record Member(String kind, String inter, String interDesc, String key,
      String clientObf, String serverObf, String retro, String retroServer, String feather) {
  }

  static final class CalClass {
    final String inter;
    String clientObf = "-";
    String serverObf = "-";
    String superInter;
    final List<String> interfaces = new ArrayList<>();
    String retro = "-";
    String retroServer = "-";
    String feather = "-";
    final Map<String, Member> members = new TreeMap<>();

    CalClass(String inter) {
      this.inter = inter;
    }
  }

  final Map<String, CalClass> classes = new TreeMap<>();
  /** Official classes Calamus does not name (bundled libraries excluded), per side. */
  final Set<String> unmapped = new java.util.TreeSet<>();
  private final Map<String, String> featherClasses = new HashMap<>();
  private final Map<String, String> featherMembers = new HashMap<>();

  private EraCalamusIndex() {
  }

  static EraCalamusIndex load(Path client, Path server, Path calamus, Path feather,
      TinyMappings retro) throws IOException {
    EraCalamusIndex index = new EraCalamusIndex();
    List<String> calamusLines = readTiny(calamus);
    if (feather != null) index.loadFeather(readTiny(feather));
    index.ingest(client, calamusLines, 2, retro.clientToNamed, retro.clientFieldToNamed,
        retro.clientMethodToNamed);
    index.ingest(server, calamusLines, 3, retro.serverToNamed, retro.serverFieldToNamed,
        retro.serverMethodToNamed);
    return index;
  }

  /** Hashed Calamus names are the identity; unhashed ones (constructors, JDK overrides) keep the descriptor. */
  static String identity(String kind, String inter, String interDesc) {
    boolean hashed = inter.startsWith("m_") || inter.startsWith("f_");
    return kind + ":" + inter + (hashed ? "" : ":" + interDesc);
  }

  List<CalClass> hierarchy(String inter) {
    List<CalClass> out = new ArrayList<>();
    Deque<String> queue = new ArrayDeque<>(List.of(inter));
    Set<String> seen = new HashSet<>();
    while (!queue.isEmpty()) {
      CalClass node = classes.get(queue.poll());
      if (node == null || !seen.add(node.inter)) continue;
      out.add(node);
      if (node.superInter != null) queue.add(node.superInter);
      queue.addAll(node.interfaces);
    }
    return out;
  }

  private void ingest(Path jar, List<String> calamus, int column, Map<String, String> c2n,
      Map<String, String> f2n, Map<String, String> m2n) throws IOException {
    boolean client = column == 2;
    Map<String, String> toInter = new HashMap<>();
    Map<String, String> fromInter = new HashMap<>();
    Map<String, String> memberInter = new HashMap<>();
    String owner = null;
    for (int i = 1; i < calamus.size(); i++) {
      String[] p = calamus.get(i).split("\t", -1);
      if ("c".equals(p[0])) {
        owner = p.length > column && !p[column].isEmpty() ? p[column] : null;
        if (owner != null) {
          toInter.put(owner, p[1]);
          fromInter.put(p[1], owner);
        }
      } else if (owner != null && p[0].isEmpty() && p.length > column + 2
          && ("f".equals(p[1]) || "m".equals(p[1])) && !p[column + 2].isEmpty()) {
        memberInter.put(owner + "#" + p[1] + ":" + p[column + 2] + ":" + p[2], p[3]);
      }
    }
    Map<String, ClassNode> raw = new HashMap<>();
    for (Map.Entry<String, byte[]> entry : ZipReader.readFile(jar, false).classes().entrySet()) {
      ClassNode node = new ClassNode();
      new ClassReader(entry.getValue()).accept(node, ClassReader.SKIP_CODE);
      if (!EraJarIndex.isBundledLibrary(node.name)) raw.put(node.name, node);
    }
    for (ClassNode node : raw.values()) {
      if (EraJarIndex.isBundledLibrary(c2n.getOrDefault(node.name, node.name))) continue;
      String inter = toInter.get(node.name);
      if (inter == null) {
        unmapped.add((client ? "client:" : "server:") + node.name);
        continue;
      }
      CalClass info = classes.computeIfAbsent(inter, CalClass::new);
      if (client) info.clientObf = node.name;
      else info.serverObf = node.name;
      if (info.superInter == null && node.superName != null) {
        info.superInter = toInter.getOrDefault(node.superName, node.superName);
      }
      if (info.interfaces.isEmpty() && node.interfaces != null) {
        for (String face : node.interfaces) info.interfaces.add(toInter.getOrDefault(face, face));
      }
      String retroClass = c2n.getOrDefault(node.name, node.name);
      if ("-".equals(info.retro)) info.retro = retroClass;
      if (!client) info.retroServer = retroClass;
      info.feather = featherClasses.getOrDefault(inter, "-");
      for (FieldNode field : node.fields) {
        String interDesc = TinyMappings.remapDescriptor(field.desc, toInter);
        String name = memberInter.getOrDefault(node.name + "#f:" + field.name + ":" + interDesc,
            field.name);
        String retroName = f2n.getOrDefault(node.name + "#" + field.name + ":" + field.desc,
            field.name);
        put(info, "f", name, interDesc, field.name, client,
            retroKey(retroClass, retroName, field.desc, c2n));
      }
      for (MethodNode method : node.methods) {
        String interDesc = TinyMappings.remapDescriptor(method.desc, toInter);
        String name = methodInter(node, method, interDesc, raw, memberInter);
        String retroName = EraJarIndex.resolveMethodName(node.name, method.name, method.desc, raw,
            m2n);
        put(info, "m", name, interDesc, method.name, client,
            retroKey(retroClass, retroName, method.desc, c2n));
      }
    }
  }

  private static String methodInter(ClassNode node, MethodNode method, String interDesc,
      Map<String, ClassNode> raw, Map<String, String> memberInter) {
    if (method.name.startsWith("<")) return method.name;
    String own = memberInter.get(node.name + "#m:" + method.name + ":" + interDesc);
    if (own != null || (method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) != 0) {
      return own != null ? own : method.name;
    }
    Deque<String> queue = new ArrayDeque<>(List.of(node.name));
    Set<String> seen = new HashSet<>();
    while (!queue.isEmpty()) {
      String cur = queue.poll();
      if (!seen.add(cur)) continue;
      ClassNode parent = raw.get(cur);
      String found = memberInter.get(cur + "#m:" + method.name + ":" + interDesc);
      if (found != null && !cur.equals(node.name) && inheritable(parent, method)) return found;
      if (parent == null) continue;
      if (parent.superName != null) queue.add(parent.superName);
      if (parent.interfaces != null) queue.addAll(parent.interfaces);
    }
    return method.name;
  }

  private static boolean inheritable(ClassNode parent, MethodNode method) {
    if (parent == null) return true;
    for (MethodNode candidate : parent.methods) {
      if (candidate.name.equals(method.name) && candidate.desc.equals(method.desc)) {
        return (candidate.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == 0;
      }
    }
    return true;
  }

  private static String retroKey(String owner, String name, String obfDesc, Map<String, String> c2n) {
    return owner + "#" + name + ":" + TinyMappings.remapDescriptor(obfDesc, c2n);
  }

  private void put(CalClass info, String kind, String inter, String interDesc, String obf,
      boolean client, String retro) {
    String key = identity(kind, inter, interDesc);
    Member prev = info.members.get(key);
    if (prev != null && !prev.interDesc().equals(interDesc)) {
      key = kind + ":" + inter + ":" + interDesc;
      prev = info.members.get(key);
    }
    String feather = featherMember(info.inter, kind, inter);
    if (prev == null) {
      info.members.put(key, new Member(kind, inter, interDesc, key, client ? obf : "-",
          client ? "-" : obf, retro, client ? "-" : retro, feather));
    } else {
      info.members.put(key, new Member(kind, inter, interDesc, key,
          client ? obf : prev.clientObf(), client ? prev.serverObf() : obf,
          prev.retro(), client ? prev.retroServer() : retro, feather));
    }
  }

  private String featherMember(String owner, String kind, String inter) {
    for (CalClass node : hierarchy(owner)) {
      String name = featherMembers.get(node.inter + "|" + kind + "|" + inter);
      if (name != null) return name;
    }
    return featherMembers.getOrDefault(owner + "|" + kind + "|" + inter, inter);
  }

  private void loadFeather(List<String> lines) {
    String owner = "";
    for (int i = 1; i < lines.size(); i++) {
      String[] p = lines.get(i).split("\t", -1);
      if ("c".equals(p[0]) && p.length >= 3) {
        owner = p[1];
        featherClasses.put(p[1], p[2]);
      } else if (p[0].isEmpty() && p.length >= 5 && ("f".equals(p[1]) || "m".equals(p[1]))) {
        featherMembers.put(owner + "|" + p[1] + "|" + p[3], p[4]);
      }
    }
  }

  static List<String> readTiny(Path jar) throws IOException {
    try (ZipFile zip = new ZipFile(jar.toFile(), StandardCharsets.UTF_8)) {
      ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
      if (entry == null) throw new IOException("no mappings/mappings.tiny in " + jar);
      List<String> lines = new String(zip.getInputStream(entry).readAllBytes(),
          StandardCharsets.UTF_8).lines().toList();
      if (lines.isEmpty() || !lines.get(0).startsWith("tiny\t2\t0\tintermediary\t")) {
        throw new IOException("not an intermediary-first Tiny v2 file: " + jar);
      }
      return lines;
    }
  }
}
