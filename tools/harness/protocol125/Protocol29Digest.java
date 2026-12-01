import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Java-8-compatible digest and cleanup helpers backed by the repository HexDigest class. */
final class Protocol29Digest {
  private static final Method SHA256_HEX = resolveSha256();

  private Protocol29Digest() {
  }

  private static Method resolveSha256() {
    try {
      Class<?> cls = Class.forName("HexDigest");
      return cls.getMethod("sha256Hex", byte[].class);
    } catch (Exception error) {
      throw new IllegalStateException("HexDigest must be on runtime classpath", error);
    }
  }

  static String sha256(byte[] payload) throws IOException {
    try {
      return (String) SHA256_HEX.invoke(null, new Object[] {payload});
    } catch (Exception error) {
      throw new IOException("SHA-256 digest failed", error);
    }
  }

  static String sha256Text(String text) throws IOException {
    return sha256(text.getBytes(StandardCharsets.UTF_8));
  }

  static String sha256File(Path path) throws IOException {
    return sha256(Files.readAllBytes(path));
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
