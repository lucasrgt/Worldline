/**
 * Official twin of MappedLockstepInputs: the scripted world inputs on the selected world, acting
 * through the anchor or the actor connection's player where a player is needed.
 */
final class OfficialLockstepInputs {
  private final OfficialLockstepWorlds worlds;
  private final OfficialLockstepPlayers players;

  OfficialLockstepInputs(OfficialLockstepWorlds worlds, OfficialLockstepPlayers players) {
    this.worlds = worlds;
    this.players = players;
  }

  boolean set(int x, int y, int z, int id, int meta) {
    return worlds.world.b(x, y, z, id, meta); // setBlockAndMetadataWithNotify
  }

  boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    dl player = players.acting();
    if (player == null)
      return false;
    fy stack = new fy(item, count, damage);
    player.i.a[player.i.c] = stack; // inventory.mainInventory[currentItem]
    boolean used = player.c.a(player, player.aL, stack, x, y, z, side); // activeBlockOrUseItem(worldObj)
    if (stack.a == 0) // stackSize: as NetServerHandler.handlePlace leaves the hand after the use
      player.i.a[player.i.c] = null;
    return used;
  }

  boolean dig(int x, int y, int z) {
    dl player = players.acting();
    return player != null && player.c.c(x, y, z); // itemInWorldManager.func_325_c
  }

  boolean spawnEntity(String name, double x, double y, double z, float yaw) {
    lq entity = ga.a(name, worlds.world); // EntityList.createEntityInWorld
    if (entity == null)
      return false;
    entity.c(x, y, z, yaw, 0F);
    return worlds.world.b(entity); // entityJoinedWorld
  }

  boolean spawnItem(double x, double y, double z, int item, int count, int damage) {
    ez entity = new ez(worlds.world, x, y, z, new fy(item, count, damage)); // EntityItem
    entity.c = 10; // delayBeforeCanPickup
    return worlds.world.b(entity);
  }
}
