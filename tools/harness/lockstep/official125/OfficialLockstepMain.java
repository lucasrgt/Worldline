/** Official-server entry point of the 1.2.5 lockstep driver; see LockstepDriver for usage. */
public final class OfficialLockstepMain {
  private OfficialLockstepMain() {
  }

  public static void main(String[] arguments) throws Exception {
    LockstepDriver.run(arguments, new OfficialLockstepGame());
    System.exit(0);
  }
}
