/** Official-JAR 1.2.5 TileEntity and Entity scripting helpers matching mappings.tiny. */
final class OfficialSaves125WorldOps {
  private OfficialSaves125WorldOps() {
  }

  static void setChestSlot(gp w, int x, int y, int z, int slot, int itemId, int count, int dmg,
      int[][] enchants) {
    lh chest = (lh) w.b(x, y, z); // TileEntityChest
    kp stack = new kp(itemId, count, dmg); // ItemStack
    applyEnchants(stack, enchants);
    chest.a(slot, stack);
  }

  static void applyEnchants(kp stack, int[][] enchants) {
    if (enchants == null) {
      return;
    }
    for (int[] e : enchants) {
      stack.a(on.b[e[0]], e[1]); // Enchantment.enchantmentsList
    }
  }

  static void configureFurnace(gp w, int x, int y, int z, int burnTime, int currentBurnTime,
      int cookTime) {
    tr furnace = (tr) w.b(x, y, z); // TileEntityFurnace
    furnace.a = burnTime;
    furnace.b = currentBurnTime;
    furnace.c = cookTime;
    furnace.G_();
  }

  static void setFurnaceSlot(gp w, int x, int y, int z, int slot, int itemId, int count, int dmg) {
    tr furnace = (tr) w.b(x, y, z);
    furnace.a(slot, new kp(itemId, count, dmg));
    furnace.G_();
  }

  static void configureSign(gp w, int x, int y, int z, String[] lines) {
    aav sign = (aav) w.b(x, y, z); // TileEntitySign
    for (int index = 0; index < 4; index++) {
      sign.a[index] = lines[index];
    }
    sign.G_();
  }

  static void configureSpawner(gp w, int x, int y, int z, String mobId, int delay) {
    dx spawner = (dx) w.b(x, y, z); // TileEntityMobSpawner
    spawner.a(mobId);
    spawner.a = delay;
    spawner.G_();
  }

  static void setDispenserSlot(gp w, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    bm trap = (bm) w.b(x, y, z); // TileEntityDispenser
    trap.a(slot, new kp(itemId, count, dmg));
  }

  static void configureNoteBlock(gp w, int x, int y, int z, byte note) {
    uu music = (uu) w.b(x, y, z); // TileEntityNote
    music.a = note;
    music.G_();
  }

  static void configureJukebox(gp w, int x, int y, int z, int recordId) {
    fi jukebox = (fi) w.b(x, y, z); // TileEntityRecordPlayer
    jukebox.a = recordId;
    jukebox.G_();
  }

  static void configureBrewingStand(gp w, int x, int y, int z, int brewTime) {
    aay stand = (aay) w.b(x, y, z); // TileEntityBrewingStand
    SavesSeeds.writeInt(stand, aay.class, "b", brewTime);
    stand.G_();
  }

  static void setBrewingSlot(gp w, int x, int y, int z, int slot, int itemId, int count, int dmg) {
    aay stand = (aay) w.b(x, y, z);
    stand.a(slot, new kp(itemId, count, dmg));
    stand.G_();
  }

  static void placeMovingPiston(gp w, int x, int y, int z, int storedBlockId, int storedMeta,
      int facing, boolean extending, boolean renderHead, float progress) {
    w.b(x, y, z, 36, facing);
    vt piston = (vt) vy.a(storedBlockId, storedMeta, facing, extending, renderHead);
    SavesSeeds.writeFloat(piston, vt.class, "f", progress);
    SavesSeeds.writeFloat(piston, vt.class, "g", progress);
    w.a(x, y, z, piston);
  }

  static void spawnDroppedItem(gp w, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay, int[][] enchants) {
    kp stack = new kp(itemId, count, damage);
    applyEnchants(stack, enchants);
    ja item = new ja(w, x, y, z, stack); // EntityItem
    item.b = age;
    item.c = pickupDelay;
    if (!w.b(item)) {
      throw new IllegalStateException("failed to spawn Item");
    }
  }

  static void spawnArrow(gp w, double x, double y, double z, double mx, double my, double mz,
      boolean playerPickup, int shake) {
    ts arrow = new ts(w, x, y, z); // EntityArrow
    arrow.bp = mx;
    arrow.bq = my;
    arrow.br = mz;
    arrow.a = playerPickup;
    arrow.b = shake;
    arrow.a(2.5D);
    if (!w.b(arrow)) {
      throw new IllegalStateException("failed to spawn Arrow");
    }
  }

  static void spawnMinecart(gp w, double x, double y, double z, int type, int fuel, double pushX,
      double pushZ, int[][] cargoSlots) {
    aaw cart = new aaw(w, x, y, z, type); // EntityMinecart
    SavesSeeds.writeInt(cart, aaw.class, "e", fuel);
    cart.b = pushX;
    cart.c = pushZ;
    for (int[] s : cargoSlots) {
      cart.a(s[0], new kp(s[1], s[2], s[3]));
    }
    if (!w.b(cart)) {
      throw new IllegalStateException("failed to spawn Minecart");
    }
  }

  static void spawnMob(gp w, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled) {
    ne mob = (ne) kr.a(entityName, w); // EntityList.createEntityByName
    mob.c(x, y, z, yaw, 0F);
    mob.h(health);
    if (saddled && mob instanceof yl) { // EntityPig
      ((yl) mob).a(true);
    }
    if (!w.b(mob)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  static void spawn125Entity(gp w, String entityName, double x, double y, double z, float yaw,
      int health, int variant, String owner) {
    tv entity = kr.a(entityName, w);
    entity.c(x, y, z, yaw, 0F);
    if (entity instanceof ne) {
      ((ne) entity).h(health);
    }
    if (entity instanceof gj) { // EntityVillager
      ((gj) entity).f_(variant);
    }
    if (entity instanceof oa && variant > 0) { // EntityEnderman
      ((oa) entity).c(variant);
      ((oa) entity).e(0);
    }
    if (entity instanceof et && owner != null) { // EntityTameable
      ((et) entity).b(true);
      ((et) entity).a(owner);
    }
    if (!w.b(entity)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }
}
