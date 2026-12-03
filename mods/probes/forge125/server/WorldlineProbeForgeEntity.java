import forge.ISpawnHandler;
import forge.IThrowableEntity;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * First-party Forge 1.2.5 custom Entity exercising 0xFA "Forge" PacketEntitySpawn (>127 typeID),
 * DataWatcher metadata, IThrowableEntity thrower/velocity, and ISpawnHandler custom spawn bytes.
 */
public final class WorldlineProbeForgeEntity extends tv
    implements ISpawnHandler, IThrowableEntity {
  private tv thrower;
  private int probeTag = 0x125F0125;
  private String probeLabel = "forge-spawn-probe";
  private int lifeTicks = 0;

  public WorldlineProbeForgeEntity(ge world) {
    super(world);
    b(0.6F, 1.2F);
  }

  public WorldlineProbeForgeEntity(ge world, double x, double y, double z, tv thrower,
      double vx, double vy, double vz, int tag, String label) {
    this(world);
    c(x, y, z, 45.0F, -15.0F);
    this.bp = vx;
    this.bq = vy;
    this.br = vz;
    this.thrower = thrower;
    this.probeTag = tag;
    this.probeLabel = label;
  }

  @Override
  protected void b() {
    this.bY.a(16, Integer.valueOf(77));
  }

  @Override
  public void F_() {
    super.F_();
    lifeTicks++;
  }

  @Override
  protected void a(ph tag) {
    if (tag.c("wlTag")) {
      probeTag = tag.f("wlTag");
    }
    if (tag.c("wlLabel")) {
      probeLabel = tag.j("wlLabel");
    }
    if (tag.c("wlTicks")) {
      lifeTicks = tag.f("wlTicks");
    }
  }

  @Override
  protected void b(ph tag) {
    tag.a("wlTag", probeTag);
    tag.a("wlLabel", probeLabel);
    tag.a("wlTicks", lifeTicks);
  }

  @Override
  public tv getThrower() {
    return thrower;
  }

  @Override
  public void setThrower(tv entity) {
    this.thrower = entity;
  }

  @Override
  public void writeSpawnData(DataOutputStream data) throws IOException {
    data.writeInt(probeTag);
    data.writeUTF(probeLabel);
  }

  @Override
  public void readSpawnData(DataInputStream data) throws IOException {
    probeTag = data.readInt();
    probeLabel = data.readUTF();
  }
}
