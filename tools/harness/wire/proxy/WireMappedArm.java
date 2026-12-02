import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarFile;

/** One diagnostic server process. Take only non-class resources from the verified game archive. */
record WireMappedArm(Path mapped, Path resources, List<String> options, Path observation) {
  interface Session {
    WireRunner.SessionRun run(WireMappedArm arm) throws Exception;
  }

  static void observe(String mode, boolean multi, String server, String client, Path root,
      Path jar, Session session) throws Exception {
    String name = SensitivityRun.caseName(mode);
    if (!name.equals(multi ? "multi" : "single") || server != null || client != null) {
      throw new IllegalArgumentException("unknown sensitivity wire mode: " + name);
    }
    Path mapped = root.resolve("local/workspaces/b1.7.3/minecraft_server/bin");
    SensitivityRun.pair(mapped, (dir, options) -> {
      var result = session.run(create(mapped, jar, options, dir));
      if (!result.proxyErrors().isEmpty()) throw new IOException("wire errors: " + result.proxyErrors());
      Files.writeString(dir.resolve("observation"), result.norm().traceText + result.clientState());
    });
  }

  private static WireMappedArm create(Path mapped, Path jar, List<String> options, Path arm) throws IOException {
    Path resources = Files.createDirectory(arm.resolve("game-resources"));
    try (JarFile game = new JarFile(jar.toFile())) {
      for (var entry : game.stream().toList()) {
        String name = entry.getName();
        if (entry.isDirectory() || name.endsWith(".class") || name.startsWith("META-INF/")) continue;
        Path dest = resources.resolve(name).normalize();
        if (!dest.startsWith(resources)) throw new IOException("invalid game resource name");
        Files.createDirectories(dest.getParent());
        try (var in = game.getInputStream(entry)) {
          Files.copy(in, dest);
        }
      }
    }
    return new WireMappedArm(mapped.toRealPath(), resources, options, arm);
  }
}
