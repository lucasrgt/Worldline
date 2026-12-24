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

  static void observe(String mode, String game, String session, String server, String client, Path root,
      Path jar, Session run) throws Exception {
    String name = SensitivityRun.caseName(mode);
    if (!name.equals("base".equals(session) ? "single" : session) || server != null || client != null) {
      throw new IllegalArgumentException("unknown sensitivity wire mode: " + name);
    }
    Path mapped = root.resolve("local/workspaces/" + game + "/minecraft_server/bin");
    SensitivityRun.pair(mapped, (dir, options) -> {
      var result = run.run(create(mapped, jar, options, dir));
      if (!result.proxyErrors().isEmpty()) throw new IOException("wire errors: " + result.proxyErrors());
      Files.writeString(dir.resolve("observation"), result.norm().traceText + result.clientState());
    });
  }

  static void capture(WireMappedArm arm, List<WirePacket> packets, List<String> errors) throws IOException {
    if (arm == null || arm.observation == null || !errors.isEmpty()) return;
    var out = new StringBuilder("client\tsequence\ttick\tpacket\tvalue\n");
    var chunks = new StringBuilder("client\tsequence\ttick\tfields\traw_sha256\n");
    for (WirePacket packet : packets) {
      if (!WireDecoder.S2C.equals(packet.direction()) || packet.unknown()) continue;
      if (packet.packetId() == 0x32) {
        chunks.append(packet.clientTag()).append('\t').append(packet.dirSeq()).append('\t')
            .append(packet.tick()).append('\t').append(packet.rawFields()).append('\t')
            .append(packet.rawSha256()).append('\n');
      }
      if (packet.packetId() != 4 && packet.packetId() != 9) continue;
      out.append(packet.clientTag()).append('\t').append(packet.dirSeq()).append('\t')
          .append(packet.tick()).append('\t').append(packet.packetId()).append('\t')
          .append(packet.timeValue()).append('\n');
    }
    Files.writeString(arm.observation.resolve("clock.tsv"), out);
    Files.writeString(arm.observation.resolve("prechunk.tsv"), chunks);
  }

  static WireMappedArm forReplay(Path mapped, Path resources) {
    return new WireMappedArm(mapped, resources, List.of(), null);
  }

  static Path extractResources(Path jar, Path resources) throws IOException {
    if (Files.isDirectory(resources)) return resources;
    Files.createDirectories(resources);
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
    return resources;
  }

  private static WireMappedArm create(Path mapped, Path jar, List<String> options, Path arm) throws IOException {
    Path resources = extractResources(jar, arm.resolve("game-resources"));
    return new WireMappedArm(mapped.toRealPath(), resources, options, arm);
  }
}
