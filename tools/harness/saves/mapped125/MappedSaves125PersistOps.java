import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.src.AnvilSaveConverter;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.Chunk;
import net.minecraft.src.CompressedStreamTools;
import net.minecraft.src.DataWatcher;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityCreeper;
import net.minecraft.src.EntityFallingSand;
import net.minecraft.src.EntityIronGolem;
import net.minecraft.src.EntityList;
import net.minecraft.src.EntityOcelot;
import net.minecraft.src.EntityPainting;
import net.minecraft.src.EntityPigZombie;
import net.minecraft.src.EntityPlayerMP;
import net.minecraft.src.EntityPotion;
import net.minecraft.src.EntitySheep;
import net.minecraft.src.EntitySlime;
import net.minecraft.src.EntityTNTPrimed;
import net.minecraft.src.EntityTameable;
import net.minecraft.src.EntityWolf;
import net.minecraft.src.EntityXPOrb;
import net.minecraft.src.EnumArt;
import net.minecraft.src.IProgressUpdate;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MapData;
import net.minecraft.src.MapStorage;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.NBTTagList;
import net.minecraft.src.RegionFileCache;
import net.minecraft.src.WorldServer;

/** Extended Minecraft 1.2.5 persistence operations for the RetroMCP-mapped save twin. */
final class MappedSaves125PersistOps implements SavesPersistExt {
  private final MinecraftServer server;

  MappedSaves125PersistOps(MinecraftServer server) {
    this.server = server;
  }

  private WorldServer world(int dim) {
    return server.getWorldManager(dim);
  }

