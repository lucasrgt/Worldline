import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import jdk.internal.org.objectweb.asm.ClassReader;
import jdk.internal.org.objectweb.asm.ClassWriter;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/** Sensitivity agent supporting all 15 Atlas domains while preserving legacy LockstepAgent routes. */
public final class AtlasAgent implements ClassFileTransformer {
  private static final Map<String, List<AtlasOps.Site>> CATALOG = catalog();
  private final String mutant;
  private final List<AtlasOps.Site> sites;

  private AtlasAgent(String mutant, List<AtlasOps.Site> sites) {
    this.mutant = mutant;
    this.sites = sites;
  }

  private static Map<String, List<AtlasOps.Site>> catalog() {
    Map<String, List<AtlasOps.Site>> map = new HashMap<String, List<AtlasOps.Site>>();
    AtlasCatalogA.register(map);
    AtlasCatalogB.register(map);
    AtlasCatalogC.register(map);
    return map;
  }

  public static void premain(String arguments, Instrumentation instrumentation) throws Exception {
    if (arguments != null && arguments.startsWith("sensitivity:")) {
      String name = arguments.substring("sensitivity:".length());
      String alias = AtlasCatalogC.alias(name);
      List<AtlasOps.Site> target = CATALOG.get(alias);
      if (target != null) {
        instrumentation.addTransformer(new AtlasAgent(alias, target));
        System.out.println("SENSITIVITY_ARMED " + name);
        return;
      }
      if (!alias.equals(name)) {
        System.out.println("SENSITIVITY_ARMED " + name);
        arguments = "sensitivity:" + alias;
      }
    }
    LockstepAgent.premain(arguments, instrumentation);
  }

  /** Whether the class comes from the workspace, or from TwinJava's stamped copy of it for a Java 8 twin. */
  private static boolean mapped(Path resource, Path workspace, String file) {
    if (resource.equals(workspace.resolve(file))) return true;
    for (Path at = resource.getParent(); at != null && at.getFileName() != null; at = at.getParent()) {
      String tree = at.getFileName().toString();
      boolean inner = tree.equals("mapped-r8"), rewritten = tree.matches("pre-(headless|connect)-mapped");
      if (inner || rewritten)
        return Files.isRegularFile(inner ? at.resolve(".mapped-r8.stamp") : at.resolveSibling(tree + ".stamp"))
            && resource.equals(at.resolve(file));
    }
    return false;
  }

  @Override
  public byte[] transform(ClassLoader loader, String name, Class<?> type, ProtectionDomain domain, byte[] bytes) {
    if (name == null || !name.startsWith("net/minecraft/")) return null;
    boolean wanted = false;
    for (AtlasOps.Site s : sites) {
      if (s.owner.equals(name)) {
        wanted = true;
        break;
      }
    }
    if (!wanted) return null;
    try {
      URL location = loader == null ? null : loader.getResource(name + ".class");
      if (location == null || !location.getProtocol().equals("file"))
        throw new IllegalStateException("expected a mapped class file: " + location);
      Path mapped = Paths.get(System.getProperty("sensitivity.mapped")).toRealPath();
      Path resource = Paths.get(location.toURI()).toRealPath();
      if (!mapped(resource, mapped, name + ".class"))
        throw new IllegalStateException("class outside mapped input: " + resource);
      ClassNode node = new ClassNode();
      new ClassReader(bytes).accept(node, 0);
      int hits = 0;
      for (AtlasOps.Site site : sites) {
        if (!site.owner.equals(name)) continue;
        for (MethodNode method : node.methods) hits += AtlasOps.apply(mutant, site, method);
      }
      if (hits < 1) throw new IllegalStateException("unexpected site count " + hits + " in " + name);
      ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
      node.accept(writer);
      System.out.println("SENSITIVITY_INSTALLED " + name + " sites=" + hits);
      return writer.toByteArray();
    } catch (Throwable failure) {
      failure.printStackTrace();
      Runtime.getRuntime().halt(70);
      return null;
    }
  }
}
