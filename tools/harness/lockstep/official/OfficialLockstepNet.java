/** Official twin of MappedLockstepNet (NetServerHandler ha, Packet gt). */
final class OfficialLockstepNet extends ha {
  private OfficialLockstepNet() {
    super(null, null, null);
  }

  static OfficialLockstepNet create() {
    return LockstepSeeds.allocate(OfficialLockstepNet.class);
  }

  @Override
  public void b(gt packet) {
  }

  @Override
  public int b() {
    return 0;
  }

  @Override
  public void a(double x, double y, double z, float yaw, float pitch) {
  }
}
