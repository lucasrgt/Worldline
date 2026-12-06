import java.nio.file.Path;
import java.util.List;

/** Contract and shared assertions for mod-scoped Protocol 29 scenarios. */
final class Protocol29Scenario {
  private Protocol29Scenario() {
  }

  interface Runner {
    Outcome run(Path workDir, Path serverJar) throws Exception;
  }

  static final class Spec {
    final String id;
    final String pillar;
    final Runner runner;

    Spec(String id, String pillar, Runner runner) {
      this.id = id;
      this.pillar = pillar;
      this.runner = runner;
    }
  }

  static final class Outcome {
    final String trace;
    final String signal;

    Outcome(String trace, String signal) {
      this.trace = trace;
      this.signal = signal;
    }
  }

  static void require(boolean condition, String message) {
    if (!condition) {
      throw new IllegalStateException("assertion failed: " + message);
    }
  }

  static String nonEmptySlots(List<Protocol29Packet.ItemSlot> slots) {
    StringBuilder sb = new StringBuilder();
    boolean first = true;
    for (int i = 0; i < slots.size(); i++) {
      Protocol29Packet.ItemSlot s = slots.get(i);
      if (!s.isEmpty()) {
        if (!first) {
          sb.append(',');
        }
        first = false;
        sb.append(i).append('=').append(s.describe());
      }
    }
    return sb.toString();
  }
}
