import net.minecraft.src.EnumSkyBlock;
import net.minecraft.src.MetadataChunkBlock;
import net.minecraft.src.World;

/** Reads the stored light of a loaded Beta cell in this twin's namespace. */
final class MappedLightAccess implements LockstepLightSteps.Access {
  public LockstepLightSteps.Box box(Object entry) {
    MetadataChunkBlock box = (MetadataChunkBlock) entry;
    return new LockstepLightSteps.Box(box.field_956_b, box.field_962_c, box.field_961_d,
        box.field_960_e, box.field_959_f, box.field_958_g);
  }

  public int dimension(Object world) {
    return ((World) world).worldProvider.worldType;
  }

  public int levels(Object world, int x, int y, int z) {
    World w = (World) world;
    if (!w.blockExists(x, y, z)) return -1;
    return w.getSavedLightValue(EnumSkyBlock.Sky, x, y, z) << 4
        | w.getSavedLightValue(EnumSkyBlock.Block, x, y, z);
  }
}
