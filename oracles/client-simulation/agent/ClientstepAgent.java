import java.io.IOException;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

/**
 * {@code -javaagent} for client lockstep mod variants. Sees every class defined below the
 * application loader (ClientstepLauncher, a loader's class loader, or KnotClient), after every
 * loader-side transformation such as Mixin.
 *
 * <ul>
 * <li>Own driver and headless stand-in classes pass unchanged (except the Knot entry replacement).
 * <li>Game classes get seeded Random and virtual clock rewrites.
 * <li>Loader and mod classes are scanned for hazards (ClientstepHazards); unlisted hazards stop
 * the run unless {@code -Dclientstep.collect=true}.
 * <li>Unpinned code sources stop the run with exit code 70.
 * </ul>
 */
public final class ClientstepAgent implements ClassFileTransformer {
  private final ClientstepPolicy policy;
  private final ClassLoader system = ClassLoader.getSystemClassLoader();
  private final ClassLoader platform = system == null ? null : system.getParent();

  private ClientstepAgent(ClientstepPolicy policy) {
    this.policy = policy;
  }

  public static void premain(String arguments, Instrumentation instrumentation) throws Exception {
    ClientstepPolicy.require(arguments != null && !arguments.trim().isEmpty(),
        "usage: -javaagent:JAR=POLICY_FILE");
    final ClientstepAgent agent = new ClientstepAgent(ClientstepPolicy.read(Paths.get(arguments)));
    instrumentation.addTransformer(agent, false);
    Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
      @Override
      public void run() {
        List<String> used = agent.policy.used();
        for (int i = 0; i < used.size(); i++)
          System.out.println("CLIENTSTEP_AGENT_LISTED_HAZARD " + used.get(i));
      }
    }));
  }

  public static void launchMain(String main, String[] args) throws Throwable {
    ClassLoader loader = Thread.currentThread().getContextClassLoader();
    try {
      loader.loadClass(main.replace('/', '.'))
          .getMethod("main", String[].class)
          .invoke(null, (Object) args);
    } catch (java.lang.reflect.InvocationTargetException error) {
      throw error.getCause();
    }
  }

  @Override
  public byte[] transform(ClassLoader loader, String name, Class<?> redefined,
      ProtectionDomain domain, byte[] bytes) {
    if (name == null)
      return null;
    try {
      if (policy.entry != null && policy.main != null && name.equals(policy.entry)) {
        ClassNode entryNode = ClientstepAgentRewriter.read(bytes);
        return ClientstepAgentRewriter.replaceMain(entryNode, policy.main);
      }
      if (loader == null || loader == platform || loader == system)
        return null;
      String loaderName = loader.getClass().getName();
      if ((name.startsWith("jdk/internal/reflect/Generated")
          || name.startsWith("sun/reflect/Generated"))
          && ("jdk.internal.reflect.DelegatingClassLoader".equals(loaderName)
              || "sun.reflect.DelegatingClassLoader".equals(loaderName)))
        return null;
      ClientstepPolicy.Source source = policy.source(name, domain);
      if (source == null)
        refuse("class " + name + " comes from an unpinned code source "
            + (domain == null || domain.getCodeSource() == null
                ? "-" : String.valueOf(domain.getCodeSource().getLocation())));
      if (source.kind == ClientstepPolicy.Kind.OWN)
        return null;
      ClassNode node = ClientstepAgentRewriter.read(bytes);
      boolean game = source.kind == ClientstepPolicy.Kind.GAME;
      Map<String, Integer> vanillaSites = null;
      Set<String> before = Collections.emptySet();
      if (game && policy.remapped()) {
        byte[] original = policy.original(name);
        ClassNode untouched = original == null ? null : ClientstepAgentRewriter.read(original);
        before = untouched == null ? before : ClientstepHazards.scan(untouched);
        vanillaSites = new HashMap<String, Integer>();
        if (untouched != null) {
          for (int i = 0; i < untouched.methods.size(); i++) {
            MethodNode m = untouched.methods.get(i);
            vanillaSites.put(m.name + m.desc,
                Integer.valueOf(ClientstepAgentRewriter.countRandomSites(m)));
          }
        }
      }
      if (!game || policy.remapped()) {
        for (String hazard : ClientstepHazards.scan(node)) {
          if (!before.contains(hazard) && !policy.allows(hazard)
              && !policy.allowsArchive(source.id, hazard))
            unlisted(source.id + " hazard not listed in the variant PIN: " + hazard);
        }
      }
      String prefix = policy.driverPrefix();
      boolean overrides = policy.overridesGame(name);
      String factory = game || overrides ? "create" : "createMod";
      boolean rewriteClock = game || overrides || source.kind == ClientstepPolicy.Kind.MOD
          || (!policy.remapped() && source.kind == ClientstepPolicy.Kind.LOADER);
      boolean reflection = !game && !policy.remapped();
      byte[] code = ClientstepAgentRewriter.rewrite(node, prefix, factory, rewriteClock,
          reflection, vanillaSites, policy.noops(name), policy.comparable(name));
      dump(name, code == null ? bytes : code);
      return code;
    } catch (Throwable error) {
      refuse("transforming " + name + " failed: " + error);
      return null;
    }
  }

  private static void dump(String name, byte[] code) throws IOException {
    String directory = System.getProperty("clientstep.dump");
    if (directory == null)
      return;
    Path target = Paths.get(directory, name + ".class");
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }

  private static void unlisted(String reason) {
    if (Boolean.getBoolean("clientstep.collect"))
      System.out.println("CLIENTSTEP_AGENT_UNLISTED " + reason);
    else
      refuse(reason);
  }

  private static void refuse(String reason) {
    System.out.println("CLIENTSTEP_AGENT_REFUSED " + reason);
    System.out.flush();
    Runtime.getRuntime().halt(70);
  }
}
