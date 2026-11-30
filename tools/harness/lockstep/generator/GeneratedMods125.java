import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Seeded generator of modded Minecraft 1.2.5 ({@code lockstep-script 4}) scripts that mixes the
 * full vanilla 1.2.5 generated workload with namespaced mod blocks, items, entities and client GUI
 * interactions on a dedicated op client. Vanilla {@link LockstepGenerator} output is unchanged.
 */
public final class GeneratedMods125 {
  private GeneratedMods125() {
  }

  /**
   * Produces a deterministic modded version-4 script. Each block entry is {@code ns:key,maxMeta};
   * each item entry is {@code ns:key,damage}; each entity entry is {@code ns:key}.
   */
  public static String generate(long seed, int ticks, List<String> modHeaders,
      List<String> modBlocks, List<String> modItems, List<String> modEntities,
      List<String> guiBlocks) {
    String base = LockstepGenerator.generate(seed, ticks, "1.2.5");
    List<String> headers = new ArrayList<>();
    Map<Integer, List<String>> agenda = new TreeMap<>();
    for (String line : base.split("\n")) {
      if (line.startsWith("@ ")) {
        int sep = line.indexOf(' ', 2);
        int tick = Integer.parseInt(line.substring(2, sep));
        agenda.computeIfAbsent(tick, k -> new ArrayList<>()).add(line.substring(sep + 1));
      } else if (!line.isEmpty()) {
        headers.add(line);
      }
    }
    int nextClient = maxClient(agenda) + 1;
    Random rng = new Random(seed ^ 0x4D4F44313235L);
    at(agenda, 5, "login " + nextClient + " modtester 1");
    int free = 14;
    for (int tick = 10; tick <= ticks - 4; tick++) {
      if (tick % 3 == 0 && !modBlocks.isEmpty()) {
        String[] b = modBlocks.get(rng.nextInt(modBlocks.size())).split(",");
        int maxMeta = b.length > 1 ? Integer.parseInt(b[1]) : 0;
        int meta = maxMeta == 0 ? 0 : rng.nextInt(maxMeta + 1);
        int dx = rng.nextInt(21) - 10, dz = rng.nextInt(21) - 10;
        at(agenda, tick, "set " + dx + " ~0 " + dz + " " + b[0] + " " + meta);
      }
      if (tick % 4 == 0 && !modItems.isEmpty()) {
        String[] it = modItems.get(rng.nextInt(modItems.size())).split(",");
        int dmg = it.length > 1 ? Integer.parseInt(it[1]) : 0;
        int dx = rng.nextInt(21) - 10, dz = rng.nextInt(21) - 10;
        at(agenda, tick, "item " + dx + " ~1 " + dz + " " + it[0] + " " + (1 + rng.nextInt(3)) + " " + dmg);
      }
      if (tick % 19 == 0 && !modEntities.isEmpty()) {
        String ent = modEntities.get(rng.nextInt(modEntities.size()));
        int dx = rng.nextInt(15) - 7, dz = rng.nextInt(15) - 7;
        at(agenda, tick, "spawn " + dx + " ~1 " + dz + " " + ent + " " + rng.nextInt(360));
      }
      if (tick >= free && tick + 16 <= ticks) {
        free = clientModStep(agenda, rng, nextClient, tick, modBlocks, modItems, guiBlocks);
      }
    }
    StringBuilder out = new StringBuilder();
    for (String h : headers) {
      out.append(h).append('\n');
      if (h.startsWith("digest-every ")) {
        for (String mh : modHeaders)
          out.append(mh).append('\n');
      }
    }
    for (Map.Entry<Integer, List<String>> entry : agenda.entrySet())
      for (String op : entry.getValue())
        out.append("@ ").append(entry.getKey()).append(' ').append(op).append('\n');
    return out.toString();
  }

  private static int clientModStep(Map<Integer, List<String>> agenda, Random rng, int p, int tick,
      List<String> modBlocks, List<String> modItems, List<String> guiBlocks) {
    int choice = rng.nextInt(3);
    if (choice == 0 && !guiBlocks.isEmpty()) {
      String[] b = guiBlocks.get(rng.nextInt(guiBlocks.size())).split(",");
      int maxMeta = b.length > 1 ? Integer.parseInt(b[1]) : 0;
      int meta = maxMeta == 0 ? 0 : rng.nextInt(maxMeta + 1);
      at(agenda, tick, "pset " + p + " 2 0 0 " + b[0] + " " + meta);
      at(agenda, tick + 1, "pitem " + p + " 0 0 0 265 4 0");
      at(agenda, tick + 12, "place " + p + " 2 0 0 1");
      at(agenda, tick + 14, "click " + p + " 0 0 0");
      at(agenda, tick + 15, "close " + p);
      return tick + 18;
    }
    if (choice == 1 && !modItems.isEmpty()) {
      String[] it = modItems.get(rng.nextInt(modItems.size())).split(",");
      int dmg = it.length > 1 ? Integer.parseInt(it[1]) : 0;
      at(agenda, tick, "slot " + p + " " + rng.nextInt(9));
      at(agenda, tick + 1, "drop " + p);
      at(agenda, tick + 2, "pitem " + p + " 0 0 0 " + it[0] + " 1 " + dmg);
      at(agenda, tick + 14, "place " + p + " 1 0 0 1");
      at(agenda, tick + 15, "use-air " + p);
      return tick + 18;
    }
    if (!modBlocks.isEmpty()) {
      String[] b = modBlocks.get(rng.nextInt(modBlocks.size())).split(",");
      int maxMeta = b.length > 1 ? Integer.parseInt(b[1]) : 0;
      int meta = maxMeta == 0 ? 0 : rng.nextInt(maxMeta + 1);
      at(agenda, tick, "pset " + p + " 1 0 1 " + b[0] + " " + meta);
      at(agenda, tick + 2, "place " + p + " 1 0 1 1");
      at(agenda, tick + 4, "dig-start " + p + " 1 0 1 1");
      at(agenda, tick + 10, "dig-finish " + p + " 1 0 1 1");
      return tick + 14;
    }
    return tick + 10;
  }

  private static int maxClient(Map<Integer, List<String>> agenda) {
    int max = 0;
    for (List<String> ops : agenda.values())
      for (String op : ops)
        if (op.startsWith("login "))
          max = Math.max(max, Integer.parseInt(op.split(" ")[1]));
    return max;
  }

  private static void at(Map<Integer, List<String>> agenda, int tick, String op) {
    agenda.computeIfAbsent(tick, k -> new ArrayList<>()).add(op);
  }
}
