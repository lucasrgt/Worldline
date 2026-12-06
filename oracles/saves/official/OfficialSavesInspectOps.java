import net.minecraft.server.MinecraftServer;

/** Read-only state inspection helpers for the untouched official obfuscated server JAR twin. */
final class OfficialSavesInspectOps {
  private OfficialSavesInspectOps() {
  }

  static String inspectPlayer(MinecraftServer server, String username) {
    dl p = server.f.i(username); // getPlayerEntity
    if (p == null) {
      return "missing";
    }
    boolean sleeping = SavesSeeds.readBoolean(p, em.class, "z"); // sleeping
    int sleepTimer = SavesSeeds.readInt(p, em.class, "a"); // sleepTimer
    ay bed = p.N(); // getSpawnChunk
    String bedStr = bed == null ? "none" : bed.a + "," + bed.b + "," + bed.c;
    return "dim=" + p.s + " health=" + p.ab + " fire=" + p.by + " air=" + p.bC
        + " sleeping=" + sleeping + " sleepTimer=" + sleepTimer + " bed=" + bedStr;
  }

  static String inspectMap(dp w, String mapName) {
    fv data = (fv) w.a(fv.class, mapName); // MapData
    if (data == null) {
      return "null";
    }
    return "dim=" + data.d + " x=" + data.b + " z=" + data.c
        + " scale=" + data.e + " fnv=" + SavesSeeds.fnv32(data.f);
  }

  static String inspectTileEntity(dp w, int x, int y, int z) {
    jh te = w.b(x, y, z); // getBlockTileEntity
    if (te == null) {
      return "null";
    }
    if (te instanceof pq) { // TileEntitySign
      String[] t = ((pq) te).a;
      return "Sign[" + t[0] + "|" + t[1] + "|" + t[2] + "|" + t[3] + "]";
    }
    if (te instanceof gk) { // TileEntityChest
      return "Chest[" + formatInventory((hp) te) + "]";
    }
    if (te instanceof ak) { // TileEntityDispenser
      return "Trap[" + formatInventory((hp) te) + "]";
    }
    if (te instanceof ln) { // TileEntityFurnace
      ln f = (ln) te;
      return "Furnace[burn=" + f.a + " cur=" + f.b + " cook=" + f.c
          + " slots=" + formatInventory(f) + "]";
    }
    if (te instanceof mf) { // TileEntityNote
      mf n = (mf) te;
      return "Note[" + n.a + ":" + n.b + "]";
    }
    if (te instanceof cr) { // TileEntityRecordPlayer
      return "RecordPlayer[" + ((cr) te).a + "]";
    }
    if (te instanceof bx) { // TileEntityMobSpawner
      bx s = (bx) te;
      String mob = (String) SavesSeeds.readObject(s, bx.class, "i"); // mobID
      return "MobSpawner[" + mob + ":" + s.a + "]";
    }
    if (te instanceof mu) { // TileEntityPiston
      mu p = (mu) te;
      float prog = SavesSeeds.readFloat(p, mu.class, "l"); // lastProgress
      return "Piston[" + p.a() + ":" + p.e() + ":" + p.d() + ":" + p.c() + ":" + prog + "]";
    }
    return te.getClass().getSimpleName();
  }

  private static String formatInventory(hp inv) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < inv.a(); i++) {
      fy s = inv.d_(i);
      if (s != null) {
        if (sb.length() > 0) {
          sb.append(',');
        }
        sb.append(i).append(':').append(s.c).append('x').append(s.a).append('@').append(s.h());
      }
    }
    return sb.toString();
  }
}
