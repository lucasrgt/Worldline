/** Official-server entry point of the terrain oracle twin. */
public final class OfficialTerrainMain {
  private OfficialTerrainMain() {
  }

  public static void main(String[] arguments) throws Exception {
    TerrainDriver.run(arguments, new OfficialTerrainGame());
    System.exit(0);
  }
}
