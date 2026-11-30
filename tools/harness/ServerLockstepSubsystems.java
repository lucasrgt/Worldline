import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Maps official server bytecode names through RetroMCP Tiny v2 mappings and assigns each mapped
 * class to its lockstep coverage subsystem (identical exclusion rules for Beta 1.7.3 and 1.2.5).
 */
final class ServerLockstepSubsystems {
  static final List<String> SIMULATION = List.of("world", "block", "entity", "chunk", "spawner");
  private static final Pattern DESCRIPTOR_CLASS = Pattern.compile("L([^;]+);");

  private ServerLockstepSubsystems() {
  }

  /**
   * Subsystem of a mapped server class. "excluded" is network I/O, protocol packets, console,
   * GUI, RCon, threads, startup, telemetry, profiler and save-file formats.
   */
  static String subsystem(String name) {
    if (List.of("ChunkProvider", "ChunkProviderSky", "WorldProviderSky").contains(name))
      return "excluded";
    if (name.startsWith("Packet") || name.startsWith("Network") || name.startsWith("Thread")
        || name.startsWith("Gui") || name.startsWith("ServerGui") || name.startsWith("Console")
        || name.startsWith("NBT") || name.startsWith("Region") || name.startsWith("Save")
        || name.startsWith("Anvil") || name.startsWith("RCon") || name.startsWith("PlayerUsageSnooper")
        || name.startsWith("Profiler")
        || List.of("NetHandler", "NetLoginHandler", "NetworkManager", "MinecraftServer", "ServerGUI",
            "ServerCommand", "ICommandListener", "PropertyManager", "ConvertProgressUpdater",
            "PlayerListBox", "ServerWindowAdapter", "IUpdatePlayerListBox", "CompressedStreamTools",
            "ChunkLoader", "McRegionChunkLoader", "PlayerNBTManager", "IPlayerFileData", "ISaveHandler",
            "ISaveFormat", "IChunkLoader", "ChunkFile", "ChunkFilePattern", "ChunkFolderPattern",
            "ChunkFileComparator", "MapStorage", "WorldSavedData", "ChatAllowedCharacters",
            "StatCollector", "StringTranslate", "StatList", "StatBase", "StatBasic", "StatCrafting",
            "StatBlock", "StatItem", "Achievement", "AchievementList", "IStatType", "StatTypeSimple",
            "StatTypeTime", "StatTypeDistance", "IThreadedFileIO", "IServer", "PostHttp",
            "IProgressUpdate").contains(name)
        || name.startsWith("MinecraftServer") || name.startsWith("ServerConfigurationManager$")
        || name.startsWith("Stat") || name.startsWith("Achievement"))
      return "excluded";
    if (name.startsWith("SpawnerAnimals") || name.equals("SpawnListEntry"))
      return "spawner";
    if (name.startsWith("ChunkProvider") || name.equals("Chunk") || name.equals("EmptyChunk")
        || name.equals("NibbleArray") || name.equals("IChunkProvider") || name.startsWith("MapGen")
        || name.startsWith("WorldGen") || name.startsWith("Noise") || name.startsWith("BiomeGen")
        || name.startsWith("WorldChunkManager") || name.equals("ChunkCoordIntPair")
        || name.equals("ChunkPosition") || name.equals("ExtendedBlockStorage")
        || name.startsWith("BiomeCache") || name.startsWith("BiomeDecorator")
        || name.equals("BiomeEndDecorator") || name.startsWith("GenLayer") || name.equals("IntCache")
        || name.startsWith("Structure") || name.startsWith("Component"))
      return "chunk";
    if (name.startsWith("Entity") && !name.startsWith("EntityTracker") || name.startsWith("Path")
        || name.equals("Pathfinder") || name.equals("MCHash") || name.equals("MCHashEntry"))
      return "entity";
    if (name.startsWith("Block") || name.equals("Material") || name.startsWith("Material")
        || name.equals("StepSound") || name.startsWith("StepSound") || name.equals("RedstoneUpdateInfo"))
      return "block";
    if (name.startsWith("World") || name.equals("NextTickListEntry") || name.equals("Explosion")
        || name.equals("MetadataChunkBlock") || name.equals("ChunkCache") || name.equals("Teleporter")
        || name.startsWith("EnumSkyBlock") || name.equals("IBlockAccess") || name.equals("IWorldAccess")
        || name.startsWith("Village"))
      return "world";
    if (name.startsWith("Item") || name.startsWith("Container") || name.startsWith("Slot")
        || name.startsWith("Inventory") || name.startsWith("Crafting") || name.startsWith("Recipe")
        || name.endsWith("Recipes") || name.startsWith("ShapedRecipes")
        || name.startsWith("ShapelessRecipes") || name.startsWith("TileEntity")
        || name.equals("IInventory") || name.equals("IRecipe") || name.startsWith("MapData")
        || name.startsWith("MapInfo") || name.startsWith("MapCoord"))
      return "items";
    if (name.startsWith("EntityTracker") || name.startsWith("PlayerManager")
        || name.startsWith("PlayerInstance") || name.startsWith("ServerConfigurationManager")
        || name.startsWith("NetServerHandler") || name.equals("ItemInWorldManager")
        || name.equals("WorldManager"))
      return "server";
    return "other";
  }

  /**
   * Official {@code owner.name(desc)} to mapped {class, method}, and official class to mapped
   * {class}, from RetroMCP tiny v2 (namespaces named, client, server).
   */
  static Map<String, String[]> mappings(Path tiny) throws IOException {
    Map<String, String> classes = new HashMap<>();
    List<String[]> methods = new ArrayList<>();
    String current = null;
    for (String line : Files.readAllLines(tiny, StandardCharsets.UTF_8)) {
      String[] column = line.split("\t", -1);
      if (column[0].equals("c") && column.length > 3) {
        current = column[1];
        if (!column[3].isEmpty())
          classes.put(current, column[3]);
      } else if (current != null && column.length > 5 && column[1].equals("m") && !column[5].isEmpty()) {
        methods.add(new String[] {current, column[2], column[3], column[5]});
      }
    }
    Map<String, String[]> result = new HashMap<>();
    classes.forEach((named, official) ->
        result.put(official, new String[] {named.substring(named.lastIndexOf('/') + 1)}));
    for (String[] method : methods) {
      String owner = classes.get(method[0]);
      if (owner == null)
        continue;
      Matcher matcher = DESCRIPTOR_CLASS.matcher(method[1]);
      StringBuilder descriptor = new StringBuilder();
      while (matcher.find())
        matcher.appendReplacement(descriptor,
            Matcher.quoteReplacement("L" + classes.getOrDefault(matcher.group(1), matcher.group(1)) + ";"));
      matcher.appendTail(descriptor);
      String simple = method[0].substring(method[0].lastIndexOf('/') + 1);
      result.put(owner + "." + method[3] + descriptor, new String[] {simple, method[2]});
    }
    return result;
  }

  static String simpleName(String raw, Map<String, String[]> names) {
    String[] mapped = names.get(raw);
    if (mapped != null)
      return mapped[0];
    int slash = raw.lastIndexOf('/');
    return slash >= 0 ? raw.substring(slash + 1) : raw;
  }
}
