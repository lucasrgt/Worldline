/** Official-JAR entry point for the Beta 1.7.3 entity and item behavioral census. */
public final class OfficialCensusMain {
  private OfficialCensusMain() {
  }

  public static void main(String[] args) throws Exception {
    CensusDriver.run(new OfficialCensusGame(), args);
  }
}
