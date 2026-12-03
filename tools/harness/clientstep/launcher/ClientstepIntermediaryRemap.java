import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.commons.ClassRemapper;
import jdk.internal.org.objectweb.asm.commons.Remapper;

/**
 * Generates the intermediary client lockstep twin from {@code classes/official} using a Tiny v2
 * mappings archive ({@code clientOfficial} or {@code official} to {@code intermediary}). Driver
 * classes {@code Clientstep*} move into the mappings' default-class package (e.g.
 * {@code net/minecraft/} for Babric or {@code net/minecraft/unmapped/} for Calamus gen2) so they
 * share package visibility with intermediary game classes. Reflection markers {@code @c:},
 * {@code @f:} and {@code @m:} are translated alongside bytecode references.
 *
 * <p>Usage: {@code ClientstepIntermediaryRemap MAPPINGS_JAR OFFICIAL_JAR INPUT_DIR OUTPUT_DIR}.
 */
public final class ClientstepIntermediaryRemap extends Remapper {
  private String targetPkg;
  private final Map<String, String> classes = new HashMap<String, String>();
  private final Map<String, String> members = new HashMap<String, String>();
  private final Map<String, Set<String>> fieldNames = new HashMap<String, Set<String>>();
  private final Map<String, List<String>> parents = new HashMap<String, List<String>>();
  private final Set<String> official = new HashSet<String>();

  public static void main(String[] arguments) throws IOException {
    if (arguments.length != 4)
      throw new IllegalArgumentException(
          "usage: ClientstepIntermediaryRemap MAPPINGS_JAR OFFICIAL_JAR INPUT_DIR OUTPUT_DIR");
    ClientstepIntermediaryRemap remap = new ClientstepIntermediaryRemap();
    remap.loadMappings(Paths.get(arguments[0]));
    remap.loadHierarchy(Paths.get(arguments[1]));
    Path input = Paths.get(arguments[2]);
    Path output = Paths.get(arguments[3]);
    List<Path> files = classFiles(input);
    for (int i = 0; i < files.size(); i++)
      remap.recordParent(new ClassReader(Files.readAllBytes(files.get(i))));
    int count = 0;
    for (int i = 0; i < files.size(); i++) {
      byte[] raw = Files.readAllBytes(files.get(i));
      ClassReader reader = new ClassReader(raw);
      ClassWriter writer = new ClassWriter(0);
      reader.accept(new ClassRemapper(writer, remap), 0);
      String mapped = remap.map(reader.getClassName());
      Path target = output.resolve(mapped + ".class");
      Files.createDirectories(target.getParent());
      Files.write(target, writer.toByteArray());
      count++;
    }
    System.out.println("CLIENTSTEP_INTERMEDIARY_REMAP classes=" + count
        + " mapped=" + remap.classes.size());
  }

