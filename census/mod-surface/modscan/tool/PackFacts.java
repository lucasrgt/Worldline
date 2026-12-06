import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.tree.AnnotationNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * {@code ModScan pack-facts --out FILE [--vanilla-client JAR] [--vanilla-server JAR] ID=ARCHIVE...}:
 * the {@code pack-facts 1} JSON that Pack Doctor's static checks read. One unit per archive and
 * nested archive: the inventory record, class file majors, metadata authors and dependencies,
 * vanilla class overwrites with their bytes' digest, Mixin targets per injector, and the
 * registrations of {@link PackFactsBytecode} with their call sites.
 */
final class PackFacts {
  private PackFacts() {
  }

  static void run(String[] args, Path root) throws Exception {
    Path out = null, client = null, server = null;
    Map<String, Path> inputs = new LinkedHashMap<>();
    for (int i = 1; i < args.length; i++) {
      if (args[i].equals("--out") && i + 1 < args.length) out = Path.of(args[++i]);
      else if (args[i].equals("--vanilla-client") && i + 1 < args.length) client = Path.of(args[++i]);
      else if (args[i].equals("--vanilla-server") && i + 1 < args.length) server = Path.of(args[++i]);
      else if (args[i].contains("=") && !args[i].startsWith("--"))
        inputs.put(args[i].substring(0, args[i].indexOf('=')), Path.of(args[i].substring(args[i].indexOf('=') + 1)));
      else throw new IllegalArgumentException("pack-facts: unexpected argument " + args[i]);
    }
    if (out == null || inputs.isEmpty())
      throw new IllegalArgumentException("pack-facts needs --out FILE and ID=ARCHIVE");
    if (client == null) client = ModScanMain.discoverArtifact(root,
            "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties");
    if (server == null) server = ModScanMain.discoverArtifact(root,
            "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties");
    VanillaBaseline baseline = VanillaBaseline.load(client, server);
    Map<String, String> clientSupers = supers(client), serverSupers = supers(server);
    List<Map<String, Object>> units = new ArrayList<>();
    for (Map.Entry<String, Path> input : inputs.entrySet()) {
      ScanModels.WalkResult walk = ArchiveWalker.walk(List.of(input.getValue()), false);
      Map<String, ScanModels.InventoryRecord> records = new HashMap<>();
      for (ScanModels.InventoryRecord record : InventoryAnalyzer.analyze(walk, baseline))
        records.put(record.archiveId(), record);
      for (ScanModels.ArchiveUnit unit : walk.archives())
        units.add(unit(input.getKey(), unit, records.get(unit.archiveId()), clientSupers, serverSupers));
      for (Map<String, Object> row : units.subList(units.size() - walk.archives().size(), units.size()))
        forced(row);
    }
    Map<String, Object> document = new LinkedHashMap<>();
    document.put("format", "pack-facts");
    document.put("version", 1);
    document.put("vanilla", client != null || server != null);
    document.put("units", units);
    if (out.getParent() != null) Files.createDirectories(out.getParent());
    Files.writeString(out, json(document) + "\n", StandardCharsets.UTF_8);
  }

