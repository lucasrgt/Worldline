/**
 * First-party Forge 1.2.5 probe BlockContainer backing WorldlineProbeForgeTileEntity.
 */
public final class WorldlineProbeForgeBlock extends sz {
  public WorldlineProbeForgeBlock(int blockId) {
    super(blockId, na.e);
    a(vz.h);
    c(1.5F);
    a("worldlineProbeForgeBlock");
  }

  @Override
  public qj a_() {
    return new WorldlineProbeForgeTileEntity();
  }
}
