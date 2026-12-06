import java.util.ArrayList;
import net.minecraft.server.MinecraftServer;

/** Official-JAR socketless network sinks (NetServerHandler ha, Packet gt, Listen cu). */
final class OfficialSavesNet extends ha {
  private OfficialSavesNet() {
    super(null, null, null);
  }

  static OfficialSavesNet create() {
    return SavesSeeds.allocate(OfficialSavesNet.class);
  }

  static cu createListenSink(MinecraftServer server) {
    cu listen = SavesSeeds.allocate(cu.class);
    listen.c = server;
    SavesSeeds.writeObject(listen, cu.class, "g", new ArrayList<Object>());
    SavesSeeds.writeObject(listen, cu.class, "h", new ArrayList<Object>());
    return listen;
  }

  @Override
  public void b(gt packet) {
  }

  @Override
  public int b() {
    return 0;
  }

  @Override
  public void a(double x, double y, double z, float yaw, float pitch) {
  }
}
