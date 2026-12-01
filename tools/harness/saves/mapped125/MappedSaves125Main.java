/**
 * RetroMCP-mapped Minecraft 1.2.5 twin entry point invoked inside SavesLauncher.
 */
public final class MappedSaves125Main {
  private MappedSaves125Main() {
  }

  public static void main(String[] arguments) throws Exception {
    SavesDriver.run(arguments, new MappedSaves125Game());
    System.exit(0);
  }
}
