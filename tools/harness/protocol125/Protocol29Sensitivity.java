import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;

/** Control and mutated mapped-server runs for one Protocol 29 (1.2.5) scenario (Java 8). */
final class Protocol29Sensitivity {
  private Protocol29Sensitivity() {}

  static void run(Path root, Path workDir, Path serverJar, Protocol29Scenario.Spec spec)
      throws Exception {
    Path base = sensitivityDir(root);
    String mutant = System.getenv("WORLDLINE_SENSITIVITY_MUTANT");
    String expected = System.getenv("WORLDLINE_SENSITIVITY_SHA256");
    if (mutant == null || mutant.isEmpty() || expected == null || !expected.matches("[a-f0-9]{64}")) {
      throw new IllegalArgumentException("missing WORLDLINE_SENSITIVITY_MUTANT or SHA256");
    }
    Path mappedBin = root.resolve("local/workspaces/1.2.5/minecraft_server/bin").toRealPath();
    for (String arm : Arrays.asList("control", "candidate")) {
      Path dir = Files.createDirectory(base.resolve(arm));
      if ("control".equals(arm) && reuse(expected, dir)) {
        continue;
      }
      Path resources = extractResources(serverJar, Files.createDirectory(dir.resolve("game-resources")));
      List<String> options = new ArrayList<String>();
      if ("candidate".equals(arm)) {
        options.add("-Dsensitivity.mapped=" + mappedBin);
        options.add("-Xbootclasspath/a:" + base.resolve("hooks.jar"));
        options.add("-javaagent:" + base.resolve("lockstep-agent.jar") + "=sensitivity:" + mutant);
      }
      Path agentLog = dir.resolve("agent.log");
      Protocol29Server.setMappedArm(new Protocol29Server.MappedArm(
          mappedBin.toString() + File.pathSeparator + resources.toString(), options, agentLog));
      try {
        Protocol29Scenario.Outcome outcome = spec.runner.run(workDir, serverJar);
        byte[] bytes = outcome.trace.getBytes(StandardCharsets.UTF_8);
        Files.write(dir.resolve("observation"), bytes);
        String actual = Protocol29Digest.sha256(bytes);
        if ("control".equals(arm) && !expected.equals(actual)) {
          return;
        }
      } finally {
        Protocol29Server.setMappedArm(null);
      }
    }
  }

  /** Reuses an earlier verified control observation (WORLDLINE_SENSITIVITY_CONTROL) while it still hashes to the pin. */
  private static boolean reuse(String expected, Path dir) throws Exception {
    String cached = System.getenv("WORLDLINE_SENSITIVITY_CONTROL");
    if (cached == null || cached.isEmpty() || !Files.isRegularFile(Paths.get(cached))) {
      return false;
    }
    byte[] bytes = Files.readAllBytes(Paths.get(cached));
    if (!expected.equals(Protocol29Digest.sha256(bytes))) {
      return false;
    }
    Files.write(dir.resolve("observation"), bytes);
    return true;
  }

  private static Path sensitivityDir(Path root) throws IOException {
    String raw = System.getenv("WORLDLINE_SENSITIVITY_DIR");
    if (raw == null || raw.isEmpty()) {
      throw new IllegalArgumentException("missing WORLDLINE_SENSITIVITY_DIR");
    }
    Path base = Paths.get(raw).toRealPath();
    for (String allowed : Arrays.asList(".worldline/sensitivity", "local/reports/sensitivity-atlas")) {
      Path parent = root.resolve(allowed);
      if (Files.isDirectory(parent)) {
        Path real = parent.toRealPath();
        if (base.startsWith(real) && !base.equals(real)) {
          return base;
        }
      }
    }
    throw new IllegalArgumentException("run sensitivity through tools/harness/sensitivity/run.py");
  }

  private static Path extractResources(Path jarPath, Path destRoot) throws IOException {
    JarFile jar = new JarFile(jarPath.toFile());
    try {
      Enumeration<JarEntry> entries = jar.entries();
      while (entries.hasMoreElements()) {
        JarEntry entry = entries.nextElement();
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class") || name.startsWith("META-INF/")) {
          continue;
        }
        Path dest = destRoot.resolve(name).normalize();
        if (!dest.startsWith(destRoot)) {
          throw new IOException("invalid jar resource name: " + name);
        }
        Files.createDirectories(dest.getParent());
        InputStream in = jar.getInputStream(entry);
        try {
          Files.copy(in, dest);
        } finally {
          in.close();
        }
      }
    } finally {
      jar.close();
    }
    return destRoot;
  }
}
