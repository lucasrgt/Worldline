import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/** Artifact verification, headless process setup, and DirectoryStream helpers for 1.2.5 checks. */
final class Mc125Paths {
  static final Path MESA_EGL_ICD = Path.of("/usr/share/glvnd/egl_vendor.d/50_mesa.json");

  record VerifiedJar(Path jar, long bytes, String sha256) {
  }

  private Mc125Paths() {
  }

  static VerifiedJar verifyOfficialJar(Path root, String side) throws Exception {
    Path descriptor = root.resolve("games/1.2.5/artifacts/minecraft-1.2.5-" + side + ".properties");
    Properties props = StrictProperties.load(descriptor);
    Path jar = root.resolve(required(props, "local.path")).normalize();
    require(Files.isRegularFile(jar),
        "missing official 1.2.5 " + side + " JAR: " + jar + "; run Acquire.java 1.2.5 " + side);
    long expectedBytes = Long.parseLong(required(props, "expected.bytes"));
    long actualBytes = Files.size(jar);
    require(actualBytes == expectedBytes,
        side + " JAR byte size mismatch: " + actualBytes + " != " + expectedBytes);
    String expectedSha = required(props, "expected.sha256");
    String actualSha = HexDigest.sha256Hex(Files.readAllBytes(jar));
    require(actualSha.equals(expectedSha),
        side + " JAR SHA-256 mismatch: " + actualSha + " != " + expectedSha);
    return new VerifiedJar(jar, actualBytes, actualSha);
  }

  static void applyHeadlessEnv(Map<String, String> env, boolean mesaOffscreen) {
    env.remove("DISPLAY");
    env.remove("WAYLAND_DISPLAY");
    env.remove("XAUTHORITY");
    if (mesaOffscreen) {
      env.put("LIBGL_ALWAYS_SOFTWARE", "1");
      env.put("GALLIUM_DRIVER", "llvmpipe");
      env.put("LP_NUM_THREADS", "1");
      env.put("EGL_LOG_LEVEL", "fatal");
      if (Files.isRegularFile(MESA_EGL_ICD)) {
        env.put("__EGL_VENDOR_LIBRARY_FILENAMES", MESA_EGL_ICD.toString());
      }
    }
  }

  static List<Path> collectJavaFiles(Path dir, String excludeFilename) throws IOException {
    List<Path> found = new ArrayList<>();
    scanJava(dir, excludeFilename, found);
    Collections.sort(found);
    return found;
  }

  private static void scanJava(Path dir, String exclude, List<Path> out) throws IOException {
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
      for (Path entry : stream) {
        if (Files.isDirectory(entry)) {
          scanJava(entry, exclude, out);
        } else if (entry.getFileName().toString().endsWith(".java")
            && (exclude == null || !entry.getFileName().toString().equals(exclude))) {
          out.add(entry);
        }
      }
    }
  }

  static int countMcaFiles(Path regionDir) throws IOException {
    if (!Files.isDirectory(regionDir)) {
      return 0;
    }
    int count = 0;
    try (DirectoryStream<Path> stream = Files.newDirectoryStream(regionDir)) {
      for (Path entry : stream) {
        if (Files.isRegularFile(entry) && entry.getFileName().toString().endsWith(".mca")
            && Files.size(entry) > 0) {
          count++;
        }
      }
    }
    return count;
  }

  static void recreateDir(Path dir) throws IOException {
    if (Files.exists(dir)) {
      removeTree(dir);
    }
    Files.createDirectories(dir);
  }

  static void removeTree(Path path) throws IOException {
    if (Files.isDirectory(path)) {
      try (DirectoryStream<Path> entries = Files.newDirectoryStream(path)) {
        for (Path child : entries) {
          removeTree(child);
        }
      }
    }
    Files.deleteIfExists(path);
  }

  static int waitChecked(Process process, int timeoutSeconds, String label, String output)
      throws Exception {
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
      process.descendants().sorted(Comparator.comparingLong(ProcessHandle::pid).reversed())
          .forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
      throw new IllegalStateException(label + " timed out after " + timeoutSeconds + "s\n" + output);
    }
    return process.exitValue();
  }

  static String javaBin(String tool) {
    return Path.of(System.getProperty("java.home"), "bin", tool).toString();
  }

  static String required(Properties props, String key) {
    String val = props.getProperty(key);
    require(val != null && !val.isBlank(), "missing property: " + key);
    return val.trim();
  }

  static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException(message);
    }
  }
}
