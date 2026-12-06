import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Official-JAR twin of MappedItemOps. */
final class OfficialItemOps {
  private final OfficialCensusWorld env;

  OfficialItemOps(OfficialCensusWorld env) {
    this.env = env;
  }

  List<CensusModels.ItemAttrs> observeAllItems() {
    List<CensusModels.ItemAttrs> rows = new ArrayList<>();
    for (int id = 0; id < ej.c.length; id++) {
      ej item = ej.c[id];
      if (item == null) {
        continue;
      }
      CensusConfig.require(id <= 96 || (id >= 256 && id <= 2257),
          "unexpected item id outside 0..96 / 256..2257: " + id);
      rows.add(observeItem(id, item));
    }
    return rows;
  }

  private CensusModels.ItemAttrs observeItem(int id, ej item) {
    env.resetArena(na.u.bn);
    oc pig = new oc(env.world); // EntityPig
    pig.c(0.5D, 65.0D, 0.5D, 0.0F, 0.0F);
    pig.ab = 100;
    int declaredDmg = item.a(pig); // getDamageVsEntity
    dl player = env.freshPlayer("tester", 1.5D, 65.0D, 0.5D, "none");
    fy weapon = new fy(item, 1, 0);
    player.i.a[0] = weapon;
    player.i.c = 0;
    player.d(pig); // attackTargetEntityWithCurrentItem
    int observedDmg = 100 - pig.ab;
    int durabilityCost = weapon.h();
    fy smelt = de.a().a(id); // FurnaceRecipes.smelting().getSmeltingResult
    int smeltId = smelt != null ? smelt.c : -1;
    int smeltMeta = smelt != null ? smelt.h() : -1;
    int smeltCount = smelt != null ? smelt.a : 0;
    int burnTime = observeFuelBurnTime(item);
    String name = item.a() != null ? item.a() : "unnamed." + id;
    int containerId = item.i() ? item.h().bf : -1; // hasContainerItem / getContainerItem
    return new CensusModels.ItemAttrs(id, name, id < 256, OfficialItemCatalog.classifyItem(item),
        item.c(), item.e(), item.d(), containerId, declaredDmg, observedDmg, durabilityCost,
        smeltId, smeltMeta, smeltCount, burnTime);
  }

  private int observeFuelBurnTime(ej item) {
    env.world.e(0, 65, 0, na.aC.bn); // setBlockWithNotify stoneOvenIdle
    ln furnace = (ln) env.world.b(0, 65, 0); // TileEntityFurnace
    furnace.a(0, new fy(na.x, 1)); // cobblestone
    furnace.a(1, new fy(item, 1, 0));
    furnace.a(2, null);
    furnace.a = 0; // furnaceBurnTime
    furnace.b = 0; // currentItemBurnTime
    furnace.c = 0; // furnaceCookTime
    furnace.g_(); // updateEntity
    int observed = furnace.b;
    int direct = ((Integer) CensusReflect.invoke(furnace, ln.class, "a",
        new Class<?>[] {fy.class}, new fy(item, 1, 0))).intValue();
    CensusConfig.require(observed == direct,
        "fuel burn mismatch for item " + item.bf + ": " + observed + " vs " + direct);
    return observed;
  }

  List<CensusModels.MiningRow> observeToolMining() {
    env.resetArena(na.u.bn);
    dl player = env.freshPlayer("miner", 0.5D, 65.0D, 0.5D, "none");
    Set<Integer> specialItems = new HashSet<>();
    List<CensusModels.MiningRow> rows = new ArrayList<>();
    for (int itemId : CensusConstants.MINING_ITEMS) {
      specialItems.add(itemId);
      fy stack = itemId == 0 ? null : new fy(ej.c[itemId], 1, 0);
      String itemName = itemId == 0 ? "hand" : ej.c[itemId].a();
      player.i.a[0] = stack;
      player.i.c = 0;
      for (int blockId : CensusConstants.MINING_BLOCKS) {
        na block = na.m[blockId];
        float str = stack == null ? 1.0F : stack.a(block);
        boolean itemCan = stack != null && stack.b(block);
        boolean playerCan = player.i.b(block);
        float hardness = CensusReflect.readFloat(block, na.class, "bo");
        String bname = block.l() != null ? block.l() : "block." + blockId;
        rows.add(new CensusModels.MiningRow(itemId, itemName, blockId, bname,
            OfficialItemCatalog.materialName(block.bA), hardness, str, itemCan, playerCan));
      }
    }
    verifyOtherItemsGeneric(specialItems);
    return rows;
  }

