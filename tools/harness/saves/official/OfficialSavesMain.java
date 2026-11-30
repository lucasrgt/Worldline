/** Official-server entry point of the save-format oracle driver. */
public final class OfficialSavesMain {
  private OfficialSavesMain() {
  }

  public static void main(String[] arguments) throws Exception {
    SavesDriver.run(arguments, new OfficialSavesGame());
    System.exit(0);
  }
}
