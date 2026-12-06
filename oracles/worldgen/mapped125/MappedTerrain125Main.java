/** Mapped-server entry point of the Minecraft 1.2.5 terrain oracle twin. */
public final class MappedTerrain125Main {
  private MappedTerrain125Main() {
  }

  public static void main(String[] arguments) throws Exception {
    TerrainDriver.run(arguments, new MappedTerrain125Game());
    System.exit(0);
  }
}
