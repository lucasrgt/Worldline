import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Local inputs of the real-window driver, none of them committed:
 * <ul>
 * <li>the RetroMCP workspace's LWJGL 2.9.4 and OpenAL natives, without JInput's (Controllers.create
 * then finds no controller, as on a machine without one, and never opens a host input device). Its
 * {@code liblwjgl64.so} requires version
 * {@code SUNWprivate_1.1} of {@code libjawt.so}, which JDK 9 and later no longer define, so the copy
 * here marks that one version need weak (ELF {@code VER_FLG_WEAK}); the symbol binds as before;
 * <li>the user's sound resources ({@code WORLDLINE_SOUND_RESOURCES}, default {@code local/resources}:
 * {@code newsound/}, {@code music/}, ...), copied into each run's {@code .minecraft/resources} in
 * sorted order and pinned by a manifest hash;
 * <li>one OpenAL Soft configuration per run: the {@code wave} backend, 44.1 kHz stereo 16-bit, to
 * {@code RUN/mixed.wav}.
 * </ul>
 */
final class ClientstepWindowResources {
  private final ClientstepWorkspace w;
  private final Path out;
  final Path source;
  final String manifest;
  final List<String> files = new ArrayList<>();

  ClientstepWindowResources(ClientstepWorkspace workspace, Path out) throws Exception {
    w = workspace;
    this.out = out;
    String configured = System.getenv("WORLDLINE_SOUND_RESOURCES");
    Path given = configured == null ? w.root.resolve("local/resources") : Path.of(configured);
    ClientstepWorkspace.require(Files.isDirectory(given.resolve("newsound")), "sound resources are missing: " + given
        + " needs newsound/ and music/ from a Beta 1.7.3 resources folder (set WORLDLINE_SOUND_RESOURCES)");
    source = given.toRealPath();
    StringBuilder text = new StringBuilder();
    List<Path> tree = new ArrayList<>(SafeTreeDelete.paths(source));
    tree.sort(null);
    for (Path file : tree) {
      if (!Files.isRegularFile(file))
        continue;
      String relative = source.relativize(file).toString().replace('\\', '/');
      files.add(relative);
      text.append(relative).append('\t').append(HexDigest.sha256Hex(Files.readAllBytes(file))).append('\n');
    }
    manifest = HexDigest.sha256Hex(text.toString().getBytes(StandardCharsets.UTF_8));
  }

  /** Copies every resource file in sorted path order, so each run's directories list alike. */
  void install(Path target) throws IOException {
    for (String relative : files) {
      Path to = target.resolve(relative);
      Files.createDirectories(to.getParent());
      Files.copy(source.resolve(relative), to);
    }
  }

  Path natives() throws IOException {
    Path natives = out.resolve("natives");
    if (Files.isRegularFile(natives.resolve("liblwjgl64.so")))
      return natives;
    Files.createDirectories(natives);
    Path from = w.workspace.resolve("libraries/natives");
    // JInput's native is left out: its Linux plugin would open the host's /dev/input devices
    Files.copy(from.resolve("libopenal64.so"), natives.resolve("libopenal64.so"));
    byte[] lwjgl = Files.readAllBytes(from.resolve("liblwjgl64.so"));
    weakVersion(lwjgl, "libjawt.so", "SUNWprivate_1.1");
    Files.write(natives.resolve("liblwjgl64.so"), lwjgl);
    return natives;
  }

  Path alsoft(Path run) throws IOException {
    Path conf = run.resolve("alsoft.conf");
    Files.writeString(conf, "drivers=wave\nchannels=stereo\nsample-type=int16\nfrequency=44100\n\n[wave]\nfile="
        + run.resolve("mixed.wav") + "\n", StandardCharsets.UTF_8);
    return conf;
  }

  /** Sets VER_FLG_WEAK on the one Vernaux entry naming VERSION of FILE in an ELF64 object. */
  static void weakVersion(byte[] elf, String file, String version) {
    ByteBuffer b = ByteBuffer.wrap(elf).order(ByteOrder.LITTLE_ENDIAN);
    ClientstepWorkspace.require(b.getInt(0) == 0x464c457f && elf[4] == 2 && elf[5] == 1, "not a little-endian ELF64");
    long sections = b.getLong(0x28);
    int size = b.getShort(0x3a) & 0xffff, count = b.getShort(0x3c) & 0xffff, patched = 0;
    for (int index = 0; index < count; index++) {
      int header = (int) (sections + (long) index * size);
      if (b.getInt(header + 4) != 0x6ffffffe) // SHT_GNU_verneed
        continue;
      int strings = (int) b.getLong((int) (sections + (long) b.getInt(header + 0x28) * size) + 0x18);
      int need = (int) b.getLong(header + 0x18);
      while (true) {
        boolean match = text(elf, strings + b.getInt(need + 4)).equals(file);
        int aux = need + b.getInt(need + 8);
        for (int entry = 0; entry < (b.getShort(need + 2) & 0xffff); entry++) {
          if (match && text(elf, strings + b.getInt(aux + 8)).equals(version)) {
            b.putShort(aux + 4, (short) (b.getShort(aux + 4) | 2));
            patched++;
          }
          aux += b.getInt(aux + 12);
        }
        if (b.getInt(need + 12) == 0)
          break;
        need += b.getInt(need + 12);
      }
    }
    ClientstepWorkspace.require(patched == 1, "expected one " + file + " " + version + " version need, found "
        + patched);
  }

  private static String text(byte[] elf, int offset) {
    int end = offset;
    while (elf[end] != 0)
      end++;
    return new String(elf, offset, end - offset, StandardCharsets.US_ASCII);
  }
}
