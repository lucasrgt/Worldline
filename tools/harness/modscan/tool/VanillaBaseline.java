import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassVisitor;
import jdk.internal.org.objectweb.asm.Opcodes;

/**
 * Loads official Beta 1.7.3 vanilla client/server class inventories and superclass hierarchies
 * from local official JARs, plus a separate minimal superclass map for MC 1.2.5 mods so
 * obfuscated names never cross-contaminate between Minecraft versions.
 */
final class VanillaBaseline {
  final Set<String> clientClasses;
  final Set<String> serverClasses;
  final Map<String, String> b173SuperMap;
  final Map<String, String> mc125SuperMap;

  private VanillaBaseline(
      Set<String> clientClasses,
      Set<String> serverClasses,
      Map<String, String> b173SuperMap,
      Map<String, String> mc125SuperMap) {
    this.clientClasses = clientClasses;
    this.serverClasses = serverClasses;
    this.b173SuperMap = b173SuperMap;
    this.mc125SuperMap = mc125SuperMap;
  }

  static VanillaBaseline load(Path clientJar, Path serverJar) throws IOException {
    Set<String> client = new TreeSet<>();
    Set<String> server = new TreeSet<>();
    Map<String, String> b173 = new HashMap<>();
    if (clientJar != null && Files.isRegularFile(clientJar)) {
      readJar(clientJar, client, b173);
    }
    if (serverJar != null && Files.isRegularFile(serverJar)) {
      readJar(serverJar, server, b173);
    }
    Map<String, String> mc125 = new HashMap<>();
    mc125.put("agy", "pb"); // BlockContainer -> Block
    mc125.put("vd", "yr");  // ItemBlock -> Item
    mc125.put("acq", "nn"); // EntityLiving -> Entity
    mc125.put("ama", "nn"); // EntityMinecart -> Entity
    mc125.put("ee", "abs"); // Packet250CustomPayload -> Packet
    return new VanillaBaseline(client, server, b173, mc125);
  }

  private static void readJar(Path jar, Set<String> classNames, Map<String, String> supers)
      throws IOException {
    ZipReader.ZipContents contents = ZipReader.readFile(jar, false);
    for (Map.Entry<String, byte[]> entry : contents.classes().entrySet()) {
      String name = entry.getKey();
      String internal = name.substring(0, name.length() - 6);
      classNames.add(internal);
      try {
        new ClassReader(entry.getValue()).accept(new ClassVisitor(Opcodes.ASM9) {
          @Override
          public void visit(int v, int acc, String n, String sig, String sup, String[] ifaces) {
            if (sup != null) supers.putIfAbsent(n, sup);
          }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
      } catch (Exception ignored) {
        // Ignore malformed class entry.
      }
    }
  }
}