  private static Map<String, Object> unit(String mod, ScanModels.ArchiveUnit unit, ScanModels.InventoryRecord record,
      Map<String, String> clientSupers, Map<String, String> serverSupers) throws Exception {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("mod", mod);
    row.put("unit", unit.archiveId());
    row.put("parent", unit.parentId());
    row.put("role", unit.role());
    row.put("sha256", unit.sha256());
    row.put("format", record.format());
    row.put("loader", record.loader());
    row.put("target", record.targetVersion());
    row.put("version", record.modVersion());
    Map<String, ClassNode> nodes = new TreeMap<>();
    Map<Integer, Integer> majors = new TreeMap<>();
    String newest = null;
    int top = 0;
    for (Map.Entry<String, byte[]> entry : unit.classes().entrySet()) {
      byte[] raw = entry.getValue();
      if (raw.length < 8) continue;
      int major = ((raw[6] & 0xff) << 8) | (raw[7] & 0xff);
      majors.merge(major, 1, Integer::sum);
      if (major > top) { top = major; newest = entry.getKey(); }
      try {
        ClassNode node = new ClassNode();
        new ClassReader(raw).accept(node, ClassReader.SKIP_FRAMES);
        nodes.put(node.name, node);
      } catch (Exception malformed) {
        // A class ASM cannot read still counts toward the majors.
      }
    }
    row.put("java", Map.of("max", top, "class", newest == null ? "-" : strip(newest), "counts", majors));
    Map<String, String> overwrites = new TreeMap<>();
    for (String override : record.vanillaOverrides()) {
      String name = override.substring(0, override.indexOf('('));
      overwrites.put(name, override.substring(override.indexOf('(') + 1, override.length() - 1));
    }
    List<Object> overrides = new ArrayList<>();
    for (Map.Entry<String, String> entry : overwrites.entrySet())
      overrides.add(Map.of("class", entry.getKey(), "side", entry.getValue(),
          "sha256", HexDigest.sha256Hex(unit.classes().get(entry.getKey() + ".class"))));
    row.put("overrides", overrides);
    TreeSet<String> own = new TreeSet<>(record.allClasses());
    own.removeAll(overwrites.keySet());
    row.put("classes", new ArrayList<>(own));
    row.put("dependencies", new ArrayList<>(record.dependencies()));
    PackFactsMeta.metadata(unit, nodes, row);
    row.put("mixins", mixins(nodes.values()));
    String forced = mod.contains("@") ? mod.substring(mod.indexOf('@') + 1) : null;
    String side = "1.2.5".equals(record.targetVersion()) ? "1.2.5"
        : forced != null ? forced : side(unit) ? "server" : "client";
    row.put("side", side);
    Map<String, String> supers = new HashMap<>(side.equals("server") ? serverSupers : clientSupers);
    for (ClassNode node : nodes.values()) if (node.superName != null) supers.put(node.name, node.superName);
    PackFactsBytecode bytecode = new PackFactsBytecode(nodes, supers, side);
    bytecode.scan();
    List<Object> claims = new ArrayList<>();
    for (PackFactsBytecode.Claim claim : bytecode.claims) claims.add(claim(claim));
    for (ScanModels.IdClaim claim : record.idClaims()) {
      if (!claim.source().startsWith("config:") && !claim.source().startsWith("idresolver")) continue;
      claims.add(Map.of("kind", claim.kind(), "key", claim.name(), "value", Map.of("literal", claim.idValue()),
          "site", claim.source().substring(claim.source().indexOf(':') + 1), "source", claim.source()));
    }
    row.put("claims", claims);
    row.put("mlprops", bytecode.mlprops);
    row.put("constants", bytecode.constants);
    Map<String, Object> holders = new TreeMap<>();
    bytecode.holders.forEach((field, claim) -> holders.put(field, claim(claim)));
    row.put("holders", holders);
    row.put("shapedRecipes", bytecode.recipes.list);
    row.put("configs", new ArrayList<>(record.configFiles()));
    row.put("packets", new ArrayList<>(record.packets()));
    return row;
  }

  /** An id written {@code ID@SIDE} names the side instead of the archive's own references. */
  private static void forced(Map<String, Object> row) {
    String mod = (String) row.get("mod");
    if (mod.contains("@")) {
      row.put("mod", mod.substring(0, mod.indexOf('@')));

    }
  }

  /** True when the archive names the dedicated server's main class and never the client's. */
  private static boolean side(ScanModels.ArchiveUnit unit) {
    boolean server = false, client = false;
    for (byte[] raw : unit.classes().values()) {
      String text = new String(raw, StandardCharsets.ISO_8859_1);
      server |= text.contains("net/minecraft/server/MinecraftServer");
      client |= text.contains("net/minecraft/client/Minecraft");
    }
    return server && !client;
  }

