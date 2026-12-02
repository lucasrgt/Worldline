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
    if (arguments.length == 2 && "--step-port".equals(arguments[0])) {
      if (Boolean.getBoolean("wire.mappedServer"))
        WireTickServer.run("net.minecraft.src.StatList", "startServer", "doTick", "stopServer",
            Integer.parseInt(arguments[1]));
      else
        WireTickServer.run("gg", "c", "h", "g", Integer.parseInt(arguments[1]));
      return;
    }
    MinecraftServer.main(new String[] {"nogui"});
  }
}
