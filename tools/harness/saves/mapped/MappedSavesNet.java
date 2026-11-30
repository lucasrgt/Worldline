import net.minecraft.src.NetServerHandler;
import net.minecraft.src.Packet;

/**
 * Packet sink standing in for scripted players' network handlers. Allocated without a constructor
 * (SavesSeeds.allocate) so no socket or network thread is ever opened.
 */
final class MappedSavesNet extends NetServerHandler {
  private MappedSavesNet() {
    super(null, null, null);
  }

  static MappedSavesNet create() {
    return SavesSeeds.allocate(MappedSavesNet.class);
  }

  @Override
  public void sendPacket(Packet packet) {
  }

  @Override
  public int getNumChunkDataPackets() {
    return 0;
  }

  @Override
  public void teleportTo(double x, double y, double z, float yaw, float pitch) {
  }
}