  private static Map<String, String> supers(Path jar) throws Exception {
    Map<String, String> supers = new HashMap<>();
    if (jar == null || !Files.isRegularFile(jar)) return supers;
    for (byte[] raw : ZipReader.readFile(jar, false).classes().values()) {
      try {
        ClassReader reader = new ClassReader(raw);
        if (reader.getSuperName() != null) supers.put(reader.getClassName(), reader.getSuperName());
      } catch (Exception malformed) {
        // Skipped, as in VanillaBaseline.
      }
    }
    return supers;
  }

  private static Map<String, Object> claim(PackFactsBytecode.Claim claim) {
    Map<String, Object> row = new LinkedHashMap<>();
    row.put("kind", claim.kind());
    row.put("key", claim.key());
    row.put("value", claim.value());
    row.put("site", claim.site());
    row.put("source", "bytecode");
    return row;
  }

  private static final List<String> INJECTORS = List.of("Inject", "Redirect", "ModifyArg", "ModifyArgs",
      "ModifyConstant", "ModifyVariable", "Overwrite", "WrapOperation", "ModifyReturnValue",
      "ModifyExpressionValue", "WrapWithCondition");

  private static List<Object> mixins(Collection<ClassNode> nodes) {
    List<Object> rows = new ArrayList<>();
    for (ClassNode node : nodes) {
      TreeSet<String> targets = new TreeSet<>();
      if (!AnnotationExtractor.isMixin(node)) continue;
      AnnotationExtractor.extractMixinTargets(node, targets);
      for (String target : targets) {
        rows.add(Map.of("mixin", node.name, "target", target, "kind", "class", "method", "-"));
        for (MethodNode method : node.methods) {
          List<AnnotationNode> annotations = new ArrayList<>();
          if (method.visibleAnnotations != null) annotations.addAll(method.visibleAnnotations);
          if (method.invisibleAnnotations != null) annotations.addAll(method.invisibleAnnotations);
          for (AnnotationNode annotation : annotations) {
            String desc = annotation.desc;
            String simple = desc.substring(desc.lastIndexOf('/') + 1, desc.length() - 1);
            if (!INJECTORS.contains(simple)) continue;
            List<String> methods = new ArrayList<>();
            if (simple.equals("Overwrite")) methods.add(method.name + method.desc);
            for (int i = 0; annotation.values != null && i + 1 < annotation.values.size(); i += 2) {
              if (annotation.values.get(i).equals("method") && annotation.values.get(i + 1) instanceof List<?> list)
                for (Object item : list) methods.add(String.valueOf(item));
            }
            for (String target2 : methods)
              rows.add(Map.of("mixin", node.name + "#" + method.name, "target", target,
                  "kind", simple.toLowerCase(java.util.Locale.ROOT), "method", target2));
          }
        }
      }
    }
    return rows;
  }

  private static String strip(String entry) {
    return entry.endsWith(".class") ? entry.substring(0, entry.length() - 6) : entry;
  }

  static String json(Object value) {
    if (value == null) return "null";
    if (value instanceof Number || value instanceof Boolean) return value.toString();
    if (value instanceof Map<?, ?> map) {
      StringBuilder out = new StringBuilder("{");
      for (Map.Entry<?, ?> entry : map.entrySet()) {
        if (out.length() > 1) out.append(',');
        out.append(json(String.valueOf(entry.getKey()))).append(':').append(json(entry.getValue()));
      }
      return out.append('}').toString();
    }
    if (value instanceof Collection<?> list) {
      StringBuilder out = new StringBuilder("[");
      for (Object item : list) {
        if (out.length() > 1) out.append(',');
        out.append(json(item));
      }
      return out.append(']').toString();
    }
    if (value instanceof Object[] array) return json(java.util.Arrays.asList(array));
    if (value instanceof jdk.internal.org.objectweb.asm.Type type) return json(type.getInternalName());
    StringBuilder out = new StringBuilder("\"");
    for (char c : value.toString().toCharArray()) {
      if (c == '"' || c == '\\') out.append('\\').append(c);
      else if (c < 0x20 || c > 0x7e) out.append(String.format("\\u%04x", (int) c));
      else out.append(c);
    }
    return out.append('"').toString();
  }
}
