package worldline.atlas;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Sorts cases and game classes into Atlas subsystems. A case takes the subsystems of its evidence domain
 * and those its name mentions, never its description, which may name what a case leaves out. A class takes
 * the one its name starts with.
 */
final class AtlasTopics {
    private static final Map<String, String> DOMAINS = new LinkedHashMap<String, String>();
    private static final Map<String, String> WORDS = new LinkedHashMap<String, String>();
    private static final Map<String, String> CLASSES = new LinkedHashMap<String, String>();

    static {
        put(DOMAINS, "dedicated-server", "server-simulation");
        put(DOMAINS, "tick-lifecycle", "client-simulation");
        put(DOMAINS, "resources", "client-seams");
        put(DOMAINS, "lighting", "lighting");
        put(DOMAINS, "protocol", "protocol", "wire");
        put(DOMAINS, "worldgen", "worldgen");
        put(DOMAINS, "saves", "saves");
        put(DOMAINS, "profiling", "realtime");
        put(DOMAINS, "rendering", "rendering");
        put(WORDS, "redstone", "redstone", "piston", "repeater", "lever", "button", "wire", "plate");
        put(WORDS, "mob-ai", "mob", "wolf", "creeper", "zombie", "skeleton", "spider", "ghast", "slime",
                "golem", "villager", "enderman", "blaze", "monster", "animal");
        put(WORDS, "entities", "entity", "minecart", "cart", "boat", "arrow", "vehicle", "projectile",
                "painting", "fishing", "tnt", "explosion");
        put(WORDS, "tile-entities", "furnace", "chest", "sign", "spawner", "jukebox", "dispenser");
        put(WORDS, "fluids", "fluid", "water", "lava");
        put(WORDS, "crafting", "craft", "crafting", "recipe", "brewing", "enchanting");
        put(WORDS, "inventory", "inventory", "container", "item", "slot");
        put(WORDS, "gui", "gui", "screen", "menu", "hud", "chat");
        put(WORDS, "weather", "weather", "rain", "thunder", "lightning", "snow");
        put(WORDS, "dimensions", "nether", "portal", "dimension", "teleporter", "end");
        put(WORDS, "chunks", "chunk", "region");
        put(WORDS, "saves", "save", "reload", "nbt");
        put(WORDS, "lighting", "light", "glowstone", "skylight");
        put(WORDS, "player", "player", "sleep", "bed", "combat", "mining", "pvp");
        put(WORDS, "resources", "sound", "music", "texture", "font");
        put(WORDS, "animation", "anim", "animation", "particle");
        put(WORDS, "worldgen", "village", "dungeon", "tree", "bigtree", "stronghold", "mineshaft",
                "biome", "terrain");
        put(WORDS, "block-ticks", "fire", "crop", "leaves", "sapling", "grass", "mushroom", "farmland");
        put(CLASSES, "tile-entities", "TileEntity");
        put(CLASSES, "rendering", "Render", "Model", "Tessellator", "Frustum", "OpenGl", "GL", "Texture",
                "Clipping");
        put(CLASSES, "gui", "Gui", "FontRenderer", "ScaledResolution", "KeyBinding", "GameSettings");
        put(CLASSES, "protocol", "Packet", "Net", "ThreadLogin", "ThreadConnect", "TcpReader", "TcpWriter");
        put(CLASSES, "crafting", "Recipe", "Crafting", "Shape", "FurnaceRecipes", "Enchantment", "Potion");
        put(CLASSES, "inventory", "Inventory", "Container", "Slot", "Item", "IInventory");
        put(CLASSES, "worldgen", "WorldGen", "MapGen", "Biome", "GenLayer", "NoiseGenerator", "Structure",
                "Component", "ChunkProvider", "Village");
        put(CLASSES, "chunks", "Chunk", "ExtendedBlockStorage", "NibbleArray");
        put(CLASSES, "saves", "NBT", "Save", "Region", "Mc", "Anvil", "MapData", "MapStorage");
        put(CLASSES, "mob-ai", "EntityAI", "Path", "SpawnerAnimals");
        put(CLASSES, "player", "EntityPlayer", "PlayerController", "FoodStats", "MovementInput");
        put(CLASSES, "entities", "Entity", "DataWatcher", "Explosion");
        put(CLASSES, "redstone", "BlockRedstone", "BlockPiston", "BlockButton", "BlockLever");
        put(CLASSES, "fluids", "BlockFluid", "BlockFlowing", "BlockStationary");
        put(CLASSES, "block-ticks", "Block", "NextTickListEntry");
        put(CLASSES, "dimensions", "WorldProvider", "Teleporter");
        put(CLASSES, "tick-lifecycle", "World", "MathHelper", "AxisAlignedBB", "Vec3D");
        put(CLASSES, "dedicated-server", "Server", "MinecraftServer", "ConsoleCommand");
        put(CLASSES, "resources", "Sound", "Codec", "com/jcraft", "paulscode", "J_");
    }

    private AtlasTopics() {}

    static Set<String> ofCase(String domain, String name) {
        Set<String> found = new LinkedHashSet<String>();
        String own = DOMAINS.get(domain);
        if (own == null) throw new IllegalArgumentException("evidence domain without a subsystem " + domain);
        found.add(own);
        for (String word : name.toLowerCase(Locale.US).split("[^a-z]+")) {
            String topic = WORDS.get(word);
            if (topic == null && word.endsWith("s")) topic = WORDS.get(word.substring(0, word.length() - 1));
            if (topic != null) found.add(topic);
        }
        return found;
    }

    /** The subsystem of the longest known prefix; {@code lifecycle} when no prefix fits. */
    static String ofClass(String name) {
        String best = "";
        for (String prefix : CLASSES.keySet()) {
            if (name.startsWith(prefix) && prefix.length() > best.length()) best = prefix;
        }
        return best.isEmpty() ? "lifecycle" : CLASSES.get(best);
    }

    static List<String> refs(Iterable<String> subsystems) {
        List<String> refs = new ArrayList<String>();
        for (String subsystem : subsystems) refs.add("atlas.subsystem." + subsystem);
        return refs;
    }

    private static void put(Map<String, String> target, String subsystem, String... keys) {
        if (!AtlasSubsystems.known(subsystem)) throw new IllegalStateException("unknown subsystem " + subsystem);
        for (String key : keys) {
            if (target.put(key, subsystem) != null) throw new IllegalStateException("repeated topic " + key);
        }
    }
}
