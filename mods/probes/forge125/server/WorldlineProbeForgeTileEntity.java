/**
 * First-party Forge 1.2.5 TileEntity verifying S2C description packets and C2S/S2C 0x84 updates.
 */
public final class WorldlineProbeForgeTileEntity extends qj {
  private int action = 1;
  private int data1 = 101;
  private int data2 = 202;
  private int data3 = 303;
  private int updateCount = 0;

  public WorldlineProbeForgeTileEntity() {
  }

  public int action() {
    return action;
  }

  public int data1() {
    return data1;
  }

  public int data2() {
    return data2;
  }

  public int data3() {
    return data3;
  }

  public int updateCount() {
    return updateCount;
  }

  @Override
  public void a(ph tag) {
    super.a(tag);
    if (tag.c("wlAction")) {
      action = tag.f("wlAction");
    }
    if (tag.c("wlData1")) {
      data1 = tag.f("wlData1");
    }
    if (tag.c("wlData2")) {
      data2 = tag.f("wlData2");
    }
    if (tag.c("wlData3")) {
      data3 = tag.f("wlData3");
    }
    if (tag.c("wlUpdates")) {
      updateCount = tag.f("wlUpdates");
    }
  }

  @Override
  public void b(ph tag) {
    super.b(tag);
    tag.a("wlAction", action);
    tag.a("wlData1", data1);
    tag.a("wlData2", data2);
    tag.a("wlData3", data3);
    tag.a("wlUpdates", updateCount);
  }

  @Override
  public lx d() {
    vp pkt = new vp(this.l, this.m, this.n, action, data1);
    pkt.f = data2;
    pkt.g = data3;
    return pkt;
  }

  @Override
  public void onDataPacket(qq net, vp pkt) {
    if (pkt == null) {
      return;
    }
    this.action = pkt.d;
    this.data1 = pkt.e;
    this.data2 = pkt.f;
    this.data3 = pkt.g + 1000;
    this.updateCount++;
    this.G_();
    if (this.k != null) {
      this.k.j(this.l, this.m, this.n);
    }
    System.out.println("WORLDLINE_FORGE_TE_0X84 pos=" + this.l + "," + this.m + "," + this.n
        + " action=" + this.action + " c1=" + this.data1 + " c2=" + this.data2
        + " c3=" + this.data3 + " updates=" + this.updateCount);
  }
}