  private static void verifyOtherItemsGeneric(Set<Integer> specialItems) {
    for (int id = 1; id < ej.c.length; id++) {
      ej item = ej.c[id];
      if (item == null || specialItems.contains(id)) {
        continue;
      }
      fy stack = new fy(item, 1, 0);
      for (int b = 1; b <= 96; b++) {
        na block = na.m[b];
        if (block == null) {
          continue;
        }
        CensusConfig.require(stack.a(block) == 1.0F && !stack.b(block),
            "non-matrix item has custom mining behavior: item=" + id + " block=" + b);
      }
    }
  }

  List<CensusModels.RecipeRow> observeCraftingRecipes() {
    List<?> list = ey.a().b(); // CraftingManager.getInstance().getRecipeList()
    List<CensusModels.RecipeRow> rows = new ArrayList<>(list.size());
    cl dummy = new cl() {
      @Override
      public boolean b(em player) {
        return true;
      }
    };
    for (int idx = 0; idx < list.size(); idx++) {
      ck recipe = (ck) list.get(idx);
      fy output = recipe.b(); // func_25077_b
      hz grid = new hz(dummy, 3, 3); // InventoryCrafting
      String type;
      int w;
      int h;
      String ingredients;
      if (recipe instanceof ft) {
        ft shaped = (ft) recipe;
        type = "shaped";
        w = CensusReflect.readInt(shaped, ft.class, "b");
        h = CensusReflect.readInt(shaped, ft.class, "c");
        fy[] arr = (fy[]) CensusReflect.read(shaped, ft.class, "d");
        ingredients = formatShaped(w, h, arr, grid);
      } else {
        type = "shapeless";
        List<?> items = (List<?>) CensusReflect.read(recipe, ml.class, "b");
        w = items.size();
        h = 1;
        ingredients = formatShapeless(items, grid);
      }
      fy live = ey.a().a(grid); // findMatchingRecipe
      boolean matched = live != null && live.c == output.c && live.h() == output.h()
          && live.a == output.a;
      String liveOut = live == null ? "none" : live.c + ":" + live.h() + ":" + live.a;
      rows.add(new CensusModels.RecipeRow(idx, type, w, h, recipe.a(), output.c, output.h(),
          output.a, ingredients, matched, liveOut));
    }
    return rows;
  }

  private static String formatShaped(int w, int h, fy[] arr, hz grid) {
    StringBuilder sb = new StringBuilder();
    for (int row = 0; row < h; row++) {
      if (row > 0) sb.append('/');
      for (int col = 0; col < w; col++) {
        if (col > 0) sb.append(',');
        fy s = arr[col + row * w];
        if (s == null) {
          sb.append('_');
        } else {
          sb.append(stackToken(s));
          grid.a(col + row * 3, new fy(s.c, 1, s.h() < 0 ? 0 : s.h()));
        }
      }
    }
    return sb.toString();
  }

  private static String formatShapeless(List<?> items, hz grid) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < items.size(); i++) {
      if (i > 0) sb.append(',');
      fy s = (fy) items.get(i);
      sb.append(stackToken(s));
      grid.a(i, new fy(s.c, 1, s.h() < 0 ? 0 : s.h()));
    }
    return sb.toString();
  }

  private static String stackToken(fy s) {
    return s.c + ":" + (s.h() < 0 ? "*" : Integer.toString(s.h()));
  }
}
