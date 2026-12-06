import net.minecraft.src.NetServerHandler;
import net.minecraft.src.Packet;

/** Silent packet sink for headless EntityPlayerMP probes (allocated via Unsafe). */
final class MappedCensusNet extends NetServerHandler {
  private MappedCensusNet() {
    super(null, null, null);
  }

  static MappedCensusNet create() {
    return CensusReflect.allocate(MappedCensusNet.class);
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
