import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.src.Block;
import net.minecraft.src.Container;
import net.minecraft.src.CraftingManager;
import net.minecraft.src.EntityPig;
import net.minecraft.src.EntityPlayer;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.FurnaceRecipes;
import net.minecraft.src.IRecipe;
import net.minecraft.src.InventoryCrafting;
import net.minecraft.src.Item;
import net.minecraft.src.ItemStack;
import net.minecraft.src.ShapedRecipes;
import net.minecraft.src.ShapelessRecipes;
import net.minecraft.src.TileEntityFurnace;

/** RetroMCP mapped implementation of item stats, smelting, fuel, mining, and crafting probes. */
final class MappedItemOps {
  private final MappedCensusWorld env;

  MappedItemOps(MappedCensusWorld env) {
    this.env = env;
  }

  List<CensusModels.ItemAttrs> observeAllItems() {
    List<CensusModels.ItemAttrs> rows = new ArrayList<>();
    for (int id = 0; id < Item.itemsList.length; id++) {
      Item item = Item.itemsList[id];
      if (item == null) {
        continue;
      }
      CensusConfig.require(id <= 96 || (id >= 256 && id <= 2257),
          "unexpected item id outside 0..96 / 256..2257: " + id);
      rows.add(observeItem(id, item));
    }
    return rows;
  }

  private CensusModels.ItemAttrs observeItem(int id, Item item) {
    env.resetArena(Block.stone.blockID);
    EntityPig pig = new EntityPig(env.world);
    pig.setLocationAndAngles(0.5D, 65.0D, 0.5D, 0.0F, 0.0F);
    pig.health = 100;
    int declaredDmg = item.getDamageVsEntity(pig);
    EntityPlayerMP player = env.freshPlayer("tester", 1.5D, 65.0D, 0.5D, "none");
    ItemStack weapon = new ItemStack(item, 1, 0);
    player.inventory.mainInventory[0] = weapon;
    player.inventory.currentItem = 0;
    player.attackTargetEntityWithCurrentItem(pig);
    int observedDmg = 100 - pig.health;
    int durabilityCost = weapon.getItemDamage();
    ItemStack smelt = FurnaceRecipes.smelting().getSmeltingResult(id);
    int smeltId = smelt != null ? smelt.itemID : -1;
    int smeltMeta = smelt != null ? smelt.getItemDamage() : -1;
    int smeltCount = smelt != null ? smelt.stackSize : 0;
    int burnTime = observeFuelBurnTime(item);
    String name = item.getItemName() != null ? item.getItemName() : "unnamed." + id;
    int containerId = item.hasContainerItem() ? item.getContainerItem().shiftedIndex : -1;
    return new CensusModels.ItemAttrs(id, name, id < 256, MappedItemCatalog.classifyItem(item),
        item.getItemStackLimit(), item.getMaxDamage(), item.getHasSubtypes(), containerId,
        declaredDmg, observedDmg, durabilityCost, smeltId, smeltMeta, smeltCount, burnTime);
  }

  private int observeFuelBurnTime(Item item) {
    env.world.setBlockWithNotify(0, 65, 0, Block.stoneOvenIdle.blockID);
    TileEntityFurnace furnace = (TileEntityFurnace) env.world.getBlockTileEntity(0, 65, 0);
    furnace.setInventorySlotContents(0, new ItemStack(Block.cobblestone, 1));
    furnace.setInventorySlotContents(1, new ItemStack(item, 1, 0));
    furnace.setInventorySlotContents(2, null);
    furnace.furnaceBurnTime = 0;
    furnace.currentItemBurnTime = 0;
    furnace.furnaceCookTime = 0;
    furnace.updateEntity();
    int observed = furnace.currentItemBurnTime;
    int direct = ((Integer) CensusReflect.invoke(furnace, TileEntityFurnace.class,
        "getItemBurnTime", new Class<?>[] {ItemStack.class}, new ItemStack(item, 1, 0)))
        .intValue();
    CensusConfig.require(observed == direct,
        "fuel burn mismatch for item " + item.shiftedIndex + ": " + observed + " vs " + direct);
    return observed;
  }

