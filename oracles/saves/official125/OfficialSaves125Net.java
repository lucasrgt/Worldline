import java.util.ArrayList;
import java.util.HashMap;
import net.minecraft.server.MinecraftServer;

/** Official-JAR 1.2.5 socketless network sinks (NetServerHandler mm, Packet lx, Listen fk). */
final class OfficialSaves125Net extends mm {
  private OfficialSaves125Net() {
    super(null, null, null);
  }

  static OfficialSaves125Net create() {
    return SavesSeeds.allocate(OfficialSaves125Net.class);
  }

  static fk createListenSink(MinecraftServer server) {
    fk listen = SavesSeeds.allocate(fk.class);
    listen.c = server;
    SavesSeeds.writeObject(listen, fk.class, "g", new ArrayList<Object>());
    SavesSeeds.writeObject(listen, fk.class, "h", new ArrayList<Object>());
    SavesSeeds.writeObject(listen, fk.class, "i", new HashMap<Object, Object>());
    return listen;
  }

  @Override
  public void b(lx packet) {
  }

  @Override
  public int b() {
    return 0;
  }

  @Override
  public void a(double x, double y, double z, float yaw, float pitch) {
  }
}
