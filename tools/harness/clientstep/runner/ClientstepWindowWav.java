import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Summary of one run's mixed OpenAL output (the OpenAL Soft {@code wave} backend, 16-bit PCM). The
 * mixer runs on wall time, so the samples are not bit-stable between runs; the summary gives the
 * PCM hash, the length, the peak and the RMS level, and the start of the first audible block, for
 * the record. Nothing in it is frozen.
 */
final class ClientstepWindowWav {
  private ClientstepWindowWav() {
  }

  static String summary(Path wav) throws Exception {
    if (!Files.isRegularFile(wav))
      return "wav=missing";
    byte[] bytes = Files.readAllBytes(wav);
    ByteBuffer b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    if (bytes.length < 44 || b.getInt(0) != 0x46464952 || b.getInt(8) != 0x45564157)
      return "wav=unreadable bytes=" + bytes.length;
    int channels = 0, rate = 0, bits = 0, offset = 12;
    while (offset + 8 <= bytes.length) {
      int id = b.getInt(offset), length = b.getInt(offset + 4);
      if (id == 0x20746d66) { // "fmt "
        channels = b.getShort(offset + 10);
        rate = b.getInt(offset + 12);
        bits = b.getShort(offset + 22);
      } else if (id == 0x61746164) { // "data"
        int start = offset + 8;
        int end = length < 0 || start + (long) length > bytes.length ? bytes.length : start + length;
        return levels(Arrays.copyOfRange(bytes, start, end), channels, rate, bits);
      }
      offset += 8 + length + (length & 1);
    }
    return "wav=no-data";
  }

  private static String levels(byte[] data, int channels, int rate, int bits) throws Exception {
    if (bits != 16 || channels <= 0 || rate <= 0)
      return "wav=format channels=" + channels + " rate=" + rate + " bits=" + bits;
    ByteBuffer b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
    int samples = data.length / 2, peak = 0, first = -1;
    double energy = 0;
    for (int index = 0; index < samples; index++) {
      int value = b.getShort(index * 2);
      peak = Math.max(peak, Math.abs(value));
      energy += (double) value * value;
      if (first < 0 && Math.abs(value) > 64)
        first = index / channels;
    }
    double seconds = (double) samples / channels / rate;
    return String.format(java.util.Locale.ROOT, "wav pcm=%s seconds=%.3f peak=%d rms=%.1f first-audible=%s",
        HexDigest.sha256Hex(data).substring(0, 16), seconds, peak, Math.sqrt(energy / Math.max(1, samples)),
        first < 0 ? "-" : String.format(java.util.Locale.ROOT, "%.3fs", (double) first / rate));
  }
}
