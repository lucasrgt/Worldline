/** Mapped-server entry point of the terrain oracle twin. */
public final class MappedTerrainMain {
  private MappedTerrainMain() {
  }

  public static void main(String[] arguments) throws Exception {
    TerrainDriver.run(arguments, new MappedTerrainGame());
    System.exit(0);
  }
}
