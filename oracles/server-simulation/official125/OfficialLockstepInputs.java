/** Official-name 1.2.5 world inputs on the selected world. */
final class OfficialLockstepInputs {
  private final OfficialLockstepWorlds worlds;
  private final OfficialLockstepPlayers players;

  OfficialLockstepInputs(OfficialLockstepWorlds worlds, OfficialLockstepPlayers players) {
    this.worlds = worlds;
    this.players = players;
  }

  boolean set(int x, int y, int z, int id, int meta) {
    return worlds.world.b(x, y, z, id, meta);
  }

  boolean use(int x, int y, int z, int side, int item, int count, int damage) {
    gi player = players.acting();
    if (player == null)
      return false;
    kp stack = new kp(item, count, damage);
    player.k.a[player.k.c] = stack; // inventory.mainInventory[currentItem]
    boolean used = player.c.a(player, player.bi, stack, x, y, z, side); // activeBlockOrUseItem
    if (stack.a == 0) // stackSize: as NetServerHandler.handlePlace leaves the hand after the use
      player.k.a[player.k.c] = null;
    return used;
  }

  boolean dig(int x, int y, int z) {
    gi player = players.acting();
    return player != null && worlds.world.a(x, y, z) != 0 && player.c.c(x, y, z);
  }

  boolean spawnEntity(String name, double x, double y, double z, float yaw) {
    tv entity = kr.a(name, worlds.world);
    if (entity == null)
      return false;
    entity.c(x, y, z, yaw, 0F);
    return worlds.world.b(entity);
  }

  boolean spawnItem(double x, double y, double z, int item, int count, int damage) {
    ja entity = new ja(worlds.world, x, y, z, new kp(item, count, damage));
    entity.c = 10;
    return worlds.world.b(entity);
  }
}
