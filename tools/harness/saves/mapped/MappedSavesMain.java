/** Mapped-server entry point of the save-format oracle driver. */
public final class MappedSavesMain {
  private MappedSavesMain() {
  }

  public static void main(String[] arguments) throws Exception {
    SavesDriver.run(arguments, new MappedSavesGame());
    System.exit(0);
  }
}
