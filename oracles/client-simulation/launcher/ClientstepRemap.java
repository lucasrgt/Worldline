import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.commons.ClassRemapper;
import jdk.internal.org.objectweb.asm.commons.Remapper;

/**
 * Produces the official twin of the client lockstep driver: the driver is compiled once against
 * the RetroMCP-mapped client and its bytecode is translated to official names with the pinned
 * RetroMCP {@code conf/mappings.tiny} (namespace {@code named} to {@code client}). Members are
 * resolved through the mapped class hierarchy, so a reference compiled against a subclass finds
 * the declaring class's entry. Driver classes in {@code net/minecraft/src/Clientstep*} move to the
 * default package beside the obfuscated classes. String constants written as
 * {@code @c:CLASS}, {@code @f:OWNER:FIELD} or {@code @m:OWNER:NAME:DESC} (reflection targets) are
 * translated too; everything else is copied unchanged. An unmapped game member is an error.
 *
 * <p>Usage: {@code ClientstepRemap MAPPINGS_TINY MAPPED_CLASSES DRIVER_CLASSES OUTPUT}.
 */
public final class ClientstepRemap extends Remapper {
  private static final String OWN = "net/minecraft/src/Clientstep";
  private final Map<String, String> classes = new HashMap<>();
  private final Map<String, String> fields = new HashMap<>();
  private final Map<String, String> methods = new HashMap<>();
  private final Map<String, String[]> parents = new HashMap<>();

  public static void main(String[] arguments) throws IOException {
    if (arguments.length != 4)
      throw new IllegalArgumentException("usage: ClientstepRemap TINY MAPPED DRIVER OUTPUT");
    ClientstepRemap remap = new ClientstepRemap();
    remap.load(Path.of(arguments[0]));
    Path mapped = Path.of(arguments[1]), driver = Path.of(arguments[2]), output = Path.of(arguments[3]);
    for (Path file : classFiles(mapped))
      remap.hierarchy(Files.readAllBytes(file));
    List<Path> own = classFiles(driver);
    for (Path file : own)
      remap.hierarchy(Files.readAllBytes(file));
    int count = 0;
    for (Path file : own) {
      ClassReader reader = new ClassReader(Files.readAllBytes(file));
      ClassWriter writer = new ClassWriter(0);
      reader.accept(new ClassRemapper(writer, remap), 0);
      String name = remap.map(reader.getClassName());
      Path target = output.resolve((name == null ? reader.getClassName() : name) + ".class");
      Files.createDirectories(target.getParent());
      Files.write(target, writer.toByteArray());
      count++;
    }
    System.out.println("CLIENTSTEP_REMAPPED=" + count);
  }

  private void load(Path tiny) throws IOException {
    String owner = null;
    for (String line : Files.readAllLines(tiny)) {
      String[] column = line.split("\t", -1);
      if (line.startsWith("c\t")) {
        owner = column[1];
        if (!column[2].isEmpty())
          classes.put(owner, column[2]);
      } else if (line.startsWith("\tf\t") && column.length >= 5 && !column[4].isEmpty()) {
        fields.put(owner + "." + column[3], column[4]);
      } else if (line.startsWith("\tm\t") && column.length >= 5 && !column[4].isEmpty()) {
        methods.put(owner + "." + column[3] + column[2], column[4]);
      }
    }
  }

  private void hierarchy(byte[] bytes) {
    ClassReader reader = new ClassReader(bytes);
    String[] interfaces = reader.getInterfaces();
    String[] up = new String[interfaces.length + 1];
    up[0] = reader.getSuperName();
    System.arraycopy(interfaces, 0, up, 1, interfaces.length);
    parents.put(reader.getClassName(), up);
  }

  @Override
  public String map(String internalName) {
    if (internalName.startsWith(OWN))
      return internalName.substring("net/minecraft/src/".length());
    return classes.get(internalName);
  }

  @Override
  public String mapFieldName(String owner, String name, String descriptor) {
    String result = resolve(owner, "." + name, fields);
    return result != null ? result : unmapped(owner, name, "field");
  }

  @Override
  public String mapMethodName(String owner, String name, String descriptor) {
    if (name.startsWith("<"))
      return name;
    String result = resolve(owner, "." + name + descriptor, methods);
    return result != null ? result : unmapped(owner, name, "method " + descriptor);
  }

  @Override
  public Object mapValue(Object value) {
    if (value instanceof String && ((String) value).startsWith("@")) {
      String[] part = ((String) value).split(":");
      switch (part[0]) {
        case "@c":
          return "@c:" + mapType(part[1]);
        case "@f":
          return "@f:" + mapType(part[1]) + ":" + mapFieldName(part[1], part[2], null);
        case "@m":
          return "@m:" + mapType(part[1]) + ":" + mapMethodName(part[1], part[2], part[3]) + ":"
              + mapMethodDesc(part[3]);
        default:
          break;
      }
    }
    return super.mapValue(value);
  }

  private String resolve(String owner, String key, Map<String, String> table) {
    if (owner == null)
      return null;
    String found = table.get(owner + key);
    if (found != null)
      return found;
    String[] up = parents.get(owner);
    if (up == null)
      return null;
    for (String parent : up) {
      found = resolve(parent, key, table);
      if (found != null)
        return found;
    }
    return null;
  }

  /** Members of the driver, the JDK or the LWJGL stand-ins keep their names; game ones must map. */
  private String unmapped(String owner, String name, String kind) {
    if (owner.startsWith("net/minecraft/") && !owner.startsWith(OWN) && declaredInGame(owner, name))
      throw new IllegalStateException("no official name for " + owner + "." + name + " (" + kind + ")");
    return name;
  }

  /** True when a game class in the hierarchy is the only possible declarer (not a JDK member). */
  private boolean declaredInGame(String owner, String name) {
    String[] up = parents.get(owner);
    if (up == null)
      return true;
    for (String parent : up)
      if (parent != null && !parent.startsWith("net/minecraft/"))
        return false;
    return true;
  }

  private static List<Path> classFiles(Path root) throws IOException {
    List<Path> files = new ArrayList<>();
    for (Path path : SafeTreeDelete.paths(root))
      if (path.toString().endsWith(".class"))
        files.add(path);
    files.sort(null);
    return files;
  }
}
