import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Java-8-compatible bridge to repository JDK 21 harness utilities (HexDigest, GameSlots,
 * JvmThroughput, VerifyMode, VerifyReceipt) plus tree cleanup and escaping helpers.
 */
final class Protocol29Digest {
  private static final Method SHA256_HEX = resolve("HexDigest", "sha256Hex", byte[].class);
  private static final Method JVM_COMMAND = resolve("JvmThroughput", "command", List.class);
  private static final Method SLOTS_START = resolve("GameSlots", "start",
      ProcessBuilder.class, String.class);
  private static final Method VERIFY_FAST = resolve("VerifyMode", "fast");
  private static final Method VERIFY_REQUIRE = resolve("VerifyMode", "require",
      boolean.class, String.class);
  private static final Method RECEIPT_WRITE = resolve("VerifyReceipt", "write",
      Path.class, String.class, String.class, String.class, Map.class);
  private static final Method OBSERVED_WRITE = resolve("ObservedHashes", "write",
      Path.class, String.class, String.class, String.class, Map.class, Map.class);
  private static final Method TWIN_RESOLVE = resolve("TwinJava", "resolve");
  private static final Method TWIN_EXE = resolve("TwinJava", "executable");
  private static final Method TWIN_CUSTOM = resolve("TwinJava", "isCustom");
  private static final Method TWIN_RECORDS = resolve("TwinJava", "recordsEvidence");
  private static final Method TWIN_VERSION = resolve("TwinJava", "version");
  private static final Method TWIN_MAJOR = resolve("TwinJava", "major");
  private static Object cachedTwin;

  private Protocol29Digest() {
  }

  private static Method resolve(String className, String methodName, Class<?>... params) {
    try {
      Method method = Class.forName(className).getDeclaredMethod(methodName, params);
      method.setAccessible(true);
      return method;
    } catch (Exception error) {
      throw new IllegalStateException(className + "." + methodName
          + " must be on runtime classpath", error);
    }
  }

  private static RuntimeException unwrap(InvocationTargetException error, String context) {
    Throwable cause = error.getCause();
    if (cause instanceof RuntimeException) {
      return (RuntimeException) cause;
    }
    return new IllegalStateException(context + ": "
        + (cause == null ? error.getMessage() : cause.getMessage()), cause);
  }

  static String sha256(byte[] payload) throws IOException {
    try {
      return (String) SHA256_HEX.invoke(null, new Object[] {payload});
    } catch (Exception error) {
      throw new IOException("SHA-256 digest failed", error);
    }
  }

  static List<String> jvmCommand(List<String> command) {
    try {
      Object raw = JVM_COMMAND.invoke(null, command);
      List<String> out = new ArrayList<String>();
      for (Object item : (Iterable<?>) raw) {
        out.add((String) item);
      }
      return out;
    } catch (InvocationTargetException error) {
      throw unwrap(error, "JvmThroughput.command failed");
    } catch (Exception error) {
      throw new IllegalStateException("JvmThroughput.command failed", error);
    }
  }

  static Process startGameSlot(ProcessBuilder pb, String label) throws IOException {
    try {
      return (Process) SLOTS_START.invoke(null, pb, label);
    } catch (InvocationTargetException error) {
      Throwable cause = error.getCause();
      if (cause instanceof IOException) {
        throw (IOException) cause;
      }
      throw unwrap(error, "GameSlots.start failed");
    } catch (Exception error) {
      throw new IOException("GameSlots.start failed", error);
    }
  }

  static boolean fastMode() {
    try {
      return ((Boolean) VERIFY_FAST.invoke(null)).booleanValue();
    } catch (InvocationTargetException error) {
      throw unwrap(error, "VerifyMode.fast failed");
    } catch (Exception error) {
      throw new IllegalStateException("VerifyMode.fast failed", error);
    }
  }

  static void requireVerifyMode(boolean verifies, String command) {
    try {
      VERIFY_REQUIRE.invoke(null, Boolean.valueOf(verifies), command);
    } catch (InvocationTargetException error) {
      throw unwrap(error, "VerifyMode.require failed");
    } catch (Exception error) {
      throw new IllegalStateException("VerifyMode.require failed", error);
    }
  }

