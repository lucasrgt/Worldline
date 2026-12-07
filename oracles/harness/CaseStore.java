import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * A small object store for the shared case cache and the fleet work queue: a local directory, or a Google
 * Cloud Storage prefix reached through the {@code gcloud storage} CLI. Objects are small UTF-8 texts named by
 * slash-separated paths. {@link #create} is the one atomic operation everything else builds on: it writes an
 * object only when none exists (a local {@code CREATE_NEW}, a GCS {@code if-generation-match=0} upload).
 *
 * <p>{@code WORLDLINE_CASE_STORE} selects the store: unset or {@code off} for none, a directory path, or
 * {@code gs://BUCKET/PREFIX}.
 */
interface CaseStore {
  String ENV = "WORLDLINE_CASE_STORE";

  /** The object's text, or null when it does not exist. */
  String get(String path) throws Exception;

  /** Writes the object only if it does not exist; true when this call created it. */
  boolean create(String path, String text) throws Exception;

  /** Writes or replaces the object. */
  void put(String path, String text) throws Exception;

  /** The object paths under {@code prefix} (which ends in '/'), sorted. */
  List<String> list(String prefix) throws Exception;

  /** The store {@link #ENV} names, or null for none. */
  static CaseStore configured(Path root) {
    String value = System.getenv().getOrDefault(ENV, "off").trim();
    if (value.isEmpty() || value.equals("off")) return null;
    if (value.startsWith("gs://")) return new Gcs(value);
    return new Local(root.resolve(value).normalize());
  }

  static void requirePath(String path) {
    if (!path.matches("[A-Za-z0-9._+/-]+") || path.contains("..") || path.startsWith("/"))
      throw new IllegalArgumentException("bad store path " + path);
  }

  /** A directory; atomic create through CREATE_NEW, replace through an atomic move. */
  final class Local implements CaseStore {
    private final Path directory;

    Local(Path directory) {
      this.directory = directory;
    }

    @Override public String get(String path) throws IOException {
      requirePath(path);
      Path file = directory.resolve(path);
      return Files.isRegularFile(file) ? Files.readString(file, StandardCharsets.UTF_8) : null;
    }

    @Override public boolean create(String path, String text) throws IOException {
      requirePath(path);
      Path file = directory.resolve(path);
      Files.createDirectories(file.getParent());
      Path temporary = Files.createTempFile(file.getParent(), ".create-", ".tmp");
      try {
        Files.writeString(temporary, text, StandardCharsets.UTF_8);
        Files.createLink(file, temporary); // fails when the object exists; the content appears whole
        return true;
      } catch (FileAlreadyExistsException exists) {
        return false;
      } catch (UnsupportedOperationException noLinks) {
        try {
          Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW,
              StandardOpenOption.WRITE);
          return true;
        } catch (FileAlreadyExistsException exists) {
          return false;
        }
      } finally {
        Files.deleteIfExists(temporary);
      }
    }

    @Override public void put(String path, String text) throws IOException {
      requirePath(path);
      Path file = directory.resolve(path);
      Files.createDirectories(file.getParent());
      Path temporary = Files.createTempFile(file.getParent(), ".put-", ".tmp");
      Files.writeString(temporary, text, StandardCharsets.UTF_8);
      Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    @Override public List<String> list(String prefix) throws IOException {
      requirePath(prefix);
      Path base = directory.resolve(prefix);
      List<String> found = new ArrayList<>();
      if (Files.isDirectory(base)) collect(base, found);
      found.sort(null);
      return found;
    }

    /** Objects below {@code folder}, without the hidden temporaries of create and put; no links are followed. */
    private void collect(Path folder, List<String> found) throws IOException {
      try (Stream<Path> files = Files.list(folder)) {
        for (Path file : files.toList()) {
          if (file.getFileName().toString().startsWith(".")) continue;
          if (Files.isDirectory(file, java.nio.file.LinkOption.NOFOLLOW_LINKS)) collect(file, found);
          else if (Files.isRegularFile(file, java.nio.file.LinkOption.NOFOLLOW_LINKS))
            found.add(directory.relativize(file).toString().replace('\\', '/'));
        }
      }
    }
  }

  /** A GCS prefix through {@code gcloud storage}; the VM's service account or the user's login authorizes it. */
  final class Gcs implements CaseStore {
    private final String base;

    Gcs(String url) {
      if (!url.matches("gs://[a-z0-9._-]+(/[A-Za-z0-9._+/-]*)?")) throw new IllegalArgumentException("bad GCS url");
      base = url.endsWith("/") ? url : url + "/";
    }

    @Override public String get(String path) throws Exception {
      requirePath(path);
      Result result = gcloud(null, "storage", "cat", base + path);
      if (result.exit == 0) return result.out;
      if (result.err.contains("No URLs matched") || result.err.contains("404") || result.err.contains("not found"))
        return null;
      throw new IOException("gcloud storage cat " + path + ": " + result.err.strip());
    }

    @Override public boolean create(String path, String text) throws Exception {
      requirePath(path);
      Result result = gcloud(text, "storage", "cp", "--if-generation-match=0", "-", base + path);
      if (result.exit == 0) return true;
      if (result.err.contains("412") || result.err.contains("Precondition")) return false;
      throw new IOException("gcloud storage cp " + path + ": " + result.err.strip());
    }

    @Override public void put(String path, String text) throws Exception {
      requirePath(path);
      Result result = gcloud(text, "storage", "cp", "-", base + path);
      if (result.exit != 0) throw new IOException("gcloud storage cp " + path + ": " + result.err.strip());
    }

    @Override public List<String> list(String prefix) throws Exception {
      requirePath(prefix);
      Result result = gcloud(null, "storage", "ls", "-r", base + prefix + "**");
      if (result.exit != 0) {
        if (result.err.contains("matched no objects") || result.err.contains("No URLs matched")) return List.of();
        throw new IOException("gcloud storage ls " + prefix + ": " + result.err.strip());
      }
      List<String> paths = new ArrayList<>();
      for (String line : result.out.split("\n"))
        if (line.startsWith(base) && !line.endsWith("/") && !line.endsWith(":"))
          paths.add(line.substring(base.length()));
      paths.sort(null);
      return paths;
    }

    private record Result(int exit, String out, String err) { }

    private static Result gcloud(String input, String... arguments) throws Exception {
      List<String> command = new ArrayList<>(List.of("gcloud", "--quiet"));
      command.addAll(List.of(arguments));
      Path out = Files.createTempFile("worldline-gcs-", ".out"), err = Files.createTempFile("worldline-gcs-", ".err");
      try {
        ProcessBuilder builder = new ProcessBuilder(command).redirectOutput(out.toFile()).redirectError(err.toFile());
        Process process = builder.start();
        try (var stdin = process.getOutputStream()) {
          if (input != null) stdin.write(input.getBytes(StandardCharsets.UTF_8));
        }
        if (!process.waitFor(120, TimeUnit.SECONDS)) {
          process.destroyForcibly();
          throw new IOException("gcloud " + arguments[1] + " timed out");
        }
        return new Result(process.exitValue(), Files.readString(out, StandardCharsets.UTF_8),
            Files.readString(err, StandardCharsets.UTF_8));
      } finally {
        Files.deleteIfExists(out);
        Files.deleteIfExists(err);
      }
    }
  }
}
