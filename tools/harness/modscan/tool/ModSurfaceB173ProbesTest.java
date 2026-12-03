import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * Self-test for {@link ModSurfaceB173Probes}: probe archives the census must exclude without an
 * {@code artifacts/mods/} descriptor, third-party archives it must keep, and the fail-closed tree.
 * {@link ModSurfaceB173Runner} runs it before every census.
 */
final class ModSurfaceB173ProbesTest {
  private ModSurfaceB173ProbesTest() {
  }

  public static void main(String[] arguments) throws Exception {
    run(Paths.get("").toAbsolutePath().normalize());
    System.out.println("ModSurfaceB173ProbesTest passed");
  }

  static void run(Path root) throws Exception {
    ModSurfaceB173Probes probes = ModSurfaceB173Probes.load(root);
    // An Ornithe client probe built from a sibling package, renamed, with no descriptor.
    expect(probes, "renamed-client.jar", "worldline-probe-ornithe-client", true,
        "worldline/probe/ornithe/client/ProbeBlock.class",
        "worldline/probe/ornithe/client/mixin/MinecraftTickMixin.class");
    expect(probes, "renamed-client.jar", null, true,
        "worldline/probe/ornithe/client/WorldlineOrnitheClientInit.class");
    // A ModLoader probe: default-package classes named after the probe sources.
    expect(probes, "probe.jar", null, true,
        "mod_WorldlineProbe.class", "WorldlineProbeBlock.class", "WorldlineProbeEntity$1.class");
    // Only the probe file name is left.
    expect(probes, "worldline-probe-future-1.0.jar", null, true, "a/b/C.class");
    // Third-party archives stay in the census, also when they bundle one probe-named class.
    expect(probes, "mod_Foo.zip", null, false, "mod_Foo.class", "WorldlineProbeBlock.class");
    expect(probes, "example-1.0.jar", "examplemod", false, "com/example/Example.class");
    expect(probes, "worldlineish.jar", "worldlinemod", false, "worldline/other/Thing.class");
    failsClosed();
  }

  private static void expect(ModSurfaceB173Probes probes, String fileName, String modId,
      boolean excluded, String... classes) {
    Map<String, byte[]> classMap = new TreeMap<String, byte[]>();
    for (String name : classes) {
      classMap.put(name, new byte[0]);
    }
    Map<String, String> text = new TreeMap<String, String>();
    if (modId != null) {
      text.put("fabric.mod.json", "{\"schemaVersion\":1,\"id\":\"" + modId + "\"}");
    }
    String reason = probes.reason(fileName, new ZipReader.ZipContents(
        classMap, text, Collections.<String, byte[]>emptyMap()));
    if ((reason != null) != excluded) {
      throw new AssertionError(fileName + ": expected " + (excluded ? "excluded" : "kept")
          + ", got " + reason);
    }
  }

  private static void failsClosed() throws Exception {
    Path temp = Files.createTempDirectory("modsurf-probes");
    try {
      refuse(temp, "missing tree");
      Files.createDirectories(temp.resolve(ModSurfaceB173Probes.TREE));
      refuse(temp, "empty tree");
      Path source = temp.resolve(ModSurfaceB173Probes.TREE).resolve("Stub.java");
      Files.write(source, "package net.minecraft.src;\nclass Stub {}\n".getBytes(StandardCharsets.UTF_8));
      refuse(temp, "probe package outside the worldline namespace");
    } finally {
      delete(temp);
    }
  }

  private static void refuse(Path root, String label) throws Exception {
    try {
      ModSurfaceB173Probes.load(root);
    } catch (IllegalStateException expected) {
      return;
    }
    throw new AssertionError("probe tree accepted: " + label);
  }

  private static void delete(Path dir) throws Exception {
    List<Path> all = new ArrayList<Path>();
    Deque<Path> queue = new ArrayDeque<Path>();
    queue.add(dir);
    while (!queue.isEmpty()) {
      Path next = queue.poll();
      all.add(next);
      if (Files.isDirectory(next)) {
        try (Stream<Path> stream = Files.list(next)) {
          stream.forEach(queue::add);
        }
      }
    }
    Collections.reverse(all);
    for (Path path : all) {
      Files.deleteIfExists(path);
    }
  }
}
