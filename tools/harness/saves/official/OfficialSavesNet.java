/** Official-JAR packet sink (NetServerHandler ha, Packet gt). */
final class OfficialSavesNet extends ha {
  private OfficialSavesNet() {
    super(null, null, null);
  }

  static OfficialSavesNet create() {
    return SavesSeeds.allocate(OfficialSavesNet.class);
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
