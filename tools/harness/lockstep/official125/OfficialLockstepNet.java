/** Packet sink standing in for a detached 1.2.5 official NetServerHandler (mm). */
final class OfficialLockstepNet extends mm {
  private OfficialLockstepNet() {
    super(null, null, null);
  }

  static OfficialLockstepNet create() {
    return LockstepSeeds.allocate(OfficialLockstepNet.class);
  }

  @Override
  public void b(lx packet) {
  }

  @Override
  public int b() {
    return 0;
  }

  @Override
  public void a(double x, double y, double z, float yaw, float pitch) {
  }
}
