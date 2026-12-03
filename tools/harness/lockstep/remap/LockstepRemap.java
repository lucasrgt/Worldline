import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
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
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.Type;
import jdk.internal.org.objectweb.asm.commons.ClassRemapper;
import jdk.internal.org.objectweb.asm.commons.Remapper;
import jdk.internal.org.objectweb.asm.tree.AbstractInsnNode;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.LdcInsnNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * Generates the intermediary twin from the compiled official twin: every reference to an official
 * server class, field or method is renamed to its intermediary name from a tiny v2 mappings file
 * (mapping {@code serverOfficial}, or {@code official} when absent, to {@code intermediary} — e.g.
 * Babric intermediary or Ornithe Calamus gen2), and every twin class {@code OfficialLockstepX}
 * becomes {@code IntermediaryLockstepX}. Members are looked up through the official class
 * hierarchy, so a reference through a subclass and a twin method that overrides a game method are
 * renamed too.
 *
 * <p>The twin names private fields by string for reflection ({@code LockstepSeeds.read(target,
 * Owner.class, "name")}); a string constant right after a class constant is therefore renamed as a
 * field of that class, and a run fails when that class has no such field. Nothing else changes.
 * Usage: {@code LockstepRemap MAPPINGS_JAR OFFICIAL_JAR INPUT_DIR OUTPUT_DIR}.
 */
public final class LockstepRemap extends Remapper {
  private static final String FROM = "OfficialLockstep", TO = "IntermediaryLockstep";
  private final Map<String, String> classes = new HashMap<>();
  /** {@code owner.name desc} (official) to intermediary name, for fields and methods. */
  private final Map<String, String> members = new HashMap<>();
  /** {@code owner.name} to intermediary field names, for the reflection strings. */
  private final Map<String, Set<String>> fieldNames = new HashMap<>();
  private final Map<String, List<String>> parents = new HashMap<>();
  private final Set<String> official = new HashSet<>();
  /** The Forge twin class names fields Forge adds; a name no official class has stays as it is there. */
  private static final String FORGE = "OfficialLockstepForge";
  private int kept;

  public static void main(String[] arguments) throws IOException {
    if (arguments.length != 4)
      throw new IllegalArgumentException("usage: LockstepRemap MAPPINGS_JAR OFFICIAL_JAR INPUT_DIR OUTPUT_DIR");
    LockstepRemap remap = new LockstepRemap();
    remap.mappings(Path.of(arguments[0]));
    remap.hierarchy(Path.of(arguments[1]));
    Path input = Path.of(arguments[2]), output = Path.of(arguments[3]);
    List<Path> files;
    try (Stream<Path> listing = Files.list(input)) {
      files = listing.filter(path -> path.toString().endsWith(".class")).sorted().toList();
    }
    for (Path file : files)
      remap.parent(new ClassReader(Files.readAllBytes(file)));
    Files.createDirectories(output);
    int count = 0;
    for (Path file : files) {
      ClassNode node = new ClassNode();
      new ClassReader(Files.readAllBytes(file)).accept(node, 0);
      remap.reflection(node);
      ClassWriter writer = new ClassWriter(0);
      node.accept(new ClassRemapper(writer, remap));
      Files.write(output.resolve(remap.map(node.name) + ".class"), writer.toByteArray());
      count++;
    }
    System.out.println("LOCKSTEP_REMAP classes=" + count + " mapped=" + remap.classes.size() + " loader-fields="
        + remap.kept);
  }

