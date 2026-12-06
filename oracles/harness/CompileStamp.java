import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.stream.Stream;

/**
 * Lets an oracle keep its compiled class tree across runs. The stamp names the JDK and every
 * input: Java sources by content, game JARs, class trees and other files by size and modification
 * time, directories by their sorted listing. A builder whose stamp is missing or differs deletes
 * its output and compiles from scratch; it writes the stamp only after the whole build succeeded.
 * The stamp is OUTPUT.stamp beside the output directory.
 */
final class CompileStamp {
  private final Path file;
  private final String key;

  CompileStamp(Path output, List<Path> inputs) throws IOException {
    file = output.resolveSibling(output.getFileName() + ".stamp");
    StringBuilder text = new StringBuilder("compile-stamp 1\n").append(System.getProperty("java.home"))
        .append('\n').append(System.getProperty("java.vm.version")).append('\n');
    for (Path input : inputs)
      append(text, input.toAbsolutePath().normalize());
    key = text.toString();
  }

  /** A short hash of the inputs, for builders that keep one output directory per input set. */
  String digest() {
    return HexDigest.hex(HexDigest.sha256().digest(key.getBytes(StandardCharsets.UTF_8))).substring(0, 16);
  }

  /** True when the last complete build used exactly these inputs. */
  boolean current() throws IOException {
    return Files.isRegularFile(file) && Files.readString(file, StandardCharsets.UTF_8).equals(key);
  }

  /** Call before deleting and rebuilding the output, so an interrupted build is never reused. */
  void invalidate() throws IOException {
    Files.deleteIfExists(file);
  }

  void write() throws IOException {
    Files.writeString(file, key, StandardCharsets.UTF_8);
  }

  private static void append(StringBuilder text, Path path) throws IOException {
    BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
    if (attributes.isDirectory()) {
      List<Path> children;
      try (Stream<Path> listing = Files.list(path)) {
        children = listing.sorted().toList();
      }
      text.append(path).append("/\n");
      for (Path child : children)
        append(text, child);
    } else if (path.toString().endsWith(".java")) {
      text.append(path).append(" sha256 ")
          .append(HexDigest.hex(HexDigest.sha256().digest(Files.readAllBytes(path)))).append('\n');
    } else {
      text.append(path).append(' ').append(attributes.size()).append(' ')
          .append(attributes.lastModifiedTime().toMillis()).append('\n');
    }
  }
}
