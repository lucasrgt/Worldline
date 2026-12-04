import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;

/** Extended Beta 1.7.3 persistence operations for the official obfuscated server JAR twin. */
final class OfficialSavesPersistOps implements SavesPersistExt {
  private final MinecraftServer server;

  OfficialSavesPersistOps(MinecraftServer server) {
    this.server = server;
  }

  private dp world(int dim) {
    return server.a(dim);
  }

  @Override
  public String runRegionCacheEviction(File tmpDir, int regionCount) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    kq.a(); // RegionFileCache.func_22122_a
    try {
      for (int rx = 0; rx < regionCount; rx++) {
        int cx = rx * 32;
        iq root = new iq();
        iq level = new iq();
        level.a("xPos", cx);
        level.a("zPos", 0);
        level.a("marker", rx);
        root.a("Level", level);
        DataOutputStream out = kq.d(tmpDir, cx, 0);
        ag.a(root, (java.io.DataOutput) out); // CompressedStreamTools.func_771_a
        out.close();
      }
      int[] probes = {0, 127, 255, 256, regionCount - 1};
      boolean ok = true;
      for (int rx : probes) {
        DataInputStream in = kq.c(tmpDir, rx * 32, 0);
        if (in == null) {
          ok = false;
          break;
        }
        iq read = ag.a((java.io.DataInput) in); // CompressedStreamTools.func_774_a
        in.close();
        if (read.k("Level").e("marker") != rx) {
          ok = false;
        }
      }
      return "opened=" + regionCount + ":verified=" + ok;
    } finally {
      kq.a();
    }
  }

  @Override
  public void spawnExtraEntity(int dim, String entityName, double x, double y, double z,
      int variant, String extraTag) {
    dp w = world(dim);
    lq e;
    if ("Painting".equals(entityName)) {
      kf p = new kf(w); // EntityPainting
      p.b = (int) x;
      p.c = (int) y;
      p.d = (int) z;
      p.e = fr.values()[0]; // EnumArt.Kebab
      p.b(variant); // func_179_a
      e = p;
    } else if ("PrimedTnt".equals(entityName)) {
      kg tnt = new kg(w, x, y, z); // EntityTNTPrimed
      tnt.a = variant; // fuse
      e = tnt;
    } else if ("FallingSand".equals(entityName)) {
      gl fs = new gl(w, x, y, z, variant); // EntityFallingSand
      fs.b = Integer.parseInt(extraTag); // fallTime
      e = fs;
    } else {
      e = ga.a(entityName, w); // EntityList.createEntityInWorld
      if (e == null) {
        throw new IllegalStateException("unknown b1.7.3 entity: " + entityName);
      }
      e.c(x, y, z, 0F, 0F); // setLocationAndAngles
      if (e instanceof ec && "powered".equals(extraTag)) {
        mo dw = (mo) SavesSeeds.readObject(e, lq.class, "bE"); // dataWatcher
        dw.b(17, Byte.valueOf((byte) 1));
      } else if (e instanceof ce) { // EntitySheep
        ((ce) e).b_(variant); // setFleeceColor
        ((ce) e).a("sheared".equals(extraTag)); // setSheared
      } else if (e instanceof nb) { // EntitySlime
        ((nb) e).e(variant); // setSlimeSize
      } else if (e instanceof pi) { // EntityPigZombie
        SavesSeeds.writeInt(e, pi.class, "a", variant); // angerLevel
      } else if (e instanceof eh) { // EntityWolf
        eh wolf = (eh) e;
        if (variant == 1) {
          wolf.a(extraTag); // setOwner
          wolf.d(true); // setIsTamed
          wolf.b(true); // setIsSitting
        } else if (variant == 2) {
          wolf.c(true); // setIsAngry
        }
      }
    }
    if (!w.b(e)) { // entityJoinedWorld
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  @Override
  public String inspectChunkEntities(int dim, int minCx, int maxCx, int minCz, int maxCz) {
    dp w = world(dim);
    Map<String, Integer> counts = new TreeMap<String, Integer>();
    for (int cx = minCx; cx <= maxCx; cx++) {
      for (int cz = minCz; cz <= maxCz; cz++) {
        hi chunk = w.c(cx, cz); // getChunkFromChunkCoords
        for (int s = 0; s < chunk.m.length; s++) {
          List<?> list = chunk.m[s];
          for (int i = 0; i < list.size(); i++) {
            lq e = (lq) list.get(i);
            String name = ga.b(e); // EntityList.getEntityString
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
    return OfficialSavesNbtProbeOps.probe(world(dim), tmpDir);
  }

  @Override
  public String probeMapBoundsAndSync(int dim, File tmpDir, String userA, String userB)
      throws IOException {
    dp w = world(dim);
    File probeWorld = new File(tmpDir, "maps");
    File dataDir = new File(probeWorld, "data");
    SavesMcRegionSeed.mkdirs(dataDir);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w128h16.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 128, (short) 16);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w128h130.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 128, (short) 130);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w130h128.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 130, (short) 128);
    es ms = new es(new ie(tmpDir, "maps", false)); // MapStorage(SaveOldDir)
    boolean ok128x16 = ms.a(fv.class, "map_w128h16") != null;
    boolean oobH = ms.a(fv.class, "map_w128h130") != null;
    boolean oobW = ms.a(fv.class, "map_w130h128") != null;

    fv map = (fv) w.a(fv.class, "map_0"); // loadItemData
    dl pA = server.f.i(userA);
    dl pB = server.f.i(userB);
    fy stack = new fy(358, 1, 0);
    boolean unregNull = map.a(stack, w, pB) == null;

    double origX = pA.aP;
    double origY = pA.aQ;
    double origZ = pA.aR;
    float origYaw = pA.aV;
    double[][] outPos = {{-80.0, 0.0}, {0.0, -80.0}, {80.0, 0.0}, {0.0, 80.0}};
    for (double[] xy : outPos) {
      pA.c(xy[0], origY, xy[1]); // setPosition
      map.a(pA, stack); // func_28155_a
    }
    pA.c(origX, origY, origZ);
    pA.s = -1; // dimension
    map.a(pA, stack);
    pA.s = 0;
    map.a(pA, stack);
    map.a(stack, w, pA);
    pA.aV = 135F; // rotationYaw
    map.a(pA, stack);
    map.a(stack, w, pA);
    pA.aV = origYaw;

    map.a(pB, stack);
    map.a(pA, stack);
    map.a(stack, w, pA);

    pB.bh = true; // isDead
    map.a(pA, stack);
    pB.bh = false;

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
}
