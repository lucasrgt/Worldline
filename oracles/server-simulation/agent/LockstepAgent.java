import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import jdk.internal.org.objectweb.asm.tree.ClassNode;
import jdk.internal.org.objectweb.asm.tree.MethodNode;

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
  private final ClassLoader platform = ClassLoader.getSystemClassLoader().getParent();
  private final ClassLoader system = ClassLoader.getSystemClassLoader();

  private LockstepAgent(LockstepPolicy policy) {
    this.policy = policy;
  }

  public static void premain(String arguments, Instrumentation instrumentation) throws Exception {
    LockstepPolicy.require(arguments != null && !arguments.trim().isEmpty(),
        "usage: -javaagent:JAR=POLICY_FILE");
    if (arguments.startsWith("sensitivity:")) {
      LockstepMutation.install(arguments.substring("sensitivity:".length()), instrumentation);
      return;
    }
    LockstepAgent agent = new LockstepAgent(LockstepPolicy.read(Paths.get(arguments)));
    instrumentation.addTransformer(agent, false);
    Runtime.getRuntime().addShutdownHook(new Thread(() -> agent.policy.used()
        .forEach(hazard -> System.out.println("LOCKSTEP_AGENT_LISTED_HAZARD " + hazard))));
  }

  @Override
  public byte[] transform(ClassLoader loader, String name, Class<?> redefined, ProtectionDomain domain,
      byte[] bytes) {
    if (loader == null || loader == platform || name == null)
      return null;
    if (name.startsWith("sun/reflect/Generated")
        && "sun.reflect.DelegatingClassLoader".equals(loader.getClass().getName()))
      return null;
    if (name.equals("sun/reflect/misc/Trampoline") // Swing's own listener calls on Java 8, a class of the JDK
        && "sun.reflect.misc.MethodUtil".equals(loader.getClass().getName()))
      return null;
    if (loader == system) {
      if (!policy.remapped() || !"net/fabricmc/loader/impl/game/patch/GameTransformer".equals(name))
        return null;
      try {
        return LockstepRewriter.fixGameTransformer(bytes);
      } catch (Throwable error) {
        refuse("transforming " + name + " failed: " + error);
        return null;
      }
    }
    try {
      LockstepPolicy.Source source = policy.source(name, domain);
      if (source == null)
        refuse("class " + name + " comes from an unpinned code source "
            + (domain == null || domain.getCodeSource() == null ? "-" : domain.getCodeSource().getLocation()));
      if (source.kind() == LockstepPolicy.Kind.OWN)
        return null;
      ClassNode node = LockstepRewriter.read(bytes);
      boolean game = source.kind() == LockstepPolicy.Kind.GAME;
      Set<String> vanilla = null, before = Collections.emptySet();
      if (game && policy.remapped()) { // a loader transformed it: only what the transformation added counts
        byte[] original = policy.original(name);
        ClassNode untouched = original == null ? null : LockstepRewriter.read(original);
        before = untouched == null ? before : LockstepHazards.scan(untouched);
        vanilla = new HashSet<>();
        if (untouched != null)
          for (MethodNode method : untouched.methods)
            vanilla.add(method.name + method.desc);
      }
      if (!game || policy.remapped())
        for (String hazard : LockstepHazards.scan(node))
          if (!before.contains(hazard) && !policy.allows(hazard) && !policy.allowsArchive(source.id(), hazard))
            unlisted(source.id() + " hazard not listed in the variant PIN: " + hazard);
      String factory = game || policy.overridesGame(name) ? "create" : "createMod";
      String main = policy.main != null && name.equals("net/minecraft/server/MinecraftServer") ? policy.main : null;
      // the Java 8 reflection shims serve jar-mod loaders; Knot needs none and loads libraries early
      byte[] code = LockstepRewriter.rewrite(node, factory, !game && !policy.remapped(), vanilla, main,
          policy.noops(name), policy.comparable(name), policy.tickSet(name));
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
    Path target = Paths.get(directory, name + ".class");
    Files.createDirectories(target.getParent());
    Files.write(target, code);
  }

  /**
   * With {@code -Dlockstep.collect=true} (WORLDLINE_LOCKSTEP_COLLECT=1, a development aid whose runs
   * the harness never accepts) every unlisted hazard is printed and the run goes on.
   */
  private static void unlisted(String reason) {
    if (Boolean.getBoolean("lockstep.collect"))
      System.out.println("LOCKSTEP_AGENT_UNLISTED " + reason);
    else
      refuse(reason);
  }

  private static void refuse(String reason) {
    System.out.println("LOCKSTEP_AGENT_REFUSED " + reason);
    System.out.flush();
    Runtime.getRuntime().halt(70);
  }
}
