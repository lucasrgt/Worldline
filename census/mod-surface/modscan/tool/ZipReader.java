import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * Reads JAR/ZIP entries reliably from disk or memory, using {@link ZipFile} (central directory)
 * whenever possible so STORED entries with bit-3 data descriptors (common in MultiMC packs)
 * parse without {@link ZipInputStream} failures.
 */
final class ZipReader {
  private static final int MAX_TEXT_BYTES = 512 * 1024;

  private ZipReader() {
  }

  record ZipContents(
      Map<String, byte[]> classes,
      Map<String, String> textEntries,
      Map<String, byte[]> nestedArchives) {
  }

  static ZipContents readFile(Path file, boolean collectNested) throws IOException {
    Map<String, byte[]> classes = new TreeMap<>();
    Map<String, String> textEntries = new TreeMap<>();
    Map<String, byte[]> nested = new TreeMap<>();
    try (ZipFile zip = openZipFile(file)) {
      Enumeration<? extends ZipEntry> entries = zip.entries();
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        if (entry.isDirectory()) continue;
        String name = normalizeEntry(entry.getName());
        if (name.endsWith(".class")) {
          classes.put(name, readEntry(zip, entry));
        } else if (collectNested && isArchiveName(name)) {
          nested.put(name, readEntry(zip, entry));
        } else if (isInterestingText(name)) {
          byte[] bytes = readEntry(zip, entry);
          if (bytes.length <= MAX_TEXT_BYTES) {
            textEntries.put(name, new String(bytes, StandardCharsets.UTF_8));
          }
        }
      }
    }
    return new ZipContents(classes, textEntries, nested);
  }

  static ZipContents readBytes(byte[] raw, boolean collectNested) throws IOException {
    Map<String, byte[]> classes = new TreeMap<>();
    Map<String, String> textEntries = new TreeMap<>();
    Map<String, byte[]> nested = new TreeMap<>();
    try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(raw))) {
      for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
        if (entry.isDirectory()) continue;
        String name = normalizeEntry(entry.getName());
        if (name.endsWith(".class")) {
          classes.put(name, zip.readAllBytes());
        } else if (collectNested && isArchiveName(name)) {
          nested.put(name, zip.readAllBytes());
        } else if (isInterestingText(name)) {
          byte[] bytes = zip.readAllBytes();
          if (bytes.length <= MAX_TEXT_BYTES) {
            textEntries.put(name, new String(bytes, StandardCharsets.UTF_8));
          }
        }
      }
      return new ZipContents(classes, textEntries, nested);
    } catch (Exception streamError) {
      return readBytesViaTempZipFile(raw, collectNested);
    }
  }

  private static ZipContents readBytesViaTempZipFile(byte[] raw, boolean collectNested)
      throws IOException {
    Path tmp = Files.createTempFile("worldline-modscan-", ".zip");
    try {
      Files.write(tmp, raw);
      return readFile(tmp, collectNested);
    } catch (Exception ignored) {
      return new ZipContents(new TreeMap<>(), new TreeMap<>(), new TreeMap<>());
    } finally {
      Files.deleteIfExists(tmp);
    }
  }

  private static ZipFile openZipFile(Path file) throws IOException {
    try {
      return new ZipFile(file.toFile(), StandardCharsets.UTF_8);
    } catch (IllegalArgumentException | IOException utf8Error) {
      return new ZipFile(file.toFile(), StandardCharsets.ISO_8859_1);
    }
  }

  private static byte[] readEntry(ZipFile zip, ZipEntry entry) throws IOException {
    try (InputStream in = zip.getInputStream(entry)) {
      return in.readAllBytes();
    }
  }

  static boolean isArchiveName(String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    return lower.endsWith(".jar") || lower.endsWith(".zip");
  }

  private static boolean isInterestingText(String name) {
    String lower = name.toLowerCase(Locale.ROOT);
    return lower.endsWith(".json") || lower.endsWith(".info") || lower.endsWith(".cfg")
        || lower.endsWith(".properties") || lower.endsWith(".props")
        || lower.endsWith("btwconfig.txt") || lower.endsWith(".accesswidener")
        || lower.equals("meta-inf/manifest.mf");
  }

  static String normalizeEntry(String raw) {
    String cleaned = raw.replace('\\', '/');
    while (cleaned.startsWith("/")) {
      cleaned = cleaned.substring(1);
    }
    return cleaned;
  }
}
