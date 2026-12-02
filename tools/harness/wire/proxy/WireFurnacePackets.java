import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Compare the two TCP streams without relying on the recorder's inter-thread arrival order. */
final class WireFurnacePackets {
  private record Packet(String id, String length, String digest) {}
  private record Streams(List<Packet> upstream, List<Packet> downstream) {}

  private static Streams read(Path path) throws IOException {
    Streams streams = new Streams(new ArrayList<>(), new ArrayList<>());
    for (String line : Files.readAllLines(path)) {
      String[] fields = line.split("\t", -1);
      int n = fields.length;
      if (n < 8 || !fields[n - 2].startsWith("raw_len=") || !fields[n - 1].startsWith("raw_sha256="))
        throw new IOException("invalid furnace wire frame in " + path);
      List<Packet> stream = switch (fields[1]) {
        case "C2S" -> streams.upstream();
        case "S2C" -> streams.downstream();
        default -> throw new IOException("invalid furnace wire direction in " + path);
      };
      if (!Integer.toString(stream.size() + 1).equals(fields[2]))
        throw new IOException("nonconsecutive furnace wire sequence in " + path + ": " + fields[2]);
      stream.add(new Packet(fields[3], fields[n - 2], fields[n - 1]));
    }
    if (streams.upstream().isEmpty() || streams.downstream().isEmpty())
      throw new IOException("incomplete furnace wire capture in " + path);
    return streams;
  }

  static void compare(Path reference, Path observed) throws IOException {
    Streams expected = read(reference), actual = read(observed);
    compare("C2S", observed, expected.upstream(), actual.upstream());
    compare("S2C", observed, expected.downstream(), actual.downstream());
  }

  private static void compare(String direction, Path path, List<Packet> expected, List<Packet> actual) {
    for (int i = 0; i < Math.max(expected.size(), actual.size()); i++) {
      Packet left = i < expected.size() ? expected.get(i) : null;
      Packet right = i < actual.size() ? actual.get(i) : null;
      if (!java.util.Objects.equals(left, right))
        throw new IllegalStateException("furnace wire mismatch in " + path + " at " + direction + " packet "
            + (i + 1) + ": expected " + left + ", received " + right);
    }
  }

  private WireFurnacePackets() {}
}
