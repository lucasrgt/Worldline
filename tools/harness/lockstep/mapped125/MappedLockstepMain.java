/** Mapped-server entry point of the 1.2.5 lockstep driver; see LockstepDriver for usage. */
public final class MappedLockstepMain {
  private MappedLockstepMain() {
  }

  public static void main(String[] arguments) {
    try {
      LockstepDriver.run(arguments, new MappedLockstepGame());
      System.exit(0);
    } catch (Throwable error) {
      error.printStackTrace();
      System.exit(1);
    }
  }
}
