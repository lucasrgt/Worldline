import net.minecraft.src.Block;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntitySheep;
import net.minecraft.src.Item;
import net.minecraft.src.ItemStack;

/** RetroMCP mapped specialized in-world item use contexts (wall, rail, jukebox, entities). */
final class MappedItemContextUseOps {
  private final MappedCensusWorld env;

  MappedItemContextUseOps(MappedCensusWorld env) {
    this.env = env;
  }

  CensusModels.UseRow probeReedUse(int id, String name, Item item) {
    env.resetArena(Block.dirt.blockID);
    env.world.setBlockAndMetadata(1, 64, 2, Block.waterStill.blockID, 0);
    EntityPlayerMP player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, 0);
    boolean used = stack.useItem(player, env.world, 0, 64, 2, 1);
    int placed = env.world.getBlockId(0, 65, 2);
    int placedMeta = placed > 0 ? env.world.getBlockMetadata(0, 65, 2) : -1;
    return new CensusModels.UseRow(id, name, "dirt_near_water", used, 1 - stack.stackSize,
        stack.getItemDamage(), stack.stackSize > 0 ? stack.itemID : -1, placed, placedMeta,
        0, 0, "none", "none");
  }

  CensusModels.UseRow probeWallUse(int id, String name, Item item, int meta) {
    env.resetArena(Block.stone.blockID);
    for (int wx = -2; wx <= 2; wx++) {
      for (int wy = 65; wy <= 68; wy++) {
        env.world.setBlockAndMetadata(wx, wy, 3, Block.stone.blockID, 0);
      }
    }
    EntityPlayerMP player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, meta);
    int beforeEnts = env.world.loadedEntityList.size();
    boolean used = stack.useItem(player, env.world, 0, 66, 3, 2);
    int placed = env.world.getBlockId(0, 66, 2);
    int placedMeta = placed > 0 ? env.world.getBlockMetadata(0, 66, 2) : -1;
    return new CensusModels.UseRow(id, name, "stone_wall_side", used, 1 - stack.stackSize,
        stack.getItemDamage() - meta, stack.stackSize > 0 ? stack.itemID : -1, placed, placedMeta,
        0, 0, firstSpawnedEntity(beforeEnts), "none");
  }

  CensusModels.UseRow probeRailUse(int id, String name, Item item) {
    env.resetArena(Block.stone.blockID);
    env.world.setBlockAndMetadata(0, 65, 2, Block.minecartTrack.blockID, 0);
    EntityPlayerMP player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, 0);
    int beforeEnts = env.world.loadedEntityList.size();
    boolean used = stack.useItem(player, env.world, 0, 65, 2, 1);
    return new CensusModels.UseRow(id, name, "rail_top", used, 1 - stack.stackSize,
        stack.getItemDamage(), stack.stackSize > 0 ? stack.itemID : -1, 0, -1, 0, 0,
        firstSpawnedEntity(beforeEnts), "none");
  }

  CensusModels.UseRow probeJukeboxUse(int id, String name, Item item) {
    env.resetArena(Block.stone.blockID);
    env.world.setBlockAndMetadata(0, 65, 2, Block.jukebox.blockID, 0);
    EntityPlayerMP player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, 0);
    boolean used = stack.useItem(player, env.world, 0, 65, 2, 1);
    int meta = env.world.getBlockMetadata(0, 65, 2);
    return new CensusModels.UseRow(id, name, "jukebox_top", used, 1 - stack.stackSize,
        stack.getItemDamage(), stack.stackSize > 0 ? stack.itemID : -1, 0, -1, 0, 0, "none",
        "jukebox_meta_" + meta);
  }

  CensusModels.UseRow probeOnPig(int id, String name, Item item) {
    env.resetArena(Block.stone.blockID);
    EntityPig pig = new EntityPig(env.world);
    pig.setLocationAndAngles(0.5D, 65.0D, 2.5D, 0.0F, 0.0F);
    EntityPlayerMP player = env.freshPlayer("user", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, 0);
    player.inventory.mainInventory[0] = stack;
    player.useCurrentItemOnEntity(pig);
    boolean ok = pig.getSaddled();
    return new CensusModels.UseRow(id, name, "entity_pig", ok, 1 - stack.stackSize,
        stack.getItemDamage(), stack.stackSize > 0 ? stack.itemID : -1, 0, -1, 0, 0, "none",
        ok ? "pig_saddled" : "none");
  }

  CensusModels.UseRow probeOnSheep(int id, String name, Item item, int meta) {
    env.resetArena(Block.stone.blockID);
    EntitySheep sheep = new EntitySheep(env.world);
    sheep.setLocationAndAngles(0.5D, 65.0D, 2.5D, 0.0F, 0.0F);
    sheep.setFleeceColor(0);
    EntityPlayerMP player = env.freshPlayer("user", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, meta);
    player.inventory.mainInventory[0] = stack;
    int beforeEnts = env.world.loadedEntityList.size();
    player.useCurrentItemOnEntity(sheep);
    boolean sheared = sheep.func_21069_f_();
    boolean dyed = sheep.getFleeceColor() != 0;
    String extra = sheared ? "sheep_sheared" : (dyed ? "sheep_dyed_" + sheep.getFleeceColor()
        : "none");
    return new CensusModels.UseRow(id, name, "entity_sheep", sheared || dyed, 1 - stack.stackSize,
        stack.getItemDamage() - meta, stack.stackSize > 0 ? stack.itemID : -1, 0, -1, 0, 0,
        firstSpawnedEntity(beforeEnts), extra);
  }

  CensusModels.UseRow probeBonemeal(int id, Item item) {
    env.resetArena(Block.tilledField.blockID);
    env.world.setBlockAndMetadata(0, 65, 2, Block.crops.blockID, 0);
    EntityPlayerMP player = env.freshPlayer("farmer", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, 15);
    boolean used = stack.useItem(player, env.world, 0, 65, 2, 1);
    int afterMeta = env.world.getBlockMetadata(0, 65, 2);
    return new CensusModels.UseRow(id, item.getItemName(), "bonemeal_crops_meta15", used,
        1 - stack.stackSize, stack.getItemDamage() - 15, stack.stackSize > 0 ? stack.itemID : -1,
        0, -1, 0, 0, "none", "crops_meta_" + afterMeta);
  }

  String firstSpawnedEntity(int beforeSize) {
    if (env.world.loadedEntityList.size() <= beforeSize) {
      return "none";
    }
    Entity spawned = (Entity) env.world.loadedEntityList.get(beforeSize);
    return MappedItemCatalog.entityName(spawned);
  }
}
