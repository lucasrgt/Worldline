/** Official twin of MappedCensusNet (NetServerHandler ha, Packet gt). */
final class OfficialCensusNet extends ha {
  private OfficialCensusNet() {
    super(null, null, null);
  }

  static OfficialCensusNet create() {
    return CensusReflect.allocate(OfficialCensusNet.class);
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
