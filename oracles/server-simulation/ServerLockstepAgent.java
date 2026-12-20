import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.stream.Stream;

/**
 * Packages LockstepAgent (oracles/server-simulation/agent) as a {@code -javaagent} JAR and writes the
 * per-process class-source policy it enforces. See docs/reference/server-simulation.md.
 */
final class ServerLockstepAgent {
  private ServerLockstepAgent() {
  }

  /** Writes classes/lockstep-agent.jar from the compiled agent classes in classes/agent. */
  static Path jar(Path classes) throws IOException {
    return jar(classes, "agent", "lockstep-agent.jar");
  }

  static Path jar(Path classes, String dirName, String jarName) throws IOException {
    Path compiled = classes.resolve(dirName), jar = classes.resolve(jarName);
    Manifest manifest = new Manifest();
    manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
    manifest.getMainAttributes().putValue("Premain-Class", "LockstepAgent");
    List<Path> files;
    try (Stream<Path> listing = Files.list(compiled)) {
      files = listing.filter(path -> path.toString().endsWith(".class")).sorted().toList();
    }
    try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
      for (Path file : files) {
        out.putNextEntry(new JarEntry(file.getFileName().toString()));
        out.write(Files.readAllBytes(file));
        out.closeEntry();
      }
    }
    return jar;
  }

  /**
   * Writes the policy of one twin process (own classes, game classes, then the variant's loader,
   * mod and hazard lines) and returns the JVM options that start the agent on it.
   */
  static List<String> options(Path classesOrJar, Path twin, List<Path> game, List<String> variant, Path world)
      throws IOException {
    Path agentJar = Files.isDirectory(classesOrJar) ? classesOrJar.resolve("lockstep-agent.jar") : classesOrJar;
    List<String> lines = new ArrayList<>(List.of("lockstep-policy 1", "own " + twin));
    game.forEach(path -> lines.add("game " + path));
    lines.addAll(variant);
    Path policy = world.resolve("lockstep.policy");
    Files.writeString(policy, String.join("\n", lines) + "\n", StandardCharsets.UTF_8);
    return List.of("-javaagent:" + agentJar + "=" + policy);
  }
}
