import net.minecraft.src.Entity;
import net.minecraft.src.EntityItem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.ItemStack;

/**
 * Mapped half of the twin's world inputs on the selected world, acting through the anchor or the
 * actor connection's player where a player is needed.
 */
final class MappedLockstepInputs {
  private final MappedLockstepWorlds worlds;
  private final MappedLockstepPlayers players;

  MappedLockstepInputs(MappedLockstepWorlds worlds, MappedLockstepPlayers players) {
    this.worlds = worlds;
    this.players = players;
  }

  boolean set(int x, int y, int z, int id, int meta) {
    return worlds.world.setBlockAndMetadataWithNotify(x, y, z, id, meta);
  }

  boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    EntityPlayerMP player = players.acting();
    if (player == null)
      return false;
    ItemStack stack = new ItemStack(item, count, damage);
    player.inventory.mainInventory[player.inventory.currentItem] = stack;
    boolean used = player.itemInWorldManager.activeBlockOrUseItem(player, player.worldObj, stack, x, y, z, side);
    if (stack.stackSize == 0) // as NetServerHandler.handlePlace leaves the hand after the use
      player.inventory.mainInventory[player.inventory.currentItem] = null;
    return used;
  }

  boolean dig(int x, int y, int z) {
    EntityPlayerMP player = players.acting();
    return player != null && player.itemInWorldManager.func_325_c(x, y, z);
  }

  boolean spawnEntity(String name, double x, double y, double z, float yaw) {
    Entity entity = EntityList.createEntityInWorld(name, worlds.world);
    if (entity == null)
      return false;
    entity.setLocationAndAngles(x, y, z, yaw, 0F);
    return worlds.world.entityJoinedWorld(entity);
  }

  boolean spawnItem(double x, double y, double z, int item, int count, int damage) {
    EntityItem entity = new EntityItem(worlds.world, x, y, z, new ItemStack(item, count, damage));
    entity.delayBeforeCanPickup = 10;
    return worlds.world.entityJoinedWorld(entity);
  }
}
