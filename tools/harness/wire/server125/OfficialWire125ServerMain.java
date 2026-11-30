import java.lang.reflect.Field;
import java.util.LinkedHashSet;
import java.util.TreeSet;
import net.minecraft.server.MinecraftServer;

/**
 * Entry point for the untouched official Minecraft 1.2.5 dedicated server JAR running inside
 * {@code WireLauncher} with deterministic seeded {@code java.util.Random} and {@code Math.random}.
 */
public final class OfficialWire125ServerMain {
  private OfficialWire125ServerMain() {
  }

  public static void main(String[] arguments) throws Exception {
    WireRandom.seedMathRandom();
    if (arguments.length == 2 && "--step-port".equals(arguments[0])) {
      WireTickServer.run("ky", "s", "w", "v", Integer.parseInt(arguments[1]),
          OfficialWire125ServerMain::afterInit, OfficialWire125ServerMain::drainFileIo);
      return;
    }
    MinecraftServer.main(new String[] {"nogui"});
  }

  private static void afterInit(Object serverObj) {
    MinecraftServer server = (MinecraftServer) serverObj;
    try {
      Field hField = ge.class.getDeclaredField("H");
      Field iField = ge.class.getDeclaredField("I");
      hField.setAccessible(true);
      iField.setAccessible(true);
      for (gp world : server.e) {
        if (world != null) {
          iField.set(world, new LinkedHashSet<>((TreeSet<?>) hField.get(world)));
        }
      }
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("failed to replace 1.2.5 World.scheduledTickSet", error);
    }
    drainFileIo();
  }

  private static void drainFileIo() {
    dk.a.a();
  }
}
