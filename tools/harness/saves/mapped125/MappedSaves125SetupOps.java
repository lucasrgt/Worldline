import java.io.File;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.ConsoleCommandHandler;
import net.minecraft.src.EntityTracker;
import net.minecraft.src.PropertyManager;
import net.minecraft.src.ServerConfigurationManager;
import net.minecraft.src.StatList;
import net.minecraft.src.WorldManager;
import net.minecraft.src.WorldServer;
import net.minecraft.src.WorldServerMulti;
import net.minecraft.src.WorldSettings;
import net.minecraft.src.WorldType;

/** Initialization and deterministic Random role mapping for the mapped 1.2.5 save twin. */
final class MappedSaves125SetupOps {
  private MappedSaves125SetupOps() {
  }

  static WorldServer[] createWorlds(MinecraftServer server, File runDirectory, long worldSeed) {
    StatList.func_27092_a();
    SavesSeeds.writeObject(server, MinecraftServer.class, "commandHandler",
        new ConsoleCommandHandler(server));
    PropertyManager props = new PropertyManager(new File(runDirectory, "server.properties"));
    server.propertyManagerObj = props;
    SavesSeeds.writeObject(server, MinecraftServer.class, "hostname",
        props.getStringProperty("server-ip", ""));
    server.onlineMode = props.getBooleanProperty("online-mode", true);
    server.spawnPeacefulMobs = props.getBooleanProperty("spawn-animals", true);
    server.field_44002_p = props.getBooleanProperty("spawn-npcs", true);
    server.pvpOn = props.getBooleanProperty("pvp", true);
    server.allowFlight = props.getBooleanProperty("allow-flight", false);
    server.motd = props.getStringProperty("motd", "A Minecraft Server");
    SavesSeeds.writeObject(server, MinecraftServer.class, "serverPort",
        props.getIntProperty("server-port", 25565));
    server.buildLimit = 256;
    server.networkServer = MappedSaves125Net.createListenSink(server);
    server.configManager = new ServerConfigurationManager(server);
    server.entityTracker[0] = new EntityTracker(server, 0);
    server.entityTracker[1] = new EntityTracker(server, -1);
    server.entityTracker[2] = new EntityTracker(server, 1);
    server.worldMngr = new WorldServer[3];
    server.field_40028_g = new long[3][100];
    WorldSettings settings = new WorldSettings(worldSeed, 0, true, false, WorldType.DEFAULT);
    AnvilSaveHandler saveHandler = new AnvilSaveHandler(runDirectory, "world", true);
    WorldServer ow = new WorldServer(server, saveHandler, "world", 0, settings);
    initDim(server, 0, ow);
    WorldServer nether = new WorldServerMulti(server, saveHandler, "world", -1, settings, ow);
    initDim(server, 1, nether);
    WorldServer end = new WorldServerMulti(server, saveHandler, "world", 1, settings, ow);
    initDim(server, 2, end);
    return server.worldMngr;
  }

  private static void initDim(MinecraftServer server, int index, WorldServer world) {
    server.worldMngr[index] = world;
    world.addWorldAccess(new WorldManager(server, world));
    world.difficultySetting = server.propertyManagerObj.getIntProperty("difficulty", 1);
    world.setAllowedSpawnTypes(server.propertyManagerObj.getBooleanProperty("spawn-monsters", true),
        server.spawnPeacefulMobs);
    world.getWorldInfo().setGameType(0);
    server.configManager.setPlayerManager(server.worldMngr);
  }

  static Map<String, String> randomRoles() {
    Map<String, String> roles = new HashMap<String, String>();
    roles.put("net/minecraft/src/World", "world");
    roles.put("net/minecraft/src/Entity", "entity");
    roles.put("net/minecraft/src/BlockChest", "block");
    roles.put("net/minecraft/src/BlockFurnace", "block");
    roles.put("net/minecraft/src/BlockDispenser", "block");
    roles.put("net/minecraft/src/BlockBrewingStand", "block");
    roles.put("net/minecraft/src/Item", "item");
    roles.put("net/minecraft/src/TileEntityDispenser", "tile");
    roles.put("net/minecraft/src/TileEntityEnchantmentTable", "tile");
    roles.put("net/minecraft/src/Explosion", "explosion");
    return roles;
  }
}
