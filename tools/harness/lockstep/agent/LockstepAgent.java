import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.ProtectionDomain;
import jdk.internal.org.objectweb.asm.tree.ClassNode;

/**
 * {@code -javaagent} of every lockstep twin. Its transformer sees each class any class loader
 * defines below the application loader (LockstepLauncher, a loader's own class loader, Knot), after
 * every loader-side transformation such as Mixin, because the JVM calls it at defineClass.
 *
 * <ul>
 * <li>Twin classes pass unchanged; game classes get the seeded-Random rewrite (LockstepRewriter).
 * <li>Loader and mod classes are scanned for hazards (LockstepHazards); any hazard the policy does
 * not list stops the run. They get the rewrite too: a class that replaces an official one keeps
 * the vanilla Random role, every other one gets the {@code mod} role.
 * <li>A class from any other code source stops the run.
 * </ul>
 *
 * A transformer's exceptions are swallowed by the JVM, so every refusal halts the process with
 * status 70 after printing {@code LOCKSTEP_AGENT_REFUSED}. Usage:
 * {@code -javaagent:lockstep-agent.jar=POLICY_FILE}; {@code -Dlockstep.dump=DIR} writes each
 * rewritten class as defined, for coverage.
 */
public final class LockstepAgent implements ClassFileTransformer {
  private final LockstepPolicy policy;
  private final ClassLoader platform = ClassLoader.getPlatformClassLoader();
  private final ClassLoader system = ClassLoader.getSystemClassLoader();

  private LockstepAgent(LockstepPolicy policy) {
    this.policy = policy;
  }

  public static void premain(String arguments, Instrumentation instrumentation) throws Exception {
    LockstepPolicy.require(arguments != null && !arguments.isBlank(), "usage: -javaagent:JAR=POLICY_FILE");
    LockstepAgent agent = new LockstepAgent(LockstepPolicy.read(Path.of(arguments)));
    instrumentation.addTransformer(agent, false);
    Runtime.getRuntime().addShutdownHook(new Thread(() -> agent.policy.used()
        .forEach(hazard -> System.out.println("LOCKSTEP_AGENT_LISTED_HAZARD " + hazard))));
  }

  @Override
  public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain domain,
      byte[] bytes) {
    if (loader == null || loader == platform || loader == system || name == null)
      return null;
    try {
      LockstepPolicy.Source source = policy.source(name, domain);
      if (source == null)
        refuse("class " + name + " comes from an unpinned code source "
            + (domain == null || domain.getCodeSource() == null ? "-" : domain.getCodeSource().getLocation()));
      if (source.kind() == LockstepPolicy.Kind.OWN)
        return null;
      ClassNode node = LockstepRewriter.read(bytes);
      boolean game = source.kind() == LockstepPolicy.Kind.GAME;
      if (!game)
        for (String hazard : LockstepHazards.scan(node))
          if (!policy.allows(hazard))
            refuse(source.id() + " hazard not listed in the variant PIN: " + hazard);
      String factory = game || policy.overridesGame(name) ? "create" : "createMod";
      byte[] code = LockstepRewriter.rewrite(node, factory, !game, policy.noops(name), policy.comparable(name));
      dump(name, code == null ? bytes : code);
      return code;
    } catch (Throwable error) {
      refuse("transforming " + name + " failed: " + error);
      return null;
    }
  }

  private static void dump(String name, byte[] code) throws java.io.IOException {
    String directory = System.getProperty("lockstep.dump");
    if (directory == null)
      return;
    Path target = Path.of(directory, name + ".class");
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }

  private static void refuse(String reason) {
    System.out.println("LOCKSTEP_AGENT_REFUSED " + reason);
    System.out.flush();
    Runtime.getRuntime().halt(70);
  }
}