  @Override
  public String runRegionCacheEviction(File tmpDir, int regionCount) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    RegionFileCache.clearRegionFileReferences();
    try {
      for (int rx = 0; rx < regionCount; rx++) {
        int cx = rx * 32;
        NBTTagCompound root = new NBTTagCompound();
        NBTTagCompound level = new NBTTagCompound();
        level.setInteger("xPos", cx);
        level.setInteger("zPos", 0);
        level.setInteger("marker", rx);
        root.setTag("Level", level);
        DataOutputStream out = RegionFileCache.getChunkOutputStream(tmpDir, cx, 0);
        CompressedStreamTools.write(root, out);
        out.close();
      }
      int[] probes = {0, 127, 255, 256, regionCount - 1};
      boolean ok = true;
      for (int rx : probes) {
        DataInputStream in = RegionFileCache.getChunkInputStream(tmpDir, rx * 32, 0);
        if (in == null) {
          ok = false;
          break;
        }
        NBTTagCompound read = CompressedStreamTools.read(in);
        in.close();
        if (read.getCompoundTag("Level").getInteger("marker") != rx) {
          ok = false;
        }
      }
      return "opened=" + regionCount + ":verified=" + ok;
    } finally {
      RegionFileCache.clearRegionFileReferences();
    }
  }

  @Override
  public void spawnExtraEntity(int dim, String entityName, double x, double y, double z,
      int variant, String extraTag) {
    WorldServer w = world(dim);
    Entity e;
    if ("Painting".equals(entityName)) {
      EntityPainting p = new EntityPainting(w);
      p.xPosition = (int) x;
      p.yPosition = (int) y;
      p.zPosition = (int) z;
      p.art = EnumArt.values()[0];
      p.func_179_a(variant);
      e = p;
    } else if ("PrimedTnt".equals(entityName)) {
      EntityTNTPrimed tnt = new EntityTNTPrimed(w, x, y, z);
      tnt.fuse = variant;
      e = tnt;
    } else if ("FallingSand".equals(entityName)) {
      EntityFallingSand fs = new EntityFallingSand(w, x, y, z, variant);
      fs.fallTime = Integer.parseInt(extraTag);
      e = fs;
    } else if ("XPOrb".equals(entityName)) {
      EntityXPOrb orb = new EntityXPOrb(w, x, y, z, variant);
      orb.xpOrbAge = Integer.parseInt(extraTag);
      e = orb;
    } else if ("ThrownPotion".equals(entityName)) {
      e = new EntityPotion(w, x, y, z, variant);
    } else {
      e = EntityList.createEntityByName(entityName, w);
      if (e == null) {
        throw new IllegalStateException("unknown 1.2.5 entity: " + entityName);
      }
      e.setLocationAndAngles(x, y, z, 0F, 0F);
      if (e instanceof EntityCreeper && "powered".equals(extraTag)) {
        DataWatcher dw = (DataWatcher) SavesSeeds.readObject(e, Entity.class, "dataWatcher");
        dw.updateObject(17, Byte.valueOf((byte) 1));
      } else if (e instanceof EntitySheep) {
        ((EntitySheep) e).setFleeceColor(variant);
        ((EntitySheep) e).setSheared("sheared".equals(extraTag));
      } else if (e instanceof EntitySlime) {
        ((EntitySlime) e).setSlimeSize(variant);
      } else if (e instanceof EntityPigZombie) {
        SavesSeeds.writeInt(e, EntityPigZombie.class, "angerLevel", variant);
      } else if (e instanceof EntityWolf) {
        EntityWolf wolf = (EntityWolf) e;
        if (variant == 1) {
          wolf.setOwner(extraTag);
          wolf.setTamed(true);
          wolf.func_48369_c(true);
        } else if (variant == 2) {
          wolf.setAngry(true);
        }
      } else if (e instanceof EntityOcelot) {
        EntityOcelot cat = (EntityOcelot) e;
        cat.func_48376_c_(variant);
        cat.setOwner(extraTag);
        cat.setTamed(true);
        ((EntityTameable) cat).func_48369_c(true);
      } else if (e instanceof EntityIronGolem) {
        ((EntityIronGolem) e).func_48381_b(variant != 0);
      }
    }
    if (!w.spawnEntityInWorld(e)) {
      throw new IllegalStateException("failed to spawn " + entityName);
    }
  }

  @Override
  public String inspectChunkEntities(int dim, int minCx, int maxCx, int minCz, int maxCz) {
    WorldServer w = world(dim);
    Map<String, Integer> counts = new TreeMap<String, Integer>();
    for (int cx = minCx; cx <= maxCx; cx++) {
      for (int cz = minCz; cz <= maxCz; cz++) {
        Chunk chunk = w.getChunkFromChunkCoords(cx, cz);
        for (int s = 0; s < chunk.entityLists.length; s++) {
          List<?> list = chunk.entityLists[s];
          for (int i = 0; i < list.size(); i++) {
            Entity e = (Entity) list.get(i);
            String name = EntityList.getEntityString(e);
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
    return MappedSaves125NbtProbeOps.probe(world(dim), tmpDir);
  }

  @Override
  public String probeMapBoundsAndSync(int dim, File tmpDir, String userA, String userB)
      throws IOException {
    WorldServer w = world(dim);
    File probeWorld = new File(tmpDir, "maps");
    File dataDir = new File(probeWorld, "data");
    SavesMcRegionSeed.mkdirs(dataDir);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w128h16.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 128, (short) 16);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w128h130.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 128, (short) 130);
    SavesCorruptRegionSeed.writeEdgeMapFile(new File(dataDir, "map_w130h128.dat"),
        (byte) 0, 0, 0, (byte) 0, (short) 130, (short) 128);
    MapStorage ms = new MapStorage(new AnvilSaveHandler(tmpDir, "maps", false));
    boolean ok128x16 = ms.loadData(MapData.class, "map_w128h16") != null;
    boolean oobH = ms.loadData(MapData.class, "map_w128h130") != null;
    boolean oobW = ms.loadData(MapData.class, "map_w130h128") != null;

    MapData map = (MapData) w.loadItemData(MapData.class, "map_0");
    EntityPlayerMP pA = server.configManager.getPlayerEntity(userA);
    EntityPlayerMP pB = server.configManager.getPlayerEntity(userB);
    ItemStack stack = new ItemStack(358, 1, 0);
    boolean unregNull = map.func_28154_a(stack, w, pB) == null;

    double origX = pA.posX;
    double origY = pA.posY;
    double origZ = pA.posZ;
    float origYaw = pA.rotationYaw;
    double[][] outPos = {{-80.0, 0.0}, {0.0, -80.0}, {80.0, 0.0}, {0.0, 80.0}};
    for (double[] xy : outPos) {
      pA.setPosition(xy[0], origY, xy[1]);
      map.func_28155_a(pA, stack);
    }
    pA.setPosition(origX, origY, origZ);
    pA.dimension = -1;
    map.func_28155_a(pA, stack);
    pA.dimension = 0;
    map.func_28155_a(pA, stack);
    map.func_28154_a(stack, w, pA);
    pA.rotationYaw = 135F;
    map.func_28155_a(pA, stack);
    map.func_28154_a(stack, w, pA);
    pA.rotationYaw = origYaw;

    map.func_28155_a(pB, stack);
    map.func_28155_a(pA, stack);
    map.func_28154_a(stack, w, pA);

    pB.isDead = true;
    map.func_28155_a(pA, stack);
    pB.isDead = false;

    for (int i = 0; i < 180; i++) {
      map.func_28154_a(stack, w, pA);
    }
    boolean exhaustNull = true;
    for (int i = 0; i < 6; i++) {
      if (map.func_28154_a(stack, w, pA) != null) {
        exhaustNull = false;
      }
    }
    map.func_28153_a(10, 50, 50);
    map.func_28153_a(10, 30, 40);
    map.func_28153_a(10, 40, 70);
    byte[] dirtyPkt = null;
    for (int i = 0; i < 25 && dirtyPkt == null; i++) {
      dirtyPkt = map.func_28154_a(stack, w, pA);
    }
    boolean dirtyOk = dirtyPkt != null && dirtyPkt.length > 0;
    return "w128h16=" + ok128x16 + ":oobH=" + oobH + ":oobW=" + oobW + ":unreg_null=" + unregNull
        + ":exhaust_null=" + exhaustNull + ":dirty_ok=" + dirtyOk;
  }

  @Override
  public String probeAnvilUpgradeEdges(File tmpDir) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    IProgressUpdate noop = new IProgressUpdate() {
      @Override public void displaySavingString(String s) { }
      @Override public void displayLoadingString(String s) { }
      @Override public void setLoadingProgress(int p) { }
    };
    AnvilSaveConverter conv = new AnvilSaveConverter(tmpDir);
    SavesUpgradeBlocksSeed.setupOnlyLevelDatOldMcr(new File(tmpDir, "onlyold"), 11L);
    boolean oldOk = conv.convertMapFormat("onlyold", noop);
    SavesUpgradeBlocksSeed.setupBlockedLevelDatMcr(new File(tmpDir, "blocked"), 22L);
    boolean blkOk = conv.convertMapFormat("blocked", noop);
    SavesUpgradeBlocksSeed.setupNoRegionDirMcr(new File(tmpDir, "noreg"), 33L);
    boolean noRegOk = conv.convertMapFormat("noreg", noop);
    SavesUpgradeBlocksSeed.setupRaw256BlockIdsMcr(new File(tmpDir, "raw256"), 44L);
    boolean rawConvOk = conv.convertMapFormat("raw256", noop);

    RegionFileCache.clearRegionFileReferences();
    boolean raw256Ok = rawConvOk;
    try {
      DataInputStream in = RegionFileCache.getChunkInputStream(new File(tmpDir, "raw256"), 0, 0);
      NBTTagCompound read = CompressedStreamTools.read(in);
      in.close();
      NBTTagList secs = read.getCompoundTag("Level").getTagList("Sections");
      byte[][] byY = new byte[8][];
      byte[][] datByY = new byte[8][];
      for (int i = 0; i < secs.tagCount(); i++) {
        NBTTagCompound s = (NBTTagCompound) secs.tagAt(i);
        int sy = s.getByte("Y") & 0xFF;
        byY[sy] = s.getByteArray("Blocks");
        datByY[sy] = s.getByteArray("Data");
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
      RegionFileCache.clearRegionFileReferences();
    }
    return "onlyold=" + oldOk + ":blocked=" + blkOk + ":noreg=" + noRegOk
        + ":raw256_ok=" + raw256Ok;
  }
}
