/** Official-server entry point of the 1.2.5 lockstep driver; see LockstepDriver for usage. */
public final class OfficialLockstepMain {
  private OfficialLockstepMain() {
  }

  public static void main(String[] arguments) {
    try {
      LockstepDriver.run(arguments, new OfficialLockstepGame());
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
