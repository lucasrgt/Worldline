import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Atlas bytecode mutation sites for server-sim, lighting, client-sim and wire (b1.7.3 & 1.2.5). */
final class AtlasCatalogA {
  private static final String MC = AtlasOps.MC;
  private static final String WRITE = "(Ljava/io/DataOutputStream;)V";
  private static final String D_OUT = "(Ljava/io/DataOutput;)V";
  private static final String CLIENT = "net/minecraft/client/Minecraft";

  static void register(Map<String, List<AtlasOps.Site>> map) {
    // Domain 1: b1.7.3 server-simulation (4 new + 6 legacy = 10)
    add(map, "srv-b173-swap-motion", s(MC + "Entity", "moveEntity", "(DDD)V", "swap-dbl", "motionX", "motionZ", 0));
    add(map, "srv-b173-drop-block-meta", s(MC + "Packet53BlockChange", "writePacketData", WRITE,
        "get-int-nz", "metadata", "", 2));
    add(map, "srv-b173-nbt-key-order", s(MC + "NBTTagCompound", "writeTagContents", D_OUT, "nbt-keys", "", "", 0));
    add(map, "srv-b173-furnace-tick", s(MC + "TileEntityFurnace", "updateEntity", "()V",
        "put-int", "furnaceBurnTime", "", 0));
    add(map, "srv-b173-mob-rot", s(MC + "Packet24MobSpawn", "writePacketData", WRITE, "get-int", "yaw", "", 0));

    // Domain 2: 1.2.5 server-simulation (8)
    add(map, "srv125-extra-rng", s(MC + "World", "tickBlocksAndAmbiance", "()V", "extra-rng", "", "", 0));
    add(map, "srv125-scheduled-delay", s(MC + "World", "scheduleBlockUpdate", "(IIIII)V",
        "delay-tick-125", "", "", 0));
    add(map, "srv125-scheduled-order", s(MC + "World", "tickUpdates", "(Z)Z", "next-tick-125", "", "", 0));
    add(map, "srv125-entity-id", s(MC + "Entity", "<init>", "(L" + MC + "World;)V", "entity-id", "", "", 0));
    add(map, "srv125-light-order", s(MC + "World", "updateAllLightTypes", "(III)V", "light-reverse-125", "", "", 0));
    add(map, "srv125-swap-motion", s(MC + "Entity", "moveEntity", "(DDD)V", "swap-dbl", "motionX", "motionZ", 0));
    add(map, "srv125-drop-block-meta", s(MC + "Packet53BlockChange", "writePacketData", WRITE,
        "get-int-nz", "metadata", "", 2));
    add(map, "srv125-nbt-key-order", s(MC + "NBTTagCompound", "write", D_OUT, "nbt-keys", "", "", 0));

    // Domain 3: b1.7.3 lighting (7 new + light-order = 8)
    addLightTick(map, "light-delay-tick", s(MC + "World", "func_6156_d", "()Z", "light-delay", "", "", 0));
    add(map, "light-swap-bounds", s(MC + "MetadataChunkBlock", "func_4107_a", "(L" + MC + "World;)V",
        "swap-int", "field_956_b", "field_962_c", 0));
    addLightTick(map, "light-block-emit", s(MC + "MetadataChunkBlock", "func_4107_a", "(L" + MC + "World;)V",
        "light-prop", "", "", 0));
    addLightTick(map, "light-attenuation", s(MC + "MetadataChunkBlock", "func_4107_a", "(L" + MC + "World;)V",
        "light-prop", "", "", 0));
    add(map, "light-extra-rng", s(MC + "World", "updateWeather", "()V", "extra-rng", "", "", 0));
    addLightTick(map, "light-sky-shadow", s(MC + "MetadataChunkBlock", "func_4107_a", "(L" + MC + "World;)V",
        "light-prop", "", "", 0));
    addLightTick(map, "light-block-decay", s(MC + "World", "scheduleLightingUpdate",
        "(L" + MC + "EnumSkyBlock;IIIIII)V", "light-skip-decay", "", "", 0));

    // Domain 4: b1.7.3 client-simulation (3 new + 6 legacy = 9)
    add(map, "cli-b173-extra-rng", s(MC + "World", "updateWeather", "()V", "extra-rng", "", "", 0));
    add(map, "cli-b173-swap-motion", s(MC + "Entity", "moveEntity", "(DDD)V", "swap-dbl", "motionX", "motionZ", 0));
    add(map, "cli-b173-light-order", s(MC + "World", "updatingLighting", "()Z", "light-list", "", "", 0));
    add(map, "cli-b173-last-played", s(MC + "NBTTagCompound", "setLong", "(Ljava/lang/String;J)V",
        "nbt-long", "LastPlayed", "", 0));
    add(map, "cli-b173-star-fma", s(MC + "RenderGlobal", "renderStars", "()V", "lz-fma", "", "", -1));

    // Domain 5: 1.2.5 client-simulation (9)
    add(map, "cli125-late-sound", s(MC + "World", "playSoundAtEntity",
        "(L" + MC + "Entity;Ljava/lang/String;FF)V", "queue-sound", "", "", 0));
    add(map, "cli125-late-sound", s(CLIENT, "runTick", "()V", "flush-sound", "", "", 0));
    add(map, "cli125-extra-rng", s(MC + "World", "tickBlocksAndAmbiance", "()V", "extra-rng", "", "", 0));
    add(map, "cli125-swing", s(MC + "EntityPlayer", "swingItem", "()V", "put-int", "swingProgressInt", "", 0));
    add(map, "cli125-wheel", s(MC + "InventoryPlayer", "changeCurrentItem", "(I)V", "arg-int", "", "3", 1));
    add(map, "cli125-jump", s(MC + "EntityLiving", "jump", "()V", "put-dbl", "motionY", "", 0));
    add(map, "cli125-pitch", s(MC + "World", "playSoundAtEntity",
        "(L" + MC + "Entity;Ljava/lang/String;FF)V", "arg-flt", "", "2", 4));
    add(map, "cli125-swap-motion", s(MC + "Entity", "moveEntity", "(DDD)V", "swap-dbl", "motionX", "motionZ", 0));
    add(map, "cli125-food-exhaust", s(MC + "FoodStats", "addExhaustion", "(F)V", "arg-flt", "", "3", 1));
    add(map, "cli125-light-order", s(MC + "World", "updateAllLightTypes", "(III)V", "light-reverse-125", "", "", 0));

    // Domain 6: b1.7.3 wire (4 new + 6 legacy = 10)
    add(map, "wire-b173-drop-block-type", s(MC + "Packet53BlockChange", "writePacketData", WRITE,
        "get-int-nz", "type", "", 2));
    add(map, "wire-b173-swap-spawn-xy", s(MC + "Packet6SpawnPosition", "writePacketData", WRITE,
        "swap-int", "xPosition", "yPosition", 0));
    add(map, "wire-b173-extra-rng", s(MC + "World", "updateWeather", "()V", "extra-rng", "", "", 0));
    add(map, "wire-b173-mob-rot", s(MC + "Packet24MobSpawn", "writePacketData", WRITE, "get-int", "yaw", "", 0));

    // Domain 7: 1.2.5 wire (9)
    add(map, "wire125-writer-order", s(MC + "NetworkManager", "addToSendQueue", "(L" + MC + "Packet;)V",
        "enqueue-swap", "", "", 0));
    add(map, "wire125-time", s(MC + "Packet4UpdateTime", "writePacketData", WRITE, "get-long", "time", "", 0));
    add(map, "wire125-spawn-y", s(MC + "Packet6SpawnPosition", "writePacketData", WRITE,
        "get-int", "yPosition", "", 1));
    add(map, "wire125-health", s(MC + "Packet8UpdateHealth", "writePacketData", WRITE, "get-int", "healthMP", "", 1));
    add(map, "wire125-prechunk-z", s(MC + "Packet50PreChunk", "writePacketData", WRITE,
        "get-int", "yPosition", "", 0));
    add(map, "wire125-drop-block-type", s(MC + "Packet53BlockChange", "writePacketData", WRITE,
        "get-int-nz", "type", "", 2));
    add(map, "wire125-swap-spawn-xy", s(MC + "Packet6SpawnPosition", "writePacketData", WRITE,
        "swap-int", "xPosition", "yPosition", 0));
    add(map, "wire125-extra-rng", s(MC + "World", "tickBlocksAndAmbiance", "()V", "extra-rng", "", "", 0));
    add(map, "wire125-player-ping", s(MC + "Packet201PlayerInfo", "writePacketData", WRITE,
        "get-int", "ping", "", 0));
  }

  private static void addLightTick(Map<String, List<AtlasOps.Site>> map, String key, AtlasOps.Site target) {
    add(map, key, s(MC + "World", "tick", "()V", "tick-begin", "", "", 0));
    add(map, key, s(MC + "World", "updateEntities", "()V", "tick-end", "", "", 0));
    add(map, key, target);
  }

  static void add(Map<String, List<AtlasOps.Site>> map, String key, AtlasOps.Site site) {
    List<AtlasOps.Site> list = map.get(key);
    if (list == null) {
      list = new ArrayList<AtlasOps.Site>();
      map.put(key, list);
    }
    list.add(site);
  }

  static AtlasOps.Site s(String o, String m, String d, String k, String mem, String aux, int p) {
    return new AtlasOps.Site(o, m, d, k, mem, aux, p);
  }

  private AtlasCatalogA() {}
}
