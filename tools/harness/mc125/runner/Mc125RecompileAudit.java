import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/**
 * Audits official Minecraft 1.2.5 client and server JARs against RetroMCP-recompiled classes
 * under {@code local/workspaces/1.2.5/} for floating-point comparison NaN-bias inversions.
 */
final class Mc125RecompileAudit {
  private static final String MAPPINGS = "local/workspaces/1.2.5/conf/mappings.tiny";

  private Mc125RecompileAudit() {
  }

  static void run(Path root, boolean verbose) throws Exception {
    Path mappingsPath = root.resolve(MAPPINGS);
    Mc125Paths.require(Files.isRegularFile(mappingsPath),
        "missing 1.2.5 RetroMCP mappings: " + mappingsPath);
    List<String> lines = Files.readAllLines(mappingsPath, StandardCharsets.UTF_8);
    Mc125Paths.VerifiedJar serverJar = Mc125Paths.verifyOfficialJar(root, "server");
    Mc125Paths.VerifiedJar clientJar = Mc125Paths.verifyOfficialJar(root, "client");
    AuditResult server = auditSide("server", serverJar.jar(),
        root.resolve("local/workspaces/1.2.5/minecraft_server/bin"), lines, 3, 5);
    AuditResult client = auditSide("client", clientJar.jar(),
        root.resolve("local/workspaces/1.2.5/minecraft/bin"), lines, 2, 4);
    printSummary(server, verbose);
    printSummary(client, verbose);
    Mc125Paths.require(server.structural.isEmpty() && client.structural.isEmpty(),
        "1.2.5 FP comparison structural mismatch detected");
    System.out.println("MC125_RECOMPILE_AUDIT=PASS");
  }

  private static void printSummary(AuditResult r, boolean verbose) {
    System.out.println("MC125_FP_AUDIT side=" + r.side
        + " official_classes=" + r.officialClasses
        + " matched_classes=" + r.matchedClasses
        + " skipped_classes=" + r.skippedClasses
        + " matched_methods=" + r.matchedMethods
        + " flipped_classes=" + r.flippedClasses
        + " flipped_methods=" + r.flippedMethods
        + " flipped_sites=" + r.flippedSites
        + " structural_problems=" + r.structural.size());
    if (verbose) {
      r.details.forEach(System.out::println);
    }
  }

  private static AuditResult auditSide(String side, Path jarPath, Path binDir,
      List<String> lines, int classCol, int memberCol) throws IOException {
    Mc125Paths.require(Files.isDirectory(binDir), "missing RetroMCP 1.2.5 bin dir: " + binDir);
    Map<String, String> obfToNamed = new HashMap<>();
    Map<String, String> namedToObf = new HashMap<>();
    Map<String, Map<String, String>> obfMethods = parseMappings(
        lines, classCol, memberCol, obfToNamed, namedToObf);
    Map<String, BytecodeFpComparisons.ClassSummary> official = loadJar(jarPath);
    int matchedClasses = 0, skippedClasses = 0, matchedMethods = 0, flippedSites = 0;
    Set<String> flippedClasses = new TreeSet<>();
    List<String> details = new ArrayList<>();
    List<String> structural = new ArrayList<>();
    for (BytecodeFpComparisons.ClassSummary cls : official.values()) {
      String named = mapClass(cls.name(), obfToNamed, binDir);
      Path mappedFile = binDir.resolve(named + ".class");
      if (!Files.isRegularFile(mappedFile)) {
        skippedClasses++;
        continue;
      }
      matchedClasses++;
      BytecodeFpComparisons.ClassSummary mapped =
          BytecodeFpComparisons.read(Files.readAllBytes(mappedFile));
      for (Map.Entry<String, List<BytecodeFpComparisons.Site>> entry : cls.methods().entrySet()) {
        String key = lookupMethod(cls.name(), entry.getKey(), official, obfToNamed, obfMethods);
        List<BytecodeFpComparisons.Site> mappedSites = mapped.methods().get(key);
        if (mappedSites == null) {
          continue;
        }
        matchedMethods++;
        RecompileDefectCheck.MethodDiff diff =
            RecompileDefectCheck.compareMethod(entry.getValue(), mappedSites);
        String label = side + "." + named + "#" + key;
        if (diff.error() != null) {
          structural.add(label + ": " + diff.error());
        } else if (diff.flipCount() > 0) {
          flippedClasses.add(named);
          flippedSites += diff.flipCount();
          details.add(label + " (" + cls.name() + "#" + entry.getKey() + "): "
              + diff.flipCount() + " " + diff.transitions());
        }
      }
    }
    return new AuditResult(side, official.size(), matchedClasses, skippedClasses, matchedMethods,
        flippedClasses.size(), details.size(), flippedSites, details, structural);
  }