  private void mappings(Path jar) throws IOException {
    try (ZipFile zip = new ZipFile(jar.toFile())) {
      ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
      require(entry != null, jar + " has no mappings/mappings.tiny");
      List<String> lines = new ArrayList<>();
      try (BufferedReader reader = new BufferedReader(new InputStreamReader(zip.getInputStream(entry),
          StandardCharsets.UTF_8))) {
        reader.lines().forEach(lines::add);
      }
      require(!lines.isEmpty(), jar + " mappings/mappings.tiny is empty");
      String[] header = lines.get(0).split("\t", -1);
      require(header.length >= 5 && header[0].equals("tiny") && header[1].equals("2") && header[2].equals("0"),
          "expected tiny v2 header: " + lines.get(0));
      List<String> namespaces = List.of(header).subList(3, header.length);
      require(namespaces.get(0).equals("intermediary"),
          "expected tiny v2 first namespace intermediary: " + lines.get(0));
      int serverIndex = namespaces.indexOf("serverOfficial");
      if (serverIndex < 0)
        serverIndex = namespaces.indexOf("official");
      require(serverIndex > 0, "tiny v2 header has no serverOfficial or official namespace: " + lines.get(0));
      int classCol = 1 + serverIndex, memberCol = 3 + serverIndex;
      Map<String, String> back = new HashMap<>(); // intermediary class to server official
      for (String line : lines)
        if (line.startsWith("c\t")) {
          String[] part = line.split("\t", -1);
          if (part.length > classCol && !part[classCol].isEmpty()) {
            classes.put(part[classCol], part[1]);
            back.put(part[1], part[classCol]);
          }
        }
      Remapper toOfficial = new Remapper() {
        @Override
        public String map(String name) {
          return back.getOrDefault(name, name);
        }
      };
      String owner = null;
      for (String line : lines) {
        String[] part = line.split("\t", -1);
        if (line.startsWith("c\t")) {
          owner = part.length > classCol && !part[classCol].isEmpty() ? part[classCol] : null;
        } else if (owner != null && part.length > memberCol && part[0].isEmpty()
            && (part[1].equals("f") || part[1].equals("m")) && !part[memberCol].isEmpty()) {
          boolean field = part[1].equals("f");
          String desc = field ? toOfficial.mapDesc(part[2]) : toOfficial.mapMethodDesc(part[2]);
          members.put(owner + "." + part[memberCol] + " " + desc, part[3]);
          if (field)
            fieldNames.computeIfAbsent(owner + "." + part[memberCol], key -> new HashSet<>()).add(part[3]);
        }
      }
    }
  }

  private void hierarchy(Path jar) throws IOException {
    try (ZipFile zip = new ZipFile(jar.toFile())) {
      for (ZipEntry entry : java.util.Collections.list(zip.entries()))
        if (entry.getName().endsWith(".class")) {
          ClassReader reader = new ClassReader(zip.getInputStream(entry).readAllBytes());
          parent(reader);
          official.add(reader.getClassName());
        }
    }
  }

  private void parent(ClassReader reader) {
    List<String> list = new ArrayList<>();
    if (reader.getSuperName() != null)
      list.add(reader.getSuperName());
    list.addAll(List.of(reader.getInterfaces()));
    parents.put(reader.getClassName(), list);
  }

  /** Renames each reflection string that follows a class constant to that class's field. */
  private void reflection(ClassNode node) {
    for (MethodNode method : node.methods)
      for (AbstractInsnNode insn = method.instructions.getFirst(); insn != null; insn = insn.getNext())
        if (insn instanceof LdcInsnNode type && type.cst instanceof Type owner && owner.getSort() == Type.OBJECT
            && insn.getNext() instanceof LdcInsnNode name && name.cst instanceof String field
            && classes.containsKey(owner.getInternalName())) {
          Set<String> names = fieldNames.get(owner.getInternalName() + "." + field);
          if (names == null && node.name.startsWith(FORGE)) {
            kept++; // a field only Forge adds to an official class; the twin reads it only under Forge
            continue;
          }
          require(names != null && names.size() == 1, node.name + "." + method.name + ": " + owner.getInternalName()
              + " has no single field named " + field);
          name.cst = names.iterator().next();
        }
  }

  @Override
  public String map(String name) {
    String mapped = classes.get(name);
    if (mapped != null)
      return mapped;
    require(!official.contains(name), "official class " + name + " has no intermediary name");
    return name.startsWith(FROM) ? TO + name.substring(FROM.length()) : name;
  }

  @Override
  public String mapFieldName(String owner, String name, String desc) {
    return member(owner, name, desc);
  }

  @Override
  public String mapMethodName(String owner, String name, String desc) {
    return name.startsWith("<") ? name : member(owner, name, desc);
  }

  /** The intermediary name of a member declared by the owner or any class above it. */
  private String member(String owner, String name, String desc) {
    Deque<String> queue = new ArrayDeque<>(List.of(owner));
    Set<String> seen = new HashSet<>();
    while (!queue.isEmpty()) {
      String type = queue.removeFirst();
      if (!seen.add(type))
        continue;
      String mapped = members.get(type + "." + name + " " + desc);
      if (mapped != null)
        return mapped;
      queue.addAll(parents.getOrDefault(type, List.of()));
    }
    return name;
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