  private void loadMappings(Path jar) throws IOException {
    ZipFile zip = new ZipFile(jar.toFile());
    try {
      ZipEntry entry = zip.getEntry("mappings/mappings.tiny");
      require(entry != null, jar + " has no mappings/mappings.tiny");
      List<String> lines = new ArrayList<String>();
      BufferedReader reader = new BufferedReader(
          new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8));
      try {
        for (String line = reader.readLine(); line != null; line = reader.readLine())
          lines.add(line);
      } finally {
        reader.close();
      }
      require(!lines.isEmpty(), jar + " mappings/mappings.tiny is empty");
      String[] header = lines.get(0).split("\t", -1);
      require(header.length >= 5 && header[0].equals("tiny")
          && header[1].equals("2") && header[2].equals("0"),
          "expected tiny v2 header: " + lines.get(0));
      List<String> namespaces = Arrays.asList(header).subList(3, header.length);
      require(namespaces.get(0).equals("intermediary"),
          "expected tiny v2 first namespace intermediary: " + lines.get(0));
      int clientIndex = namespaces.indexOf("clientOfficial");
      if (clientIndex < 0)
        clientIndex = namespaces.indexOf("official");
      require(clientIndex > 0,
          "tiny v2 header has no clientOfficial or official namespace: " + lines.get(0));
      int classCol = 1 + clientIndex;
      int memberCol = 3 + clientIndex;
      final Map<String, String> back = new HashMap<String, String>();
      for (int i = 1; i < lines.size(); i++) {
        String line = lines.get(i);
        if (line.startsWith("c\t")) {
          String[] part = line.split("\t", -1);
          if (part.length > classCol && !part[classCol].isEmpty()) {
            classes.put(part[classCol], part[1]);
            back.put(part[1], part[classCol]);
            if (part[classCol].indexOf('/') < 0 && part[classCol].indexOf('$') < 0
                && part[1].indexOf('$') < 0 && part[1].startsWith("net/minecraft/")) {
              int slash = part[1].lastIndexOf('/');
              String pkg = part[1].substring(0, slash + 1);
              if (targetPkg == null)
                targetPkg = pkg;
              else
                require(targetPkg.equals(pkg),
                    "mappings split net/minecraft default-package classes across " + targetPkg
                        + " and " + pkg);
            }
          }
        }
      }
      require(targetPkg != null, jar + " has no mapped default-package client classes");
      Remapper toOfficial = new Remapper() {
        @Override
        public String map(String name) {
          String mapped = back.get(name);
          return mapped != null ? mapped : name;
        }
      };
      String owner = null;
      for (int i = 1; i < lines.size(); i++) {
        String line = lines.get(i);
        String[] part = line.split("\t", -1);
        if (line.startsWith("c\t")) {
          owner = part.length > classCol && !part[classCol].isEmpty() ? part[classCol] : null;
        } else if (owner != null && part.length > memberCol && part[0].isEmpty()
            && (part[1].equals("f") || part[1].equals("m")) && !part[memberCol].isEmpty()) {
          boolean field = part[1].equals("f");
          String desc = field ? toOfficial.mapDesc(part[2]) : toOfficial.mapMethodDesc(part[2]);
          members.put(owner + "." + part[memberCol] + " " + desc, part[3]);
          if (field) {
            String key = owner + "." + part[memberCol];
            Set<String> names = fieldNames.get(key);
            if (names == null) {
              names = new HashSet<String>();
              fieldNames.put(key, names);
            }
            names.add(part[3]);
          }
        }
      }
    } finally {
      zip.close();
    }
  }

  private void loadHierarchy(Path jar) throws IOException {
    ZipFile zip = new ZipFile(jar.toFile());
    try {
      Enumeration<? extends ZipEntry> entries = zip.entries();
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        if (entry.getName().endsWith(".class")) {
          InputStream in = zip.getInputStream(entry);
          try {
            ClassReader reader = new ClassReader(readFully(in));
            recordParent(reader);
            official.add(reader.getClassName());
          } finally {
            in.close();
          }
        }
      }
    } finally {
      zip.close();
    }
  }

  private void recordParent(ClassReader reader) {
    List<String> list = new ArrayList<String>();
    if (reader.getSuperName() != null)
      list.add(reader.getSuperName());
    String[] ifaces = reader.getInterfaces();
    for (int i = 0; i < ifaces.length; i++)
      list.add(ifaces[i]);
    parents.put(reader.getClassName(), list);
  }

  @Override
  public String map(String name) {
    String mapped = classes.get(name);
    if (mapped != null)
      return mapped;
    if (name.startsWith("com/jcraft/") || name.startsWith("paulscode/"))
      return name;
    require(!official.contains(name), "official class " + name + " has no intermediary name");
    if (name.startsWith("Clientstep"))
      return targetPkg + name;
    return name;
  }

  @Override
  public String mapFieldName(String owner, String name, String desc) {
    return member(owner, name, desc);
  }

  @Override
  public String mapMethodName(String owner, String name, String desc) {
    return name.startsWith("<") ? name : member(owner, name, desc);
  }

  @Override
  public Object mapValue(Object value) {
    if (value instanceof String && ((String) value).startsWith("@")) {
      String text = (String) value;
      String[] part = text.split(":", -1);
      if (part[0].equals("@c") && part.length == 2)
        return "@c:" + mapType(part[1]);
      if (part[0].equals("@f") && part.length == 3)
        return "@f:" + mapType(part[1]) + ":" + resolveFieldName(part[1], part[2]);
      if (part[0].equals("@m") && part.length == 4)
        return "@m:" + mapType(part[1]) + ":" + mapMethodName(part[1], part[2], part[3])
            + ":" + mapMethodDesc(part[3]);
    }
    return super.mapValue(value);
  }

  private String resolveFieldName(String owner, String field) {
    Deque<String> queue = new ArrayDeque<String>();
    queue.add(owner);
    Set<String> seen = new HashSet<String>();
    while (!queue.isEmpty()) {
      String type = queue.removeFirst();
      if (!seen.add(type))
        continue;
      Set<String> names = fieldNames.get(type + "." + field);
      if (names != null) {
        require(names.size() == 1, "ambiguous intermediary field for " + owner + "." + field);
        return names.iterator().next();
      }
      List<String> up = parents.get(type);
      if (up != null)
        queue.addAll(up);
    }
    require(!classes.containsKey(owner),
        "no intermediary field for " + owner + "." + field);
    return field;
  }

  private String member(String owner, String name, String desc) {
    Deque<String> queue = new ArrayDeque<String>();
    queue.add(owner);
    Set<String> seen = new HashSet<String>();
    while (!queue.isEmpty()) {
      String type = queue.removeFirst();
      if (!seen.add(type))
        continue;
      String mapped = members.get(type + "." + name + " " + desc);
      if (mapped != null)
        return mapped;
      List<String> up = parents.get(type);
      if (up != null)
        queue.addAll(up);
    }
    return name;
  }

  private static List<Path> classFiles(Path root) throws IOException {
    List<Path> files = new ArrayList<Path>();
    for (Path path : SafeTreeDelete.paths(root))
      if (path.toString().endsWith(".class"))
        files.add(path);
    Collections.sort(files);
    return files;
  }

  private static byte[] readFully(InputStream in) throws IOException {
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buffer = new byte[8192];
    int count;
    while ((count = in.read(buffer)) >= 0)
      out.write(buffer, 0, count);
    return out.toByteArray();
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
