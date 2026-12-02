import java.util.ArrayList;
import java.util.List;
import net.minecraft.src.Block;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.Item;
import net.minecraft.src.ItemBoat;
import net.minecraft.src.ItemBow;
import net.minecraft.src.ItemBucket;
import net.minecraft.src.ItemEgg;
import net.minecraft.src.ItemFishingRod;
import net.minecraft.src.ItemFood;
import net.minecraft.src.ItemHoe;
import net.minecraft.src.ItemMinecart;
import net.minecraft.src.ItemPainting;
import net.minecraft.src.ItemRecord;
import net.minecraft.src.ItemSaddle;
import net.minecraft.src.ItemShears;
import net.minecraft.src.ItemSnowball;
import net.minecraft.src.ItemStack;

/** RetroMCP mapped implementation of controlled in-world item right-click and block-use probes. */
final class MappedItemUseOps {
  private final MappedCensusWorld env;
  private final MappedItemContextUseOps ctxOps;

  MappedItemUseOps(MappedCensusWorld env) {
    this.env = env;
    this.ctxOps = new MappedItemContextUseOps(env);
  }

  List<CensusModels.UseRow> observeItemUse() {
    List<CensusModels.UseRow> rows = new ArrayList<>();
    for (int id = 0; id < Item.itemsList.length; id++) {
      Item item = Item.itemsList[id];
      if (item == null) {
        continue;
      }
      rows.add(probeItem(id, item, 0));
      if (id == Item.dyePowder.shiftedIndex) {
        rows.add(ctxOps.probeBonemeal(id, item));
      }
    }
    return rows;
  }

  private CensusModels.UseRow probeItem(int id, Item item, int meta) {
    String name = item.getItemName() != null ? item.getItemName() : "unnamed." + id;
    if (item instanceof ItemFood) {
      return probeRightClick(id, name, item, meta, "air_food",
          ((ItemFood) item).getHealAmount(), false, false);
    }
    if (item instanceof ItemBow) {
      return probeRightClick(id, name, item, meta, "air_bow", 0, true, false);
    }
    if (item instanceof ItemSnowball || item instanceof ItemEgg || item instanceof ItemFishingRod) {
      return probeRightClick(id, name, item, meta, "air_right_click", 0, false, false);
    }
    if (item instanceof ItemBoat) {
      return probeRightClick(id, name, item, meta, "water_raycast", 0, false, true);
    }
    if (item instanceof ItemBucket) {
      boolean empty = id == Item.bucketEmpty.shiftedIndex;
      return probeRightClick(id, name, item, meta, empty ? "water_pickup" : "stone_raycast",
          0, false, empty);
    }
    if (item instanceof ItemSaddle) {
      return ctxOps.probeOnPig(id, name, item);
    }
    if (item instanceof ItemShears || id == Item.dyePowder.shiftedIndex) {
      return ctxOps.probeOnSheep(id, name, item, meta);
    }
    if (item instanceof ItemHoe) {
      return probeBlockUse(id, name, item, meta, "grass_top", Block.grass.blockID, 0, 64, 2, 1,
          0, 64, 2, false);
    }
    if (id == Item.seeds.shiftedIndex || id == Block.crops.blockID) {
      return probeBlockUse(id, name, item, meta, "farmland_top", Block.tilledField.blockID,
          0, 64, 2, 1, 0, 65, 2, false);
    }
    if (id == Item.reed.shiftedIndex || id == Block.reed.blockID) {
      return ctxOps.probeReedUse(id, name, item);
    }
    if (item instanceof ItemPainting || id == Block.ladder.blockID || id == Block.signWall.blockID
        || id == Block.button.blockID || id == Block.trapdoor.blockID) {
      return ctxOps.probeWallUse(id, name, item, meta);
    }
    if (item instanceof ItemMinecart) {
      return ctxOps.probeRailUse(id, name, item);
    }
    if (item instanceof ItemRecord) {
      return ctxOps.probeJukeboxUse(id, name, item);
    }
    if (id == Block.sapling.blockID || id == Block.tallGrass.blockID
        || id == Block.plantYellow.blockID || id == Block.plantRed.blockID) {
      return probeBlockUse(id, name, item, meta, "grass_top", Block.grass.blockID, 0, 64, 2, 1,
          0, 65, 2, false);
    }
    if (id == Block.cactus.blockID || id == Block.deadBush.blockID) {
      return probeBlockUse(id, name, item, meta, "sand_top", Block.sand.blockID, 0, 64, 2, 1,
          0, 65, 2, false);
    }
    if (id == Block.mushroomBrown.blockID || id == Block.mushroomRed.blockID) {
      return probeBlockUse(id, name, item, meta, "stone_dark_top", Block.stone.blockID,
          0, 64, 2, 1, 0, 65, 2, true);
    }
    return probeBlockUse(id, name, item, meta, "stone_top", Block.stone.blockID, 0, 64, 2, 1,
        0, 65, 2, false);
  }

