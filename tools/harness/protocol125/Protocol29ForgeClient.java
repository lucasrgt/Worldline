import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

/**
 * Protocol 29 Forge 3.3.8.152 / FML wire helpers and custom sub-packet codecs (Java 8 compatible).
 */
final class Protocol29ForgeClient {
  static final int FORGE_MAGIC_SERVER_MODE = 68066119;
  static final String FORGE_MOD_STR = "mod_MinecraftForge 3.3.8.152";
  static final String PROBE_MOD_STR = "mod_WorldlineForgeProto worldline-probe-forge-125-1.0.0";
  static final String CH_FORGE = "WL:FORGE";
  static final String CH_FML = "WL:FML";
  static final int PROBE_BLOCK_ID = 210;
  static final int PROBE_ENTITY_TYPE_ID = 200;

  private Protocol29ForgeClient() {
  }

  static final class ModListData {
    final int pktType;
    final Map<Integer, String> modIds;
    final List<String> mods;
    final boolean has4096;

    ModListData(int pktType, Map<Integer, String> modIds, List<String> mods, boolean has4096) {
      this.pktType = pktType;
      this.modIds = modIds;
      this.mods = mods;
      this.has4096 = has4096;
    }
  }

  static final class EntitySpawnData {
    final int modId;
    final int entityId;
    final int typeId;
    final int posX;
    final int posY;
    final int posZ;
    final int yaw;
    final int pitch;
    final int yawHead;
    final String metadata;
    final int throwerId;
    final int speedX;
    final int speedY;
    final int speedZ;
    final int probeTag;
    final String probeLabel;

    EntitySpawnData(int modId, int entityId, int typeId, int posX, int posY, int posZ, int yaw,
        int pitch, int yawHead, String metadata, int throwerId, int speedX, int speedY, int speedZ,
        int probeTag, String probeLabel) {
      this.modId = modId;
      this.entityId = entityId;
      this.typeId = typeId;
      this.posX = posX;
      this.posY = posY;
      this.posZ = posZ;
      this.yaw = yaw;
      this.pitch = pitch;
      this.yawHead = yawHead;
      this.metadata = metadata;
      this.throwerId = throwerId;
      this.speedX = speedX;
      this.speedY = speedY;
      this.speedZ = speedZ;
      this.probeTag = probeTag;
      this.probeLabel = probeLabel;
    }
  }

  static final class LoginInfo {
    final List<String> registers = new ArrayList<String>();
    final ModListData serverModList;
    final int probeModId;
    final String loginReadyMsg;

    LoginInfo(List<String> registers, ModListData serverModList, int probeModId,
        String loginReadyMsg) {
      this.registers.addAll(registers);
      this.serverModList = serverModList;
      this.probeModId = probeModId;
      this.loginReadyMsg = loginReadyMsg;
    }
  }

  static byte[] encodeModList(String[] mods, boolean has4096) throws IOException {
    ByteArrayOutputStream baos = new ByteArrayOutputStream(128);
    DataOutputStream dos = new DataOutputStream(baos);
    dos.writeByte(2);
    dos.writeInt(mods.length);
    for (String mod : mods) {
      dos.writeUTF(mod);
    }
    dos.writeBoolean(has4096);
    dos.flush();
    return baos.toByteArray();
  }

  static byte[] encodeRawModList(int declaredLen, boolean has4096) throws IOException {
    ByteArrayOutputStream baos = new ByteArrayOutputStream(16);
    DataOutputStream dos = new DataOutputStream(baos);
    dos.writeByte(2);
    dos.writeInt(declaredLen);
    dos.writeBoolean(has4096);
    dos.flush();
    return baos.toByteArray();
  }

  static ModListData decodeServerModList(byte[] bytes) throws IOException {
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    int type = in.readUnsignedByte();
    Protocol29Scenario.require(type == 2, "expected Forge type 2 PacketModList, got " + type);
    int count = in.readInt();
    Map<Integer, String> ids = new TreeMap<Integer, String>();
    for (int i = 0; i < count; i++) {
      int id = in.readInt();
      String name = in.readUTF();
      ids.put(Integer.valueOf(id), name);
    }
    boolean has4096 = in.readBoolean();
    return new ModListData(type, ids, new ArrayList<String>(ids.values()), has4096);
  }

  static ModListData decodeMissingMods(byte[] bytes) throws IOException {
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    int type = in.readUnsignedByte();
    Protocol29Scenario.require(type == 3, "expected Forge type 3 PacketMissingMods, got " + type);
    int count = in.readInt();
    List<String> mods = new ArrayList<String>(count);
    for (int i = 0; i < count; i++) {
      mods.add(in.readUTF());
    }
    boolean has4096 = in.readBoolean();
    return new ModListData(type, new TreeMap<Integer, String>(), mods, has4096);
  }

