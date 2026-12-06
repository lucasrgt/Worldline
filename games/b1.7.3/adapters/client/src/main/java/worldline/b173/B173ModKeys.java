package worldline.b173;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Item;

/** Block and item keys that mods named for what they registered in one runtime. */
final class B173ModKeys {
    private final Map<String, Integer> blocks = new HashMap<>(), items = new HashMap<>();

    void block(String key, int blockId) {
        require(key);
        if (blockId < 1 || blockId > 255 || Block.blocksList[blockId] == null)
            throw new IllegalArgumentException("no registered block with id " + blockId + " for " + key);
        put(blocks, key, blockId);
    }

    void item(String key, int itemId) {
        require(key);
        if (itemId < 256 || itemId >= Item.itemsList.length || Item.itemsList[itemId] == null)
            throw new IllegalArgumentException("no registered item with id " + itemId + " for " + key);
        put(items, key, itemId);
    }

    int blockId(String key) { Integer value = blocks.get(key); return value == null ? -1 : value; }
    int itemId(String key) { Integer value = items.get(key); return value == null ? -1 : value; }

    private void put(Map<String, Integer> ids, String key, int id) {
        if (blocks.containsKey(key) || items.containsKey(key) || ids.containsValue(id))
            throw new IllegalStateException("key or id is already named: " + key + " = " + id);
        ids.put(key, id);
    }

    private static void require(String key) {
        if (key == null || !key.matches("[a-z0-9_]{1,64}:[a-z0-9_]{1,64}") || key.startsWith("b1.7.3:"))
            throw new IllegalArgumentException("invalid mod key: " + key);
    }
}