  List<CensusModels.MiningRow> observeToolMining() {
    env.resetArena(Block.stone.blockID);
    EntityPlayerMP player = env.freshPlayer("miner", 0.5D, 65.0D, 0.5D, "none");
    Set<Integer> specialItems = new HashSet<>();
    List<CensusModels.MiningRow> rows = new ArrayList<>();
    for (int itemId : CensusConstants.MINING_ITEMS) {
      specialItems.add(itemId);
      ItemStack stack = itemId == 0 ? null : new ItemStack(Item.itemsList[itemId], 1, 0);
      String itemName = itemId == 0 ? "hand" : Item.itemsList[itemId].getItemName();
      player.inventory.mainInventory[0] = stack;
      player.inventory.currentItem = 0;
      for (int blockId : CensusConstants.MINING_BLOCKS) {
        Block block = Block.blocksList[blockId];
        float str = stack == null ? 1.0F : stack.getStrVsBlock(block);
        boolean itemCan = stack != null && stack.canHarvestBlock(block);
        boolean playerCan = player.inventory.canHarvestBlock(block);
        float hardness = CensusReflect.readFloat(block, Block.class, "blockHardness");
        String bname = block.getBlockName() != null ? block.getBlockName() : "block." + blockId;
        rows.add(new CensusModels.MiningRow(itemId, itemName, blockId, bname,
            MappedItemCatalog.materialName(block.blockMaterial), hardness, str,
            itemCan, playerCan));
      }
    }
    verifyOtherItemsGeneric(specialItems);
    return rows;
  }

  private static void verifyOtherItemsGeneric(Set<Integer> specialItems) {
    for (int id = 1; id < Item.itemsList.length; id++) {
      Item item = Item.itemsList[id];
      if (item == null || specialItems.contains(id)) {
        continue;
      }
      ItemStack stack = new ItemStack(item, 1, 0);
      for (int b = 1; b <= 96; b++) {
        Block block = Block.blocksList[b];
        if (block == null) {
          continue;
        }
        CensusConfig.require(stack.getStrVsBlock(block) == 1.0F && !stack.canHarvestBlock(block),
            "non-matrix item has custom mining behavior: item=" + id + " block=" + b);
      }
    }
  }

  List<CensusModels.RecipeRow> observeCraftingRecipes() {
    List<?> list = CraftingManager.getInstance().getRecipeList();
    List<CensusModels.RecipeRow> rows = new ArrayList<>(list.size());
    Container dummy = new Container() {
      @Override
      public boolean canInteractWith(EntityPlayer player) {
        return true;
      }
    };
    for (int idx = 0; idx < list.size(); idx++) {
      IRecipe recipe = (IRecipe) list.get(idx);
      ItemStack output = recipe.func_25077_b();
      InventoryCrafting grid = new InventoryCrafting(dummy, 3, 3);
      String type;
      int w;
      int h;
      String ingredients;
      if (recipe instanceof ShapedRecipes) {
        ShapedRecipes shaped = (ShapedRecipes) recipe;
        type = "shaped";
        w = CensusReflect.readInt(shaped, ShapedRecipes.class, "field_21140_b");
        h = CensusReflect.readInt(shaped, ShapedRecipes.class, "field_21144_c");
        ItemStack[] arr = (ItemStack[]) CensusReflect.read(
            shaped, ShapedRecipes.class, "field_21143_d");
        ingredients = formatShaped(w, h, arr, grid);
      } else {
        type = "shapeless";
        List<?> items = (List<?>) CensusReflect.read(
            recipe, ShapelessRecipes.class, "field_21137_b");
        w = items.size();
        h = 1;
        ingredients = formatShapeless(items, grid);
      }
      ItemStack live = CraftingManager.getInstance().findMatchingRecipe(grid);
      boolean matched = live != null && live.itemID == output.itemID
          && live.getItemDamage() == output.getItemDamage()
          && live.stackSize == output.stackSize;
      String liveOut = live == null ? "none"
          : live.itemID + ":" + live.getItemDamage() + ":" + live.stackSize;
      rows.add(new CensusModels.RecipeRow(idx, type, w, h, recipe.getRecipeSize(),
          output.itemID, output.getItemDamage(), output.stackSize, ingredients, matched, liveOut));
    }
    return rows;
  }

  private static String formatShaped(int w, int h, ItemStack[] arr, InventoryCrafting grid) {
    StringBuilder sb = new StringBuilder();
    for (int row = 0; row < h; row++) {
      if (row > 0) sb.append('/');
      for (int col = 0; col < w; col++) {
        if (col > 0) sb.append(',');
        ItemStack s = arr[col + row * w];
        if (s == null) {
          sb.append('_');
        } else {
          sb.append(stackToken(s));
          grid.setInventorySlotContents(col + row * 3,
              new ItemStack(s.itemID, 1, s.getItemDamage() < 0 ? 0 : s.getItemDamage()));
        }
      }
    }
    return sb.toString();
  }

  private static String formatShapeless(List<?> items, InventoryCrafting grid) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < items.size(); i++) {
      if (i > 0) sb.append(',');
      ItemStack s = (ItemStack) items.get(i);
      sb.append(stackToken(s));
      grid.setInventorySlotContents(i,
          new ItemStack(s.itemID, 1, s.getItemDamage() < 0 ? 0 : s.getItemDamage()));
    }
    return sb.toString();
  }

  private static String stackToken(ItemStack s) {
    return s.itemID + ":" + (s.getItemDamage() < 0 ? "*" : Integer.toString(s.getItemDamage()));
  }
}
