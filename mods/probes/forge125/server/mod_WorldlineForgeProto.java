import forge.IConnectionHandler;
import forge.IPacketHandler;
import forge.MessageManager;
import forge.MinecraftForge;
import forge.NetworkMod;
import java.nio.charset.StandardCharsets;

/**
 * First-party Forge 1.2.5 server probe exercising 0xFA channels, clientSideRequired handshakes,
 * 0x84 TileEntityData, >127 Forge PacketEntitySpawn, and FML dimension-change announcements.
 */
public final class mod_WorldlineForgeProto extends NetworkMod
    implements IConnectionHandler, IPacketHandler {
  public static final String VERSION = "worldline-probe-forge-125-1.0.0";
  public static final String FORGE_CHANNEL = "WL:FORGE";
  public static final String FML_CHANNEL = "WL:FML";
  public static final int PROBE_BLOCK_ID = 210;
  public static final int PROBE_ENTITY_TYPE_ID = 200;

  public static WorldlineProbeForgeBlock probeBlock;
  private WorldlineProbeForgeEntity lastSpawned;

  @Override
  public String getVersion() {
    return VERSION;
  }

  @Override
  public boolean clientSideRequired() {
    return true;
  }

  @Override
  public void load() {
    probeBlock = new WorldlineProbeForgeBlock(PROBE_BLOCK_ID);
    ModLoader.registerBlock(probeBlock);
    ModLoader.registerTileEntity(WorldlineProbeForgeTileEntity.class, "WorldlineProbeForgeTE");
    ModLoader.registerEntityID(WorldlineProbeForgeEntity.class, "WorldlineProbeForgeWalker",
        PROBE_ENTITY_TYPE_ID);
    MinecraftForge.registerEntity(WorldlineProbeForgeEntity.class, this, PROBE_ENTITY_TYPE_ID,
        64, 5, true);
    MinecraftForge.registerConnectionHandler(this);
    ModLoader.registerPacketChannel(this, FML_CHANNEL);
    System.out.println("WORLDLINE_FORGE_PROTO_PROBE_LOADED version=" + VERSION
        + " blockId=" + PROBE_BLOCK_ID + " entityTypeId=" + PROBE_ENTITY_TYPE_ID);
  }

  @Override
  public void onConnect(qq net) {
  }

  @Override
  public void onLogin(qq net, pk login) {
    MessageManager.getInstance().registerChannel(net, this, FORGE_CHANNEL);
  }

  @Override
  public void onDisconnect(qq net, String reason, Object[] args) {
  }

  @Override
  public void onClientLogin(ih player) {
    if (player instanceof gi) {
      String msg = "LOGIN_READY:" + player.v + ":modId=" + MinecraftForge.getModID(this);
      sendCustom((gi) player, FORGE_CHANNEL, msg);
    }
  }

  @Override
  public void onClientDimensionChanged(ih player) {
    if (player instanceof gi) {
      String msg = "DIM_CHANGED:" + player.w + ":eid=" + player.bd;
      sendCustom((gi) player, FORGE_CHANNEL, msg);
      System.out.println("WORLDLINE_FORGE_DIM_CHANGED player=" + player.v + " dim=" + player.w);
    }
  }

  @Override
  public void onPacket250Received(ih player, gl pkt) {
    if (pkt == null || !(player instanceof gi) || !FML_CHANNEL.equals(pkt.a)) {
      return;
    }
    String msg = pkt.c == null ? "" : new String(pkt.c, StandardCharsets.UTF_8);
    if (msg.startsWith("ECHO:")) {
      String body = msg.substring("ECHO:".length());
      String reply = "FML_ECHO:" + body + ":player=" + player.v
          + ":active=" + ModLoader.isChannelActive(player, FML_CHANNEL);
      sendCustom((gi) player, FML_CHANNEL, reply);
    }
  }

  @Override
  public void onPacketData(qq net, String channel, byte[] data) {
    if (!FORGE_CHANNEL.equals(channel) || net == null) {
      return;
    }
    mm handler = (mm) net.getNetHandler();
    gi player = handler == null ? null : handler.getPlayerEntity();
    if (player == null) {
      return;
    }
    String msg = data == null ? "" : new String(data, StandardCharsets.UTF_8);
    if (msg.startsWith("PING:")) {
      String tag = msg.substring("PING:".length());
      String reply = "PONG:" + tag
          + ":forge=" + MessageManager.getInstance().isActiveChannel(net, FORGE_CHANNEL)
          + ":fml=" + ModLoader.isChannelActive(player, FML_CHANNEL);
      sendCustom(player, FORGE_CHANNEL, reply);
    } else if (msg.startsWith("CHECK_ACTIVE:")) {
      String target = msg.substring("CHECK_ACTIVE:".length());
      String reply = "ACTIVE:" + target
          + ":forge=" + MessageManager.getInstance().isActiveChannel(net, target)
          + ":fml=" + ModLoader.isChannelActive(player, target);
      sendCustom(player, FORGE_CHANNEL, reply);
    } else if (msg.startsWith("SPAWN_ENTITY:")) {
      boolean withThrower = msg.endsWith("thrower");
      WorldlineProbeForgeEntity ent = new WorldlineProbeForgeEntity(
          player.bi, player.bm + 2.0D, player.bn, player.bo, withThrower ? player : null,
          0.25D, 0.1D, -0.125D, 0x125F0125, "forge-spawn-probe");
      lastSpawned = ent;
      player.bi.b(ent);
      String reply = "ENTITY_SPAWNED:" + ent.bd + ":type=" + PROBE_ENTITY_TYPE_ID
          + ":modId=" + MinecraftForge.getModID(this);
      sendCustom(player, FORGE_CHANNEL, reply);
    } else if ("DESPAWN_LAST".equals(msg)) {
      if (lastSpawned != null) {
        int id = lastSpawned.bd;
        lastSpawned.X();
        lastSpawned = null;
        sendCustom(player, FORGE_CHANNEL, "ENTITY_DESPAWNED:" + id);
      }
    }
  }

  private static void sendCustom(gi player, String channel, String text) {
    byte[] payload = text.getBytes(StandardCharsets.UTF_8);
    gl pkt = new gl();
    pkt.a = channel;
    pkt.c = payload;
    pkt.b = payload.length;
    player.a.b(pkt);
  }
}
