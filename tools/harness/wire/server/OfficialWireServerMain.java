import net.minecraft.server.MinecraftServer;

/**
 * Entry point for the untouched official Beta 1.7.3 dedicated server JAR running inside
 * {@code WireLauncher} with deterministic seeded {@code java.util.Random} and {@code Math.random}.
 */
public final class OfficialWireServerMain {
  private OfficialWireServerMain() {
  }

  public static void main(String[] arguments) throws Exception {
    WireRandom.seedMathRandom();
    MinecraftServer.main(new String[] {"nogui"});
  }
}
