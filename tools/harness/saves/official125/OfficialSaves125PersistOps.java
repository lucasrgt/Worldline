import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;

/** Extended Minecraft 1.2.5 persistence operations for the official obfuscated server JAR twin. */
final class OfficialSaves125PersistOps implements SavesPersistExt {
  private final MinecraftServer server;

  OfficialSaves125PersistOps(MinecraftServer server) {
    this.server = server;
  }

  private gp world(int dim) {
    return server.a(dim);
  }

  @Override
  public String runRegionCacheEviction(File tmpDir, int regionCount) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    sn.a(); // RegionFileCache.clearRegionFileReferences
    try {
      for (int rx = 0; rx < regionCount; rx++) {
        int cx = rx * 32;
        ph root = new ph();
        ph level = new ph();
        level.a("xPos", cx);
        level.a("zPos", 0);
        level.a("marker", rx);
        root.a("Level", level);
        DataOutputStream out = sn.c(tmpDir, cx, 0); // getChunkOutputStream
        bf.a(root, (java.io.DataOutput) out); // CompressedStreamTools.write
        out.close();
      }
      int[] probes = {0, 127, 255, 256, regionCount - 1};
      boolean ok = true;
      for (int rx : probes) {
        DataInputStream in = sn.b(tmpDir, rx * 32, 0); // getChunkInputStream
        if (in == null) {
          ok = false;
          break;
        }
        ph read = bf.a((java.io.DataInput) in); // CompressedStreamTools.read
        in.close();
        if (read.m("Level").f("marker") != rx) {
          ok = false;
        }
      }
      return "opened=" + regionCount + ":verified=" + ok;
    } finally {
      sn.a();
    }
  }

  @Override
  public void spawnExtraEntity(int dim, String entityName, double x, double y, double z,
      int variant, String extraTag) {
    gp w = world(dim);
    tv e;
    if ("Painting".equals(entityName)) {
      rz p = new rz(w); // EntityPainting
      p.b = (int) x;
      p.c = (int) y;
      p.d = (int) z;
      p.e = kh.values()[0]; // EnumArt.Kebab
      p.b(variant); // func_179_a
      e = p;
    } else if ("PrimedTnt".equals(entityName)) {
      sa tnt = new sa(w, x, y, z); // EntityTNTPrimed
      tnt.a = variant; // fuse
      e = tnt;
    } else if ("FallingSand".equals(entityName)) {
      li fs = new li(w, x, y, z, variant); // EntityFallingSand
      fs.b = Integer.parseInt(extraTag); // fallTime
      e = fs;
    } else if ("XPOrb".equals(entityName)) {
      de orb = new de(w, x, y, z, variant); // EntityXPOrb
      orb.b = Integer.parseInt(extraTag); // xpOrbAge
      e = orb;
    } else if ("ThrownPotion".equals(entityName)) {
      e = new cd(w, x, y, z, variant); // EntityPotion
    } else {
      e = kr.a(entityName, w); // EntityList.createEntityByName
      if (e == null) {
        throw new IllegalStateException("unknown 1.2.5 entity: " + entityName);
      }
      e.c(x, y, z, 0F, 0F); // setLocationAndAngles
      if (e instanceof hn && "powered".equals(extraTag)) { // EntityCreeper
        vh dw = (vh) SavesSeeds.readObject(e, tv.class, "bY"); // dataWatcher
        dw.b(17, Byte.valueOf((byte) 1));
      } else if (e instanceof eh) { // EntitySheep
        ((eh) e).d_(variant); // setFleeceColor
        ((eh) e).a("sheared".equals(extraTag)); // setSheared
      } else if (e instanceof wa) { // EntitySlime (and EntityMagmaCube)
        ((wa) e).c(variant); // setSlimeSize
      } else if (e instanceof aal) { // EntityPigZombie
        SavesSeeds.writeInt(e, aal.class, "a", variant); // angerLevel
      } else if (e instanceof ib) { // EntityWolf
        ib wolf = (ib) e;
        if (variant == 1) {
          wolf.a(extraTag); // setOwner
          wolf.b(true); // setTamed
          wolf.c(true); // func_48369_c (setSitting)
        } else if (variant == 2) {
          wolf.d(true); // setAngry
        }
      } else if (e instanceof co) { // EntityOcelot
        co cat = (co) e;
        cat.c_(variant); // func_48376_c_
        cat.a(extraTag); // setOwner
        cat.b(true); // setTamed
        ((et) cat).c(true); // setSitting
      } else if (e instanceof aq) { // EntityIronGolem
        ((aq) e).b(variant != 0); // func_48381_b
      }
    }
    if (!w.b(e)) { // spawnEntityInWorld
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  @Override
  public String inspectChunkEntities(int dim, int minCx, int maxCx, int minCz, int maxCz) {
    gp w = world(dim);
    Map<String, Integer> counts = new TreeMap<String, Integer>();
    for (int cx = minCx; cx <= maxCx; cx++) {
      for (int cz = minCz; cz <= maxCz; cz++) {
        my chunk = w.d(cx, cz); // getChunkFromChunkCoords
        for (int s = 0; s < chunk.j.length; s++) {
          List<?> list = chunk.j[s];
          for (int i = 0; i < list.size(); i++) {
            tv e = (tv) list.get(i);
            String name = kr.b(e); // EntityList.getEntityString
            if (name != null) {
              Integer prev = counts.get(name);
              counts.put(name, Integer.valueOf(prev == null ? 1 : prev.intValue() + 1));
            }
          }
        }
      }
    }
    return "types=" + counts.size() + " " + counts.toString();
  }

  @Override
  public String probeNbtAndPersistenceEdges(int dim, File tmpDir) throws IOException {
    return OfficialSaves125NbtProbeOps.probe(world(dim), tmpDir);
  }

  @Override
  public String probeMapBoundsAndSync(int dim, File tmpDir, String userA, String userB)
      throws IOException {
    gp w = world(dim);
    File probeWorld = new File(tmpDir, "maps");
    File dataDir = new File(probeWorld, "data");
    SavesMcRegionSeed.mkdirs(dataDir);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w128h16.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 128, (short) 16);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w128h130.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 128, (short) 130);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w130h128.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 130, (short) 128);
    io ms = new io(new ux(tmpDir, "maps", false)); // MapStorage(AnvilSaveHandler)
    boolean ok128x16 = ms.a(km.class, "map_w128h16") != null;
    boolean oobH = ms.a(km.class, "map_w128h130") != null;
    boolean oobW = ms.a(km.class, "map_w130h128") != null;

    km map = (km) w.a(km.class, "map_0");
    gi pA = server.h.i(userA);
    gi pB = server.h.i(userB);
    kp stack = new kp(358, 1, 0);
    boolean unregNull = map.a(stack, w, pB) == null;

    double origX = pA.bm;
    double origY = pA.bn;
    double origZ = pA.bo;
    float origYaw = pA.bs;
    double[][] outPos = {{-80.0, 0.0}, {0.0, -80.0}, {80.0, 0.0}, {0.0, 80.0}};
    for (double[] xy : outPos) {
      pA.c(xy[0], origY, xy[1]); // setPosition
      map.a(pA, stack); // func_28155_a
    }
    pA.c(origX, origY, origZ);
    pA.w = -1; // dimension
    map.a(pA, stack);
    pA.w = 0;
    map.a(pA, stack);
    map.a(stack, w, pA);
    pA.bs = 135F; // rotationYaw
    map.a(pA, stack);
    map.a(stack, w, pA);
    pA.bs = origYaw;

    map.a(pB, stack);
    map.a(pA, stack);
    map.a(stack, w, pA);

    pB.bE = true; // isDead
    map.a(pA, stack);
    pB.bE = false;

    for (int i = 0; i < 180; i++) {
      map.a(stack, w, pA);
    }
    boolean exhaustNull = true;
    for (int i = 0; i < 6; i++) {
      if (map.a(stack, w, pA) != null) {
        exhaustNull = false;
      }
    }
    map.a(10, 50, 50); // func_28153_a
    map.a(10, 30, 40);
    map.a(10, 40, 70);
    byte[] dirtyPkt = null;
    for (int i = 0; i < 25 && dirtyPkt == null; i++) {
      dirtyPkt = map.a(stack, w, pA);
    }
    boolean dirtyOk = dirtyPkt != null && dirtyPkt.length > 0;
    return "w128h16=" + ok128x16 + ":oobH=" + oobH + ":oobW=" + oobW + ":unreg_null=" + unregNull
        + ":exhaust_null=" + exhaustNull + ":dirty_ok=" + dirtyOk;
  }

  @Override
  public String probeAnvilUpgradeEdges(File tmpDir) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    aam noop = new aam() {
      @Override public void a(String s) { }
      @Override public void b(String s) { }
      @Override public void a(int p) { }
    };
    iz conv = new iz(tmpDir); // AnvilSaveConverter
    SavesUpgradeBlocksSeed.setupOnlyLevelDatOldMcr(new File(tmpDir, "onlyold"), 11L);
    boolean oldOk = conv.a("onlyold", noop);
    SavesUpgradeBlocksSeed.setupBlockedLevelDatMcr(new File(tmpDir, "blocked"), 22L);
    boolean blkOk = conv.a("blocked", noop);
    SavesUpgradeBlocksSeed.setupNoRegionDirMcr(new File(tmpDir, "noreg"), 33L);
    boolean noRegOk = conv.a("noreg", noop);
    SavesUpgradeBlocksSeed.setupRaw256BlockIdsMcr(new File(tmpDir, "raw256"), 44L);
    boolean rawConvOk = conv.a("raw256", noop);

    sn.a();
    boolean raw256Ok = rawConvOk;
    try {
      DataInputStream in = sn.b(new File(tmpDir, "raw256"), 0, 0);
      ph read = bf.a((java.io.DataInput) in);
      in.close();
      tx secs = read.m("Level").n("Sections");
      byte[][] byY = new byte[8][];
      byte[][] datByY = new byte[8][];
      for (int i = 0; i < secs.d(); i++) {
        ph s = (ph) secs.a(i);
        int sy = s.d("Y") & 0xFF;
        byY[sy] = s.k("Blocks");
        datByY[sy] = s.k("Data");
      }
      for (int id = 0; id < 256 && raw256Ok; id++) {
        int x = id & 15;
        int z = (id >> 4) & 15;
        int y = id & 127;
        int secIdx = y >> 4;
        int local = ((y & 15) << 8) | (z << 4) | x;
        int gotId = byY[secIdx] == null ? -1 : (byY[secIdx][local] & 0xFF);
        int nib = (local & 1) == 0 ? (datByY[secIdx][local >> 1] & 15)
            : ((datByY[secIdx][local >> 1] >> 4) & 15);
        if (gotId != id || nib != (id & 15)) {
          raw256Ok = false;
        }
      }
    } finally {
      sn.a();
    }
    return "onlyold=" + oldOk + ":blocked=" + blkOk + ":noreg=" + noRegOk
        + ":raw256_ok=" + raw256Ok;
  }
}