  private static Map<String, Map<String, String>> parseMappings(List<String> lines,
      int classCol, int memberCol, Map<String, String> obfToNamed, Map<String, String> namedToObf) {
    for (String line : lines) {
      String[] parts = line.split("\t", -1);
      if ("c".equals(parts[0]) && parts.length > classCol && !parts[classCol].isEmpty()) {
        obfToNamed.put(parts[classCol], parts[1]);
        namedToObf.put(parts[1], parts[classCol]);
      }
    }
    Map<String, Map<String, String>> methods = new HashMap<>();
    String owner = "";
    for (String line : lines) {
      String[] parts = line.split("\t", -1);
      if ("c".equals(parts[0])) {
        owner = parts.length > classCol ? parts[classCol] : "";
      } else if (!owner.isEmpty() && parts.length > memberCol
          && !parts[memberCol].isEmpty() && "m".equals(parts[1])) {
        String obfSig = parts[memberCol] + rewriteDesc(parts[2], namedToObf);
        methods.computeIfAbsent(owner, k -> new HashMap<>()).put(obfSig, parts[3] + parts[2]);
      }
    }
    return methods;
  }

  private static Map<String, BytecodeFpComparisons.ClassSummary> loadJar(Path jarPath)
      throws IOException {
    Map<String, BytecodeFpComparisons.ClassSummary> out = new TreeMap<>();
    try (JarFile jar = new JarFile(jarPath.toFile())) {
      for (Enumeration<JarEntry> en = jar.entries(); en.hasMoreElements(); ) {
        JarEntry item = en.nextElement();
        if (!item.getName().endsWith(".class")) {
          continue;
        }
        try (InputStream stream = jar.getInputStream(item)) {
          BytecodeFpComparisons.ClassSummary cls =
              BytecodeFpComparisons.read(stream.readAllBytes());
          out.put(cls.name(), cls);
        }
      }
    }
    return out;
  }

  private static String mapClass(String obf, Map<String, String> map, Path binDir) {
    String hit = map.get(obf);
    if (hit != null) {
      return hit;
    }
    if (obf.indexOf('/') < 0 && Files.isRegularFile(binDir.resolve("net/minecraft/src/" + obf + ".class"))) {
      return "net/minecraft/src/" + obf;
    }
    return obf;
  }

  private static String lookupMethod(String obfOwner, String obfKey,
      Map<String, BytecodeFpComparisons.ClassSummary> classes,
      Map<String, String> obfToNamed, Map<String, Map<String, String>> obfMethods) {
    int open = obfKey.indexOf('(');
    String name = obfKey.substring(0, open);
    String desc = obfKey.substring(open);
    if ("<init>".equals(name) || "<clinit>".equals(name)) {
      return name + rewriteDesc(desc, obfToNamed);
    }
    Deque<String> pending = new ArrayDeque<>();
    Set<String> visited = new HashSet<>();
    pending.add(obfOwner);
    while (!pending.isEmpty()) {
      String cur = pending.poll();
      if (!visited.add(cur)) {
        continue;
      }
      Map<String, String> own = obfMethods.get(cur);
      if (own != null && own.containsKey(obfKey)) {
        return own.get(obfKey);
      }
      BytecodeFpComparisons.ClassSummary cls = classes.get(cur);
      if (cls != null) {
        if (cls.superName() != null) {
          pending.add(cls.superName());
        }
        pending.addAll(cls.interfaces());
      }
    }
    return name + rewriteDesc(desc, obfToNamed);
  }

  private static String rewriteDesc(String desc, Map<String, String> map) {
    StringBuilder sb = new StringBuilder(desc.length());
    for (int i = 0; i < desc.length(); i++) {
      char c = desc.charAt(i);
      if (c == 'L') {
        int end = desc.indexOf(';', i);
        String name = desc.substring(i + 1, end);
        sb.append('L').append(map.getOrDefault(name, name)).append(';');
        i = end;
      } else {
        sb.append(c);
      }
    }
    return sb.toString();
  }

  private record AuditResult(String side, int officialClasses, int matchedClasses,
      int skippedClasses, int matchedMethods, int flippedClasses, int flippedMethods,
      int flippedSites, List<String> details, List<String> structural) {
  }
}
