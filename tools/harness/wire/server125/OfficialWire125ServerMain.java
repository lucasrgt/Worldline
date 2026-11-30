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
    MinecraftServer.main(new String[] {"nogui"});
  }
}
