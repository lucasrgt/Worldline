/** Official-server entry point of the Minecraft 1.2.5 terrain oracle twin. */
public final class OfficialTerrain125Main {
  private OfficialTerrain125Main() {
  }

  public static void main(String[] arguments) throws Exception {
    TerrainDriver.run(arguments, new OfficialTerrain125Game());
    System.exit(0);
  }
}
