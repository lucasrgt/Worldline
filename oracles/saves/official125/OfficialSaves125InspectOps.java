import net.minecraft.server.MinecraftServer;

/** Read-only state inspection helpers for the official obfuscated Minecraft 1.2.5 server twin. */
final class OfficialSaves125InspectOps {
  private OfficialSaves125InspectOps() {
  }

  static String inspectPlayer(MinecraftServer server, String username) {
    gi p = server.h.i(username);
    if (p == null) {
      return "missing";
    }
    boolean sleeping = SavesSeeds.readBoolean(p, ih.class, "E");
    int sleepTimer = SavesSeeds.readInt(p, ih.class, "a");
    int fire = SavesSeeds.readInt(p, tv.class, "c");
    cf bed = p.ab();
    String bedStr = bed == null ? "none" : bed.a + "," + bed.b + "," + bed.c;
    return "dim=" + p.w + " health=" + p.aD() + " fire=" + fire
        + " air=" + p.ba() + " sleeping=" + sleeping + " sleepTimer=" + sleepTimer
        + " bed=" + bedStr + " xp=" + p.M + ":" + p.N
        + " food=" + p.af().a()
        + " gt=" + p.c.a();
  }

  static String inspectMap(gp w, String mapName) {
    km data = (km) w.a(km.class, mapName);
    if (data == null) {
      return "null";
    }
    return "dim=" + data.d + " x=" + data.b + " z=" + data.c
        + " scale=" + data.e + " fnv=" + SavesSeeds.fnv32(data.f);
  }

  static String inspectTileEntity(gp w, int x, int y, int z) {
    qj te = w.b(x, y, z);
    if (te == null) {
      return "null";
    }
    if (te instanceof aav) {
      String[] t = ((aav) te).a;
      return "Sign[" + t[0] + "|" + t[1] + "|" + t[2] + "|" + t[3] + "]";
    }
    if (te instanceof lh) {
      return "Chest[" + formatInventory((ni) te) + "]";
    }
    if (te instanceof bm) {
      return "Trap[" + formatInventory((ni) te) + "]";
    }
    if (te instanceof tr) {
      tr f = (tr) te;
      return "Furnace[burn=" + f.a + " cur=" + f.b + " cook=" + f.c
          + " slots=" + formatInventory(f) + "]";
    }
    if (te instanceof uu) {
      uu n = (uu) te;
      return "Note[" + n.a + ":" + n.b + "]";
    }
    if (te instanceof fi) {
      return "RecordPlayer[" + ((fi) te).a + "]";
    }
    if (te instanceof dx) {
      dx s = (dx) te;
      String mob = (String) SavesSeeds.readObject(s, dx.class, "d");
      return "MobSpawner[" + mob + ":" + s.a + "]";
    }
    if (te instanceof vt) {
      vt p = (vt) te;
      float prog = SavesSeeds.readFloat(p, vt.class, "g");
      return "Piston[" + p.c() + ":" + p.k() + ":" + p.f() + ":" + p.e() + ":" + prog + "]";
    }
    if (te instanceof aay) {
      aay b = (aay) te;
      return "Cauldron[brew=" + b.i() + " slots=" + formatInventory(b) + "]";
    }
    if (te instanceof db) {
      return "EnchantTable[" + te.l + "," + te.m + "," + te.n + "]";
    }
    if (te instanceof da) {
      return "Airportal[" + te.l + "," + te.m + "," + te.n + "]";
    }
    return te.getClass().getSimpleName();
  }

  private static String formatInventory(ni inv) {
    StringBuilder sb = new StringBuilder();
    for (int i = 0; i < inv.c(); i++) {
      kp s = inv.g_(i);
      if (s != null) {
        if (sb.length() > 0) {
          sb.append(',');
        }
        sb.append(i).append(':').append(s.c).append('x').append(s.a).append('@').append(s.h());
        tx ench = s.p();
        if (ench != null && ench.d() > 0) {
          sb.append('{');
          for (int j = 0; j < ench.d(); j++) {
            ph tag = (ph) ench.a(j);
            if (j > 0) {
              sb.append(';');
            }
            sb.append(tag.e("id")).append(':').append(tag.e("lvl"));
          }
          sb.append('}');
        }
      }
    }
    return sb.toString();
  }
}
