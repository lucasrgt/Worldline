import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Where a server-simulation variant's PIN and artifact descriptors live: committed under
 * {@code evidence/} and {@code artifacts/}, or local-only (third-party mods) under gitignored
 * {@code local/}, {@code WORLDLINE_LOCKSTEP_EVIDENCE_ROOT}, {@code WORLDLINE_LOCKSTEP_DESCRIPTORS}
 * or a PIN's {@code mod.descriptors.dir}.
 */
final class ServerLockstepLocalFiles {
  private ServerLockstepLocalFiles() {
  }

  /** The variant's PIN; the committed one wins over the local one, an evidence root over both. */
  static Path pin(Path root, String gameId, String id) {
    String custom = System.getenv("WORLDLINE_LOCKSTEP_EVIDENCE_ROOT");
    if (custom != null && !custom.isBlank()) {
      Path candidate = root.resolve(custom.trim()).resolve(gameId).resolve(id).resolve("server-simulation/PIN");
      require(Files.isRegularFile(candidate), "no server-simulation variant " + id + " (" + candidate + ")");
      return candidate;
    }
    Path committed = root.resolve("evidence").resolve(gameId).resolve(id).resolve("server-simulation/PIN");
    if (Files.isRegularFile(committed))
      return committed;
    Path local = root.resolve("local/evidence").resolve(gameId).resolve(id).resolve("server-simulation/PIN");
    require(Files.isRegularFile(local), "no server-simulation variant " + id + " ("
        + root.relativize(committed) + " or " + root.relativize(local) + ")");
    return local;
  }

  /** Whether a PIN sits under local/ (then freeze also seals it). */
  static boolean local(Path root, Path pin) {
    return pin.toAbsolutePath().normalize().startsWith(root.resolve("local").toAbsolutePath().normalize());
  }

  /** The first descriptor ID.properties found for a loader, library or mod entry, or null. */
  static Path descriptor(Path root, String kind, String id, String extraDir) {
    String bucket = kind.equals("mod") ? "mods" : "loaders";
    List<Path> candidates = new ArrayList<>();
    candidates.add(root.resolve("artifacts").resolve(bucket).resolve(id + ".properties"));
    if (extraDir != null && !extraDir.isBlank() && !extraDir.equals("-"))
      candidates.add(root.resolve(extraDir.trim()).normalize().resolve(id + ".properties"));
    String envDir = System.getenv("WORLDLINE_LOCKSTEP_DESCRIPTORS");
    if (envDir != null && !envDir.isBlank())
      candidates.add(root.resolve(envDir.trim()).resolve(id + ".properties"));
    candidates.add(root.resolve("local/artifacts").resolve(bucket).resolve(id + ".properties"));
    for (Path candidate : candidates)
      if (Files.isRegularFile(candidate))
        return candidate;
    return null;
  }

  private static void require(boolean condition, String message) {
    if (!condition)
      throw new IllegalStateException(message);
  }
}
