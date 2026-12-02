import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Version-3 registry snapshot and namespaced ids. After setup builds the server (and the loader has
 * registered its mods), every registration becomes one line
 * {@code r <kind> <raw> <namespace>:<key> <class>}: kind block, item, entity or tile; raw the
 * numeric id ({@code -} for tile entities, which have none); namespace {@code minecraft} for a
 * class of the official JAR, else the descriptor id of the loader or mod archive that defined the
 * class; key the game's own name (block and item names without {@code tile.}/{@code item.}, the
 * EntityList and TileEntity string ids); class the runtime internal name. Lines are sorted by kind
 * (block, item, entity, tile), then raw id, then namespaced id.
 *
 * <p>An input argument that names a block, item or entity may be a namespaced id instead of a
 * number (version 3 only); it must name exactly one registration of that kind.
 */
final class LockstepRegistry {
  private static final List<String> KINDS = java.util.Collections.unmodifiableList(
      java.util.Arrays.asList("block", "item", "entity", "tile"));
  private static final Map<String, List<String[]>> NAMED = new HashMap<>();
  private static boolean snapshot;

  private LockstepRegistry() {
  }

  static void snapshot(LockstepGame game, LockstepTrace trace) {
    List<String[]> rows = new ArrayList<>();
    game.registry((kind, raw, key, type) -> rows.add(new String[] {kind, raw < 0 ? "-" : Integer.toString(raw),
        LockstepLoaderHooks.owner(type) + ":" + (key == null ? "unnamed" : key), type.getName().replace('.', '/')}));
    rows.sort(Comparator.<String[]>comparingInt(row -> KINDS.indexOf(row[0]))
        .thenComparingInt(row -> row[1].equals("-") ? -1 : Integer.parseInt(row[1])).thenComparing(row -> row[2]));
    for (String[] row : rows) {
      trace.line("r " + String.join(" ", row));
      NAMED.computeIfAbsent(row[0] + " " + row[2], name -> new ArrayList<>()).add(row);
    }
    snapshot = true;
  }

  /** A number, or (version 3) the raw id of the one block or item with that namespaced id. */
  static int id(String kind, String token) {
    if (token.indexOf(':') < 0)
      return Integer.parseInt(token);
    return Integer.parseInt(named(kind, token)[1]);
  }

  /** An EntityList name, or (version 3) the key of the one entity with that namespaced id. */
  static String entity(String token) {
    if (token.indexOf(':') < 0)
      return token;
    String id = named("entity", token)[2];
    return id.substring(id.indexOf(':') + 1);
  }

  private static String[] named(String kind, String token) {
    LockstepScript.require(snapshot, "namespaced ids need a version-3 script: " + token);
    List<String[]> rows = NAMED.getOrDefault(kind + " " + token,
        java.util.Collections.emptyList());
    if (rows.isEmpty() && kind.equals("item")) // an item argument may name a block, as item ids below 256 do
      rows = NAMED.getOrDefault("block " + token, java.util.Collections.emptyList());
    LockstepScript.require(rows.size() == 1, "namespaced " + kind + " id must name one registration: " + token);
    return rows.get(0);
  }
}