  static void writeReceipt(Path root, String key, String command, String result,
      Map<String, String> cases) throws Exception {
    try {
      RECEIPT_WRITE.invoke(null, root, key, command, result, cases);
    } catch (InvocationTargetException error) {
      Throwable cause = error.getCause();
      if (cause instanceof Exception) {
        throw (Exception) cause;
      }
      throw unwrap(error, "VerifyReceipt.write failed");
    }
  }

  /** ObservedHashes.write: every scenario's hash, and the frozen one of each that differs. */
  static void writeObserved(Path root, String key, String command, Map<String, String> cases,
      Map<String, String> differ) throws Exception {
    OBSERVED_WRITE.invoke(null, root, key, command, twinVersion(), cases, differ);
  }

  private static synchronized Object twin() throws Exception {
    if (cachedTwin == null) {
      cachedTwin = TWIN_RESOLVE.invoke(null);
    }
    return cachedTwin;
  }

  static String twinExecutable() throws Exception {
    return (String) TWIN_EXE.invoke(twin());
  }

  static boolean twinCustom() throws Exception {
    return ((Boolean) TWIN_CUSTOM.invoke(twin())).booleanValue();
  }

  /** Whether this twin may freeze and write receipts (the default JDK 21 or the canonical game JDK). */
  static boolean twinRecords() throws Exception {
    return ((Boolean) TWIN_RECORDS.invoke(twin())).booleanValue();
  }

  static String twinVersion() throws Exception {
    return (String) TWIN_VERSION.invoke(twin());
  }

  static int twinMajor() throws Exception {
    return ((Integer) TWIN_MAJOR.invoke(twin())).intValue();
  }

  static String sha256Text(String text) throws IOException {
    return sha256(text.getBytes(StandardCharsets.UTF_8));
  }

  static String sha256File(Path path) throws IOException {
    return sha256(Files.readAllBytes(path));
  }

  static Path resolveDescriptorArchive(Path root, String descriptorRel) throws IOException {
    Properties props = new Properties();
    try (InputStream in = Files.newInputStream(root.resolve(descriptorRel))) {
      props.load(in);
    }
    String expectedSha = props.getProperty("expected.sha256", "").trim();
    Path bucket = root.resolve("local/mods").resolve(expectedSha);
    if (!Files.isDirectory(bucket)) {
      throw new IllegalStateException("missing artifact cache dir: " + bucket);
    }
    List<Path> files;
    try (Stream<Path> stream = Files.list(bucket)) {
      files = stream.filter(Files::isRegularFile)
          .filter(p -> p.toString().endsWith(".zip") || p.toString().endsWith(".jar"))
          .sorted().collect(Collectors.toList());
    }
    if (files.size() != 1) {
      throw new IllegalStateException("expected 1 archive in " + bucket + ", found " + files.size());
    }
    Path archive = files.get(0);
    String actualSha = sha256File(archive);
    if (!expectedSha.equals(actualSha)) {
      throw new IllegalStateException("SHA-256 mismatch for " + archive + ": " + actualSha);
    }
    return archive;
  }

  static void deleteTree(Path target) throws IOException {
    if (!Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
      return;
    }
    if (Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
      List<Path> children;
      try (Stream<Path> stream = Files.list(target)) {
        children = stream.collect(Collectors.toList());
      }
      for (Path child : children) {
        deleteTree(child);
      }
    }
    Files.deleteIfExists(target);
  }

  static String escape(String value) {
    if (value == null) {
      return "<null>";
    }
    StringBuilder sb = new StringBuilder(value.length() + 4);
    sb.append('"');
    for (int i = 0; i < value.length(); i++) {
      char c = value.charAt(i);
      if (c == '\\') {
        sb.append("\\\\");
      } else if (c == '"') {
        sb.append("\\\"");
      } else if (c == '\n') {
        sb.append("\\n");
      } else if (c == '\r') {
        sb.append("\\r");
      } else if (c == '\t') {
        sb.append("\\t");
      } else if (c < 0x20 || c > 0x7E) {
        sb.append(String.format("\\u%04x", Integer.valueOf(c)));
      } else {
        sb.append(c);
      }
    }
    return sb.append('"').toString();
  }
}
