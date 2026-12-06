import net.minecraft.server.MinecraftServer;

/** TileEntity and Entity scripting helpers for the official obfuscated server JAR twin. */
final class OfficialSavesWorldOps {
  private OfficialSavesWorldOps() {
  }

  static void setChestSlot(dp w, int x, int y, int z, int slot, int itemId, int count, int dmg) {
    gk chest = (gk) w.b(x, y, z); // TileEntityChest
    chest.a(slot, new fy(itemId, count, dmg)); // setInventorySlotContents
  }

  static void configureFurnace(dp w, int x, int y, int z, int burnTime, int currentBurnTime,
      int cookTime) {
    ln furnace = (ln) w.b(x, y, z); // TileEntityFurnace
    furnace.a = burnTime;
    furnace.b = currentBurnTime;
    furnace.c = cookTime;
    furnace.i(); // onInventoryChanged
  }

  static void setFurnaceSlot(dp w, int x, int y, int z, int slot, int itemId, int count, int dmg) {
    ln furnace = (ln) w.b(x, y, z);
    furnace.a(slot, new fy(itemId, count, dmg));
    furnace.i();
  }

  static void configureSign(dp w, int x, int y, int z, String[] lines) {
    pq sign = (pq) w.b(x, y, z); // TileEntitySign
    for (int index = 0; index < 4; index++) {
      sign.a[index] = lines[index];
    }
    sign.i();
  }

  static void configureSpawner(dp w, int x, int y, int z, String mobId, int delay) {
    bx spawner = (bx) w.b(x, y, z); // TileEntityMobSpawner
    spawner.a(mobId); // setMobID
    spawner.a = delay;
    spawner.i();
  }

  static void setDispenserSlot(dp w, int x, int y, int z, int slot, int itemId, int count,
      int dmg) {
    ak trap = (ak) w.b(x, y, z); // TileEntityDispenser
    trap.a(slot, new fy(itemId, count, dmg));
  }

  static void configureNoteBlock(dp w, int x, int y, int z, byte note) {
    mf music = (mf) w.b(x, y, z); // TileEntityNote
    music.a = note;
    music.i();
  }

  static void configureJukebox(dp w, int x, int y, int z, int recordId) {
    cr jukebox = (cr) w.b(x, y, z); // TileEntityRecordPlayer
    jukebox.a = recordId;
    jukebox.i();
  }

  static void spawnDroppedItem(dp w, double x, double y, double z, int itemId, int count,
      int damage, int age, int pickupDelay) {
    ez item = new ez(w, x, y, z, new fy(itemId, count, damage)); // EntityItem
    item.b = age;
    item.c = pickupDelay;
    if (!w.b(item)) { // entityJoinedWorld
      throw new IllegalStateException("failed to spawn Item");
    }
  }

  static void spawnArrow(dp w, double x, double y, double z, double mx, double my, double mz,
      boolean playerPickup, int shake) {
    lp arrow = new lp(w, x, y, z); // EntityArrow
    arrow.aS = mx; // motionX
    arrow.aT = my; // motionY
    arrow.aU = mz; // motionZ
    arrow.a = playerPickup; // field_28012_a
    arrow.b = shake; // arrowShake
    if (!w.b(arrow)) {
      throw new IllegalStateException("failed to spawn Arrow");
    }
  }

  static void spawnMinecart(dp w, double x, double y, double z, int type, int fuel, double pushX,
      double pushZ, int[][] cargoSlots) {
    pr cart = new pr(w, x, y, z, type); // EntityMinecart
    cart.e = fuel;
    cart.f = pushX;
    cart.g = pushZ;
    for (int[] s : cargoSlots) {
      cart.a(s[0], new fy(s[1], s[2], s[3]));
    }
    if (!w.b(cart)) {
      throw new IllegalStateException("failed to spawn Minecart");
    }
  }

  static void spawnMob(dp w, String entityName, double x, double y, double z, float yaw,
      int health, boolean saddled) {
    hl mob = (hl) ga.a(entityName, w); // EntityList.createEntityInWorld -> EntityLiving
    mob.c(x, y, z, yaw, 0F); // setLocationAndAngles
    mob.ab = health; // EntityLiving.health
    if (saddled && mob instanceof oc) { // EntityPig
      ((oc) mob).a(true); // setSaddled
    }
    if (!w.b(mob)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  static void createAndLoginPlayer(MinecraftServer server, dp overworld, String username,
      double x, double y, double z, float yaw, float pitch, double mx, double my, double mz,
      int health, float fallDistance, int[] bedSpawn, int[][] mainSlots, int[][] armorSlots) {
    dl player = new dl(server, overworld, username, new pu(overworld)); // EntityPlayerMP
    player.a = OfficialSavesNet.create(); // playerNetServerHandler
    player.c(x, y, z, yaw, pitch); // setLocationAndAngles
    player.aS = mx;
    player.aT = my;
    player.aU = mz;
    player.ab = health;
    player.ba = true; // onGround
    SavesSeeds.writeFloat(player, lq.class, "bn", fallDistance); // fallDistance
    if (bedSpawn != null) {
      player.a(new ay(bedSpawn[0], bedSpawn[1], bedSpawn[2])); // setSpawnChunk
    }
    for (int[] s : mainSlots) {
      player.i.a[s[0]] = new fy(s[1], s[2], s[3]); // inventory.mainInventory
    }
    for (int[] s : armorSlots) {
      player.i.b[s[0]] = new fy(s[1], s[2], s[3]); // inventory.armorInventory
    }
    server.f.c(player); // playerLoggedIn
  }

  static void reloadAndLoginPlayer(MinecraftServer server, dp overworld, String username) {
    dl player = new dl(server, overworld, username, new pu(overworld));
    player.a = OfficialSavesNet.create();
    server.f.b(player); // readPlayerDataFromFile
    server.f.c(player); // playerLoggedIn
  }

  static void logoutPlayer(MinecraftServer server, String username) {
    dl player = server.f.i(username); // getPlayerEntity
    if (player == null) {
      throw new IllegalStateException("player not logged in: " + username);
    }
    server.f.e(player); // playerLoggedOut
  }
}
