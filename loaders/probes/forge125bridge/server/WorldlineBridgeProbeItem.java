/**
 * Probe item: used on a block, it launches one probe entity from the top of that block and uses
 * up one item.
 *
 * <p>1.2.5 server names: id Item, kp ItemStack, ih EntityPlayer, ge World.
 */
public final class WorldlineBridgeProbeItem extends id {
    public WorldlineBridgeProbeItem(int id) {
        super(id);
        e(16); // setMaxStackSize
        a("worldlineBridgeProbeItem"); // setItemName
    }

    @Override
    public boolean a(kp stack, ih player, ge world, int x, int y, int z, int side) { // onItemUse
        WorldlineBridgeProbeEntity entity = new WorldlineBridgeProbeEntity(world);
        entity.c(x + 0.5D, y + 1.0D, z + 0.5D); // setPosition
        entity.bp = 0.125D; // motionX
        entity.bq = 0.25D; // motionY
        entity.br = -0.0625D; // motionZ
        world.b(entity); // spawnEntityInWorld
        stack.a--; // stackSize
        mod_WorldlineBridgeProbe.send(player, "LAUNCHED:left=" + stack.a);
        return true;
    }
}
