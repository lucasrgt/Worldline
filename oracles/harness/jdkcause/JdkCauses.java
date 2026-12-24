import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.Attributes;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.tools.ToolProvider;

/**
 * Proves why a trace differs between Java 8 and JDK 21: {@code java oracles/harness/jdkcause/JdkCauses.java
 * R2,R5,R6}. It gives JDK 21 the Java 8 behaviour of the named causes of the cross-JDK matrix and nothing else,
 * and prints the {@code JAVA_TOOL_OPTIONS} that applies it. A case run with them on JDK 21 must reach its Java 8
 * hash; if it does not, the named causes do not explain the whole difference. Such a run is never evidence.
 */
public final class JdkCauses {
  /** One replaced expression of a JDK 21 class: the class, its text and what Java 8 does. */
  private record Edit(String type, String from, String to) { }

  private static final Map<String, List<Edit>> EDITS = Map.of(
      "R2", List.of(new Edit("java/util/zip/GZIPOutputStream", "OS_UNKNOWN = (byte) 255;",
          "OS_UNKNOWN = (byte) 0;")),
      "R4", List.of(
          new Edit("java/io/DataOutputStream", "ByteArray.setUnsignedShort(writeBuffer, 0, v);\n"
              + "        out.write(writeBuffer, 0, 2);", "out.write(v >>> 8 & 0xFF);\n        out.write(v & 0xFF);"),
          new Edit("java/io/DataOutputStream", "ByteArray.setInt(writeBuffer, 0, v);\n"
              + "        out.write(writeBuffer, 0, 4);", "out.write(v >>> 24 & 0xFF);\n"
              + "        out.write(v >>> 16 & 0xFF);\n        out.write(v >>> 8 & 0xFF);\n"
              + "        out.write(v & 0xFF);"),
          new Edit("java/io/DataOutputStream", "ByteArray.setFloat(writeBuffer, 0, v);\n"
              + "        out.write(writeBuffer, 0, 4);\n        incCount(4);", "writeInt(Float.floatToIntBits(v));"),
          new Edit("java/io/DataOutputStream", "ByteArray.setUnsignedShort(writeBuffer, 0, v);\n"
              + "            out.write(writeBuffer, 0, 2);", "out.write(v >>> 8 & 0xFF);\n"
              + "            out.write(v & 0xFF);")),
      "R5", List.of(new Edit("java/util/HashSet", "map = HashMap.newHashMap(Math.max(c.size(), 12));",
          "map = new HashMap<>(Math.max((int) (c.size() / .75f) + 1, 16));")),
      "R6", List.of());

  private JdkCauses() {
  }

  public static void main(String[] arguments) throws Exception {
    require(Runtime.version().feature() == 21, "run on JDK 21");
    require(arguments.length == 1, "usage: JdkCauses " + String.join(",", EDITS.keySet().stream().sorted().toList()));
    Set<String> causes = new LinkedHashSet<>(List.of(arguments[0].split(",")));
    require(EDITS.keySet().containsAll(causes), "known causes: " + EDITS.keySet().stream().sorted().toList());
    Path root = Path.of("").toAbsolutePath().normalize();
    Path out = root.resolve(".worldline/jdkcause").resolve(String.join("-", causes));
    List<String> options = new ArrayList<>();
    Set<String> types = new LinkedHashSet<>();
    for (String cause : causes)
      for (Edit edit : EDITS.get(cause))
        types.add(edit.type());
    if (!types.isEmpty())
      options.add("--patch-module=java.base=" + patched(out, causes, types));
    if (causes.contains("R6"))
      options.add("-javaagent:" + agent(root, out));
    System.out.println(String.join(" ", options));
  }

  /** The named JDK classes, compiled from the running JDK's own source with only the edits applied. */
  private static Path patched(Path out, Set<String> causes, Set<String> types) throws IOException {
    Path sources = out.resolve("src"), classes = Files.createDirectories(out.resolve("classes"));
    List<String> javac = new ArrayList<>(List.of("-nowarn", "--patch-module", "java.base=" + sources, "-d",
        classes.toString()));
    try (ZipFile zip = new ZipFile(Path.of(System.getProperty("java.home"), "lib/src.zip").toFile())) {
      for (String type : types) {
        ZipEntry entry = zip.getEntry("java.base/" + type + ".java");
        require(entry != null, "src.zip has no " + type);
        String text = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8)
            .replace("\r\n", "\n");
        for (String cause : causes)
          for (Edit edit : EDITS.get(cause))
            if (edit.type().equals(type)) {
              require(text.contains(edit.from()), cause + " no longer matches the source of " + type);
              text = text.replace(edit.from(), edit.to());
            }
        Path source = sources.resolve(type + ".java");
        Files.createDirectories(source.getParent());
        Files.writeString(source, text);
        javac.add(source.toString());
      }
    }
    compile(javac);
    return classes;
  }

  private static Path agent(Path root, Path out) throws IOException {
    Path classes = Files.createDirectories(out.resolve("agent")), jar = out.resolve("java8-math-agent.jar");
    compile(List.of("-nowarn", "-Xlint:-options", "--release", "8", "-d", classes.toString(),
        root.resolve("oracles/harness/jdkcause/Java8MathAgent.java").toString(),
        root.resolve("oracles/harness/jdkcause/Java8Math.java").toString()));
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
    manifest.getMainAttributes().putValue("Premain-Class", "Java8MathAgent");
    manifest.getMainAttributes().putValue("Boot-Class-Path", jar.getFileName().toString()); // for every loader
    try (JarOutputStream archive = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
      for (String name : List.of("Java8MathAgent.class", "Java8Math.class")) {
        archive.putNextEntry(new ZipEntry(name));
        archive.write(Files.readAllBytes(classes.resolve(name)));
      }
    }
    return jar;
  }

  private static void compile(List<String> arguments) {
    require(ToolProvider.getSystemJavaCompiler().run(null, System.err, System.err, arguments.toArray(String[]::new))
        == 0, "javac failed");
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
