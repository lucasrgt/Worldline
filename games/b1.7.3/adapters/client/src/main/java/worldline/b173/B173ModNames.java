package worldline.b173;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.src.Block;
import net.minecraft.src.Item;

/**
 * Finds a block or an item of an installed mod by the name the mod gave it. A key {@code mod:ruby_block}
 * is the block whose name ends in {@code ruby_block}, {@code rubyBlock} or {@code Ruby Block}; the part
 * before the colon chooses between names that carry a mod, as those of StationAPI do.
 */
final class B173ModNames {
    /** The last ids of the game itself; the two records are the only items after them. */
    private static final int BLOCKS = 96, ITEMS = 359, FIRST_RECORD = 2256, LAST_RECORD = 2257;

    private B173ModNames() {}

    static int block(String key) {
        List<Integer> plain = new ArrayList<>(), exact = new ArrayList<>();
        for (int id = BLOCKS + 1; id < Block.blocksList.length; id++)
            if (Block.blocksList[id] != null) match(key, Block.blocksList[id].getBlockName(), id, plain, exact);
        return only(key, plain, exact);
    }

    static int item(String key) {
        List<Integer> plain = new ArrayList<>(), exact = new ArrayList<>();
        for (int id = ITEMS + 1; id < Item.itemsList.length; id++)
            if (Item.itemsList[id] != null && (id < FIRST_RECORD || id > LAST_RECORD))
                match(key, Item.itemsList[id].getItemName(), id, plain, exact);
        return only(key, plain, exact);
    }

    /** Every name with its id, in the form a key takes after the colon. */
    static List<String> all() {
        List<String> names = new ArrayList<>();
        for (int id = BLOCKS + 1; id < Block.blocksList.length; id++)
            if (Block.blocksList[id] != null) add(names, "block ", Block.blocksList[id].getBlockName(), id);
        for (int id = Math.max(ITEMS + 1, Block.blocksList.length); id < Item.itemsList.length; id++)
            if (Item.itemsList[id] != null && (id < FIRST_RECORD || id > LAST_RECORD))
                add(names, "item ", Item.itemsList[id].getItemName(), id);
        return names;
    }

    private static void add(List<String> names, String kind, String name, int id) {
        if (name != null) names.add(kind + id + " " + snake(name).replaceFirst("^(tile|item)_", ""));
    }

    private static String snake(String name) {
        return name.replaceAll("([a-z0-9])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "_");
    }

    private static void match(String key, String name, int id, List<Integer> plain, List<Integer> exact) {
        if (name == null) return;
        int colon = key.indexOf(':');
        String own = "_" + snake(name), path = "_" + key.substring(colon + 1);
        if (own.endsWith("_" + key.substring(0, colon) + path)) exact.add(id);
        else if (own.equals("_tile" + path) || own.equals("_item" + path)) plain.add(id);
    }

    private static int only(String key, List<Integer> plain, List<Integer> exact) {
        List<Integer> ids = exact.isEmpty() ? plain : exact;
        if (ids.size() > 1) throw new IllegalArgumentException("several mods named " + key + ": ids " + ids);
        return ids.isEmpty() ? -1 : ids.get(0);
    }
}
