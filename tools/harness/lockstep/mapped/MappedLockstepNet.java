import net.minecraft.src.NetServerHandler;
import net.minecraft.src.Packet;

/**
 * Packet sink standing in for the idle anchor player's connection. It is allocated without a
 * constructor (LockstepSeeds.allocate) and drops every packet, like a client that never answers.
 */
final class MappedLockstepNet extends NetServerHandler {
  private MappedLockstepNet() {
    super(null, null, null);
  }

  static MappedLockstepNet create() {
    return LockstepSeeds.allocate(MappedLockstepNet.class);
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