  private CensusModels.UseRow probeRightClick(int id, String name, Item item, int meta,
      String ctx, int declaredHeal, boolean giveArrow, boolean waterPool) {
    env.resetArena(Block.stone.blockID);
    if (waterPool) {
      env.world.setBlockAndMetadata(0, 64, 2, Block.waterStill.blockID, 0);
    }
    EntityPlayerMP player = env.freshPlayer("user", 0.5D, 65.0D, 0.5D, "none");
    player.rotationYaw = 0.0F;
    player.rotationPitch = 45.0F;
    player.prevRotationYaw = 0.0F;
    player.prevRotationPitch = 45.0F;
    player.health = 1;
    if (giveArrow) {
      player.inventory.mainInventory[1] = new ItemStack(Item.arrow, 1, 0);
    }
    ItemStack stack = new ItemStack(item, 1, meta);
    player.inventory.mainInventory[0] = stack;
    int beforeEnts = env.world.loadedEntityList.size();
    ItemStack result = stack.useItemRightClick(env.world, player);
    int healDelta = player.health - 1;
    int resultId = result != null && result.stackSize > 0 ? result.itemID : -1;
    int consumed = resultId == id ? (1 - result.stackSize) : 1;
    int durDelta = result != null && result.itemID == id ? (result.getItemDamage() - meta) : 0;
    String spawned = ctxOps.firstSpawnedEntity(beforeEnts);
    int placedId = env.world.getBlockId(0, 65, 2);
    int placedMeta = placedId > 0 ? env.world.getBlockMetadata(0, 65, 2) : -1;
    String extra = "none";
    if (giveArrow && player.inventory.mainInventory[1] == null) {
      extra = "consumed_arrow_1";
    } else if (waterPool && env.world.getBlockId(0, 64, 2) == 0) {
      extra = "emptied_water_source";
    }
    boolean ok = consumed > 0 || durDelta > 0 || resultId != id || placedId > 0 || healDelta > 0
        || !"none".equals(spawned);
    return new CensusModels.UseRow(id, name, ctx, ok, consumed, durDelta, resultId, placedId,
        placedMeta, healDelta, declaredHeal, spawned, extra);
  }

  private CensusModels.UseRow probeBlockUse(int id, String name, Item item, int meta, String ctx,
      int baseBlock, int tx, int ty, int tz, int side, int checkX, int checkY, int checkZ,
      boolean darkRoof) {
    env.resetArena(baseBlock);
    if (darkRoof) {
      for (int dx = -4; dx <= 4; dx++) {
        for (int dz = -4; dz <= 4; dz++) {
          MappedCensusWorld.setBlockSilent(env.world, dx, 68, dz, Block.stone.blockID, 0);
        }
      }
      env.world.setWorldTime(18000L);
      env.world.calculateInitialSkylight();
      env.drainLighting();
    }
    EntityPlayerMP player = env.freshPlayer("builder", 0.5D, 65.0D, 0.5D, "none");
    ItemStack stack = new ItemStack(item, 1, meta);
    int beforeEnts = env.world.loadedEntityList.size();
    int beforeBlock = env.world.getBlockId(checkX, checkY, checkZ);
    boolean used = stack.useItem(player, env.world, tx, ty, tz, side);
    int afterBlock = env.world.getBlockId(checkX, checkY, checkZ);
    int placedId = afterBlock != beforeBlock ? afterBlock : 0;
    int placedMeta = placedId > 0 ? env.world.getBlockMetadata(checkX, checkY, checkZ) : -1;
    int consumed = 1 - stack.stackSize;
    int resultId = stack.stackSize > 0 ? stack.itemID : -1;
    String spawned = ctxOps.firstSpawnedEntity(beforeEnts);
    return new CensusModels.UseRow(id, name, ctx, used, consumed, stack.getItemDamage() - meta,
        resultId, placedId, placedMeta, 0, 0, spawned, "none");
  }
}
