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

  /**
   * Drains the chunk-save thread after init, as after every tick. World.scheduledTickSet keeps its
   * HashSet: its iteration order decides the TileTicks order a chunk save writes, so replacing it
   * would change game behaviour, not only JVM scheduling.
   */
  private static void afterInit(Object serverObj) {
    drainFileIo();
  }

  private static void drainFileIo() {
    dk.a.a();
  }
}
