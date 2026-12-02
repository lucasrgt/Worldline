import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Gives a Beta 1.7.3 script the slack its clients need on the real network writer schedule. The
 * b1.7.3 server writer flushes a tick's packets in the next tick, so every server-to-client hop
 * costs one more tick than an immediate send: a client sees the answer to what it did in tick T at
 * the end of tick T + 1, and a login, two round trips, ends two ticks later. Each tick with a client
 * input or an input made through a logged-in player is followed by one free tick (two after a
 * login, and two before tick 1 when the anchor logs in before it), so every input still runs one
 * tick after the client has seen the answers to the inputs before it. Ticks without such inputs
 * keep their spacing.
 */
final class LockstepRetime {
  /** LockstepPlayerInputs.OPS, the client inputs, and the world inputs made through the anchor. */
  private static final Set<String> CLIENT = java.util.Collections.unmodifiableSet(
      new java.util.HashSet<>(java.util.Arrays.asList("login", "logout", "move", "look",
          "movelook", "flying", "steer", "slot", "dig-start", "dig-finish", "dig-status", "drop",
          "place", "use-air", "attack", "interact", "click", "close", "respawn", "chat", "sneak",
          "wake", "swing", "sign", "pset", "pitem", "pspawn", "enchant", "stop-use", "sprint",
          "creative-slot", "abilities", "use", "ignite", "break")));
  private static final Pattern INPUT = Pattern.compile("@ (\\d+) (\\S+)(.*)");

  private LockstepRetime() {
  }

  static String writerLatency(String script) {
    String[] lines = script.split("\n", -1);
    TreeMap<Integer, Integer> slack = new TreeMap<>();
    boolean anchored = false;
    for (String line : lines) {
      anchored |= line.equals("anchor client");
      Matcher input = INPUT.matcher(line);
      if (input.matches() && CLIENT.contains(input.group(2)))
        slack.merge(Integer.parseInt(input.group(1)), input.group(2).equals("login") ? 2 : 1, Math::max);
    }
    int start = anchored ? 2 : 0;
    StringBuilder out = new StringBuilder();
    for (int index = 0; index < lines.length; index++) {
      String line = lines[index];
      Matcher input = INPUT.matcher(line);
      if (input.matches())
        line = "@ " + moved(slack, start, Integer.parseInt(input.group(1))) + " " + input.group(2) + input.group(3);
      else if (line.matches("ticks \\d+"))
        line = "ticks " + moved(slack, start, Integer.parseInt(line.substring(6)));
      out.append(line);
      if (index + 1 < lines.length)
        out.append('\n');
    }
    return out.toString();
  }

  private static int moved(TreeMap<Integer, Integer> slack, int start, int tick) {
    int shift = start;
    for (int value : slack.headMap(tick, false).values())
      shift += value;
    return tick + shift;
  }
}
