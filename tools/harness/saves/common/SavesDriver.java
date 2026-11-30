import java.io.File;

/** Entry point invoked inside SavesLauncher by MappedSavesMain and OfficialSavesMain. */
final class SavesDriver {
  private SavesDriver() {
  }

  static void run(String[] arguments, SavesGame game) throws Exception {
    if (arguments.length != 2) {
      throw new IllegalArgumentException("usage: SavesDriver CASE RUN_DIR");
    }
    String caseName = arguments[0];
    File runDirectory = new File(arguments[1]);
    SavesRandom.configure(game);
    SavesSeeds.seedMath(SavesRandom.MATH_SEED);
    SavesCases.execute(caseName, game, runDirectory);
  }
}
