import java.nio.file.Path;

/**
 * Where the committed descriptor of a PIN's {@code loader.N}, {@code library.N} or {@code mod.N} lives. The gate's
 * {@code EvidencePin} and both variant oracles ask here, so a moved directory fails the gate and not only a run.
 */
final class ModDescriptors {
  private ModDescriptors() {
  }

  static Path committed(Path root, String kind, String id) {
    return root.resolve(kind.equals("mod") ? "loaders/mods" : "loaders/artifacts").resolve(id + ".properties");
  }
}