  static EntitySpawnData decodeEntitySpawn(byte[] bytes) throws IOException {
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes));
    int type = in.readUnsignedByte();
    Protocol29Scenario.require(type == 1, "expected Forge type 1 PacketEntitySpawn, got " + type);
    int modId = in.readInt();
    int entityId = in.readInt();
    int typeId = in.readUnsignedByte();
    int posX = in.readInt();
    int posY = in.readInt();
    int posZ = in.readInt();
    int yaw = in.readByte();
    int pitch = in.readByte();
    int yawHead = in.readByte();
    String metadata = Protocol29Codec.readDataWatcher(in);
    int throwerId = in.readInt();
    int vx = 0;
    int vy = 0;
    int vz = 0;
    if (throwerId != 0) {
      vx = in.readShort();
      vy = in.readShort();
      vz = in.readShort();
    }
    int probeTag = in.readInt();
    String probeLabel = in.readUTF();
    return new EntitySpawnData(modId, entityId, typeId, posX, posY, posZ, yaw, pitch, yawHead,
        metadata, throwerId, vx, vy, vz, probeTag, probeLabel);
  }

  static ModListData awaitHandshakeModList(Protocol29Client cli, List<String> registersOut)
      throws IOException {
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
    ModListData modList = null;
    boolean sawFmlRegister = false;
    while (modList == null || !sawFmlRegister) {
      long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      Protocol29Scenario.require(remMs > 0L, "timed out waiting for Forge PacketModList/REGISTER");
      try {
        Protocol29Packet pkt = cli.readNext((int) Math.min(remMs, 200L));
        Protocol29Scenario.require(pkt != null, "unexpected EOF during Forge handshake");
        if (pkt.id == 0xFF) {
          throw new IOException("kicked during Forge handshake: " + pkt.strAt(0));
        }
        if (pkt.id == 0xFA && "REGISTER".equals(pkt.strAt(0))) {
          String payload = new String(pkt.bytes, StandardCharsets.UTF_8);
          registersOut.add(payload);
          if (payload.contains(CH_FML)) {
            sawFmlRegister = true;
          }
        } else if (pkt.id == 0xFA && "Forge".equals(pkt.strAt(0)) && pkt.bytes.length > 0
            && (pkt.bytes[0] & 0xFF) == 2) {
          modList = decodeServerModList(pkt.bytes);
        }
      } catch (SocketTimeoutException ignored) {
      }
    }
    return modList;
  }

  static LoginInfo forgeLoginAndSync(Protocol29Client cli, String user, int port, String[] mods)
      throws IOException {
    Protocol29WireWrite.sendHandshake(cli.out(), user + ";127.0.0.1:" + port);
    Protocol29Packet hs = cli.readUntil(p -> p.id == 0x02 || p.id == 0xFF, 5000, "Handshake");
    Protocol29Scenario.require(hs.id == 0x02, "handshake kick: " + hs.strAt(0));
    Protocol29WireWrite.sendLogin(cli.out(), 29, user, "", FORGE_MAGIC_SERVER_MODE, 0, 0, 0, 0);

    List<String> regs = new ArrayList<String>();
    ModListData serverList = awaitHandshakeModList(cli, regs);
    int probeModId = -1;
    for (Map.Entry<Integer, String> entry : serverList.modIds.entrySet()) {
      if (PROBE_MOD_STR.equals(entry.getValue())) {
        probeModId = entry.getKey().intValue();
      }
    }
    Protocol29Scenario.require(probeModId >= 0, "missing probe mod in server PacketModList");
    byte[] reply = encodeModList(mods, true);
    Protocol29WireWrite.sendCustomPayload(cli.out(), "Forge", reply.length, reply);

    Protocol29Packet login = cli.readUntil(p -> p.id == 0x01 || p.id == 0xFF, 5000, "Forge 0x01");
    Protocol29Scenario.require(login.id == 0x01, "login kick: " + login.strAt(0));
    boolean gotSpawn = false;
    boolean gotTime = false;
    boolean gotPos = false;
    boolean gotItems = false;
    String readyMsg = null;
    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
    while (!(gotSpawn && gotTime && gotPos && gotItems && readyMsg != null)) {
      long remMs = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
      Protocol29Scenario.require(remMs > 0L, "incomplete Forge post-login sync");
      try {
        Protocol29Packet p = cli.readNext((int) Math.min(remMs, 200L));
        Protocol29Scenario.require(p != null, "EOF during Forge post-login sync");
        if (p.id == 0x06) {
          gotSpawn = true;
        } else if (p.id == 0x04) {
          gotTime = true;
        } else if (p.id == 0x0D) {
          gotPos = true;
        } else if (p.id == 0x68) {
          gotItems = true;
        } else if (p.id == 0xFA && CH_FORGE.equals(p.strAt(0))) {
          String txt = new String(p.bytes, StandardCharsets.UTF_8);
          if (txt.startsWith("LOGIN_READY:")) {
            readyMsg = txt;
          }
        } else if (p.id == 0xFF) {
          throw new IOException("kicked during Forge post-login sync: " + p.strAt(0));
        }
      } catch (SocketTimeoutException ignored) {
      }
    }
    cli.echoPosition(true);
    cli.posAcked = true;
    cli.readUntil(p -> p.id == 0x33, 5000, "initial Anvil MapChunk 0x33");
    return new LoginInfo(regs, serverList, probeModId, readyMsg);
  }

  static void sendUtf8(Protocol29Client cli, String channel, String text) throws IOException {
    byte[] raw = text.getBytes(StandardCharsets.UTF_8);
    Protocol29WireWrite.sendCustomPayload(cli.out(), channel, raw.length, raw);
  }

  static Protocol29Packet awaitChannelPrefix(Protocol29Client cli, int fromIdx, String channel,
      String prefix, int timeoutMs) throws IOException {
    return Protocol29Helpers.findOrReadSince(cli, fromIdx,
        p -> p.id == 0xFA && channel.equals(p.strAt(0))
            && new String(p.bytes, StandardCharsets.UTF_8).startsWith(prefix),
        timeoutMs, channel + ":" + prefix);
  }
}
