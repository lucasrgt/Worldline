package net.minecraft.src;

import java.util.Collections;

/**
 * {@code @ TICK fault part damaged-save}: things as only a changed save holds them, met by the code that uses
 * them later. {@code nameless-folder}: a world whose folder has no name is chosen in the list; it loads another
 * world, so it is the last line of a script.
 */
final class ClientstepPartSaves {
  private ClientstepPartSaves() {
  }

  static String apply(net.minecraft.client.Minecraft mc, String name) {
    switch (name) {
      case "damaged-save":
        return slots(mc.theWorld) + " " + furnace(mc.theWorld) + " " + spawner() + " " + chunk(mc.theWorld) + " "
            + spawn(mc.theWorld);
      case "nameless-folder":
        return namelessFolder(mc);
      default:
        return null;
    }
  }

  private static NBTTagCompound inventory(int... slots) {
    NBTTagList items = new NBTTagList();
    for (int slot : slots) {
      NBTTagCompound item = new NBTTagCompound();
      new ItemStack(Block.stone, 1).writeToNBT(item);
      item.setByte("Slot", (byte) slot);
      items.setTag(item);
    }
    NBTTagCompound tag = new NBTTagCompound();
    tag.setTag("Items", items);
    return tag;
  }

  private static String slots(World world) {
    TileEntityDispenser dispenser = new TileEntityDispenser();
    dispenser.readFromNBT(inventory(3, 99, -3));
    EntityMinecart cart = new EntityMinecart(world);
    NBTTagCompound tag = inventory(3, 99, -3);
    tag.setInteger("Type", 1);
    cart.readEntityFromNBT(tag);
    int kept = 0;
    for (IInventory inventory : new IInventory[] {dispenser, cart})
      for (int slot = 0; slot < inventory.getSizeInventory(); slot++)
        kept += inventory.getStackInSlot(slot) == null ? 0 : slot;
    return "slots=" + kept;
  }

  /** Coal lies where charcoal would go; and a furnace that burns although nothing was ever lit. */
  private static String furnace(World world) {
    TileEntityFurnace furnace = new TileEntityFurnace();
    furnace.worldObj = world;
    furnace.furnaceBurnTime = 50;
    int left = furnace.getBurnTimeRemainingScaled(12);
    furnace.setInventorySlotContents(0, new ItemStack(Block.wood, 1));
    furnace.setInventorySlotContents(2, new ItemStack(Item.coal, 1, 0));
    furnace.smeltItem();
    return "furnace=" + left + "," + furnace.getStackInSlot(2).stackSize;
  }

  private static String spawner() {
    TileEntityMobSpawner spawner = new TileEntityMobSpawner();
    spawner.setMobID("Nobody");
    new TileEntityMobSpawnerRenderer().renderTileEntityMobSpawner(spawner, 0D, 0D, 0D, 0F);
    return "spawner=" + spawner.getMobID();
  }

  /** The entities of a chunk that lies elsewhere, in each direction. */
  private static String chunk(World world) {
    Chunk chunk = new Chunk(world, new byte[32768], 2, 2);
    for (double[] at : new double[][] {{40D, 40D}, {8D, 40D}, {40D, 8D}}) {
      Entity pig = new EntityPig(world);
      pig.setPosition(at[0], 70D, at[1]);
      chunk.addEntity(pig);
    }
    return "chunk=" + chunk.entities[4].size();
  }

  /** The level file puts the spawn point below the ground, over a hole. */
  private static String spawn(World world) {
    WorldInfo info = world.getWorldInfo();
    int x = info.getSpawnX(), y = info.getSpawnY(), z = info.getSpawnZ();
    for (int layer = 60; layer < 80; layer++)
      world.setBlock(x, layer, z, 0);
    info.setSpawnY(-3);
    world.setSpawnLocation();
    String line = "spawn=" + info.getSpawnX() + "," + info.getSpawnY() + "," + info.getSpawnZ();
    info.setSpawnX(x);
    info.setSpawnY(y);
    info.setSpawnZ(z);
    return line;
  }

  private static String namelessFolder(net.minecraft.client.Minecraft mc) {
    GuiSelectWorld screen = new GuiSelectWorld(null);
    screen.mc = mc;
    ClientstepReflect.set(screen, GuiSelectWorld.class, "@f:net/minecraft/src/GuiSelectWorld:saveList",
        Collections.singletonList(new SaveFormatComparator(null, "part", 0L, 0L, false)));
    screen.selectWorld(0);
    return "world=" + mc.theWorld.getWorldInfo().getWorldName() + " screen=" + (mc.currentScreen == null ? 0 : 1);
  }
}
