/** Mapped-name entry point for the Beta 1.7.3 entity and item behavioral census. */
public final class MappedCensusMain {
  private MappedCensusMain() {
  }

  public static void main(String[] args) throws Exception {
    CensusDriver.run(new MappedCensusGame(), args);
  }
}
