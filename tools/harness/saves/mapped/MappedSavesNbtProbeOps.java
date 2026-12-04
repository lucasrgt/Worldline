import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.file.Files;
import net.minecraft.src.ChunkLoader;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityList;
import net.minecraft.src.MinecraftException;
import net.minecraft.src.NBTBase;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.NBTTagDouble;
import net.minecraft.src.NBTTagEnd;
import net.minecraft.src.NBTTagFloat;
import net.minecraft.src.NBTTagList;
import net.minecraft.src.NBTTagString;
import net.minecraft.src.RegionFile;
import net.minecraft.src.SaveFormatOld;
import net.minecraft.src.SaveOldDir;
import net.minecraft.src.TileEntity;
import net.minecraft.src.WorldServer;

/** Beta 1.7.3 NBT, TileEntity/Entity edge-read, SaveFormatOld, and region-boundary probes. */
final class MappedSavesNbtProbeOps {
  private static final String[] B173_TILES = {
      "Chest", "Furnace", "Sign", "MobSpawner", "Trap", "Music", "RecordPlayer", "Piston"
  };

  private MappedSavesNbtProbeOps() {
  }

  static String probe(WorldServer w, File tmpDir) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    NBTTagCompound empty = new NBTTagCompound();
    boolean defaultsOk = empty.getByte("m") == 0
        && empty.getShort("m") == 0
        && empty.getInteger("m") == 0
        && empty.getLong("m") == 0L
        && empty.getFloat("m") == 0F
        && empty.getDouble("m") == 0.0
        && "".equals(empty.getString("m"))
        && empty.getByteArray("m").length == 0
        && empty.getCompoundTag("m") != null
        && empty.getTagList("m").tagCount() == 0
        && !empty.getBoolean("m");

    ByteArrayOutputStream endBuf = new ByteArrayOutputStream();
    NBTBase.writeTag(new NBTTagEnd(), new DataOutputStream(endBuf));
    boolean endWriteOk = endBuf.size() == 1 && endBuf.toByteArray()[0] == 0;

    boolean tagEndOk = NBTBase.createTagOfType((byte) 0) instanceof NBTTagEnd;
    boolean tagUnknownNull = NBTBase.createTagOfType((byte) 99) == null;
    byte[] listOfEnd = {10, 0, 0, 9, 0, 1, 'L', 0, 0, 0, 0, 1, 0};
    NBTBase readEndList = NBTBase.readTag(new DataInputStream(new ByteArrayInputStream(listOfEnd)));
    byte[] badTagStream = {99, 0, 1, 'X'};
    boolean badStreamOk = false;
    try {
      NBTBase.readTag(new DataInputStream(new ByteArrayInputStream(badTagStream)));
    } catch (NullPointerException expected) {
      badStreamOk = true;
    }

    int tagNameCount = 0;
    byte[] allTypes = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 99};
    for (byte t : allTypes) {
      byte[] rawList = {10, 0, 0, 9, 0, 1, 'T', t, 0, 0, 0, 0, 0};
      NBTTagCompound c = (NBTTagCompound) NBTBase.readTag(
          new DataInputStream(new ByteArrayInputStream(rawList)));
      String s = c.getTagList("T").toString();
      if (s.contains("entries of type ")) {
        tagNameCount++;
      }
    }

    boolean nullStrErr = false;
    try {
      new NBTTagString(null);
    } catch (IllegalArgumentException expected) {
      nullStrErr = true;
    }

    File createdDir = new File(tmpDir, "missing_saves_dir");
    new SaveFormatOld(createdDir);
    boolean dirCreated = createdDir.isDirectory();

    boolean chunkFileZero;
    try {
      Class<?> cfCls = Class.forName("net.minecraft.src.ChunkFile");
      Constructor<?> cfCtor = cfCls.getDeclaredConstructor(File.class);
      cfCtor.setAccessible(true);
      Object nonMatch = cfCtor.newInstance(new File(tmpDir, "not-a-chunk.txt"));
      Method mB = cfCls.getDeclaredMethod("func_22205_b");
      Method mC = cfCls.getDeclaredMethod("func_22204_c");
      mB.setAccessible(true);
      mC.setAccessible(true);
      chunkFileZero = ((Integer) mB.invoke(nonMatch)).intValue() == 0
          && ((Integer) mC.invoke(nonMatch)).intValue() == 0;
    } catch (Exception e) {
      throw new IllegalStateException("ChunkFile probe failed", e);
    }

    // ChunkLoader unknown Entity/TileEntity null guards + entity edge reads.
    NBTTagCompound chunkTag = buildEdgeChunkTag();
    ChunkLoader.loadChunkIntoWorldFromCompound(w, chunkTag);

    int teEmptyOk = 0;
    int teWrongCaught = 0;
    for (String tid : B173_TILES) {
      NBTTagCompound tc = new NBTTagCompound();
      tc.setString("id", tid);
      if (TileEntity.createAndLoadEntity(tc) != null) {
        teEmptyOk++;
      }
      NBTTagCompound bad = new NBTTagCompound();
      bad.setString("id", tid);
      bad.setString("x", "wrong");
      try {
        TileEntity.createAndLoadEntity(bad);
      } catch (ClassCastException expected) {
        teWrongCaught++;
      }
    }

    // Entity missing/out-of-range NBT read guards (motion > 10, bad painting motive, item id=0).
    NBTTagCompound bigVel = entityBaseTag("Pig", 99.0, -99.0, 50.0);
    Entity clampedPig = EntityList.createEntityFromNBT(bigVel, w);
    boolean motionClamped = clampedPig != null && clampedPig.motionX == 0.0;

    NBTTagCompound badPaint = entityBaseTag("Painting", 0.0, 0.0, 0.0);
    badPaint.setString("Motive", "NoSuchMotive");
    boolean paintOk = EntityList.createEntityFromNBT(badPaint, w) != null;

    NBTTagCompound badItem = entityBaseTag("Item", 0.0, 0.0, 0.0);
    boolean itemOk = EntityList.createEntityFromNBT(badItem, w) != null;

    // level.dat recovery edge matrix + truncated session.lock + truncated region headers.
    File badLevel = new File(tmpDir, "badlevel");
    SavesMcRegionSeed.mkdirs(badLevel);
    Files.write(new File(badLevel, "level.dat").toPath(), new byte[0]);
    Files.write(new File(badLevel, "level.dat_old").toPath(), new byte[] {1, 2, 3});
    boolean bothCorruptNull = new SaveFormatOld(tmpDir).getWorldInfo("badlevel") == null;

    SaveOldDir lockSh = new SaveOldDir(tmpDir, "trunclock", false);
    Files.write(new File(new File(tmpDir, "trunclock"), "session.lock").toPath(), new byte[] {1});
    boolean truncLockErr = false;
    try {
      lockSh.func_22091_b();
    } catch (MinecraftException expected) {
      truncLockErr = true;
    }

    File regDir = new File(tmpDir, "truncreg");
    SavesUpgradeBlocksSeed.writeTruncatedRegionFixtures(regDir, ".mcr");
    int truncOob = 0;
    for (String fn : new String[] {"empty.mcr", "short100.mcr", "short5000.mcr", "badtail.mcr"}) {
      try {
        RegionFile rf = new RegionFile(new File(regDir, fn));
        rf.getChunkDataInputStream(0, 0);
        rf.close();
      } catch (IndexOutOfBoundsException expected) {
        truncOob++;
      }
    }

    boolean ok = defaultsOk && endWriteOk && tagEndOk && tagUnknownNull && readEndList != null
        && badStreamOk && tagNameCount == allTypes.length && nullStrErr && dirCreated
        && chunkFileZero && teEmptyOk == B173_TILES.length && teWrongCaught == B173_TILES.length
        && motionClamped && paintOk && itemOk && bothCorruptNull && truncLockErr && truncOob == 1;
    return "ok=" + ok + ":tagNames=" + tagNameCount + ":teEmpty=" + teEmptyOk
        + ":teWrong=" + teWrongCaught + ":clamped=" + motionClamped + ":truncLock=" + truncLockErr
        + ":truncOob=" + truncOob;
  }

  private static NBTTagCompound buildEdgeChunkTag() {
    NBTTagCompound level = new NBTTagCompound();
    level.setInteger("xPos", 40);
    level.setInteger("zPos", 40);
    level.setByteArray("Blocks", new byte[32768]);
    level.setByteArray("Data", new byte[16384]);
    level.setByteArray("SkyLight", new byte[16384]);
    level.setByteArray("BlockLight", new byte[16384]);
    level.setByteArray("HeightMap", new byte[256]);
    NBTTagList entities = new NBTTagList();
    NBTTagCompound unkEnt = new NBTTagCompound();
    unkEnt.setString("id", "UnknownEntity");
    entities.setTag(unkEnt);
    level.setTag("Entities", entities);
    NBTTagList tiles = new NBTTagList();
    NBTTagCompound unkTe = new NBTTagCompound();
    unkTe.setString("id", "UnknownTile");
    tiles.setTag(unkTe);
    NBTTagCompound badSlotChest = new NBTTagCompound();
    badSlotChest.setString("id", "Chest");
    badSlotChest.setInteger("x", 640);
    badSlotChest.setInteger("y", 64);
    badSlotChest.setInteger("z", 640);
    NBTTagList items = new NBTTagList();
    NBTTagCompound oobSlot = new NBTTagCompound();
    oobSlot.setByte("Slot", (byte) 99);
    oobSlot.setShort("id", (short) 1);
    oobSlot.setByte("Count", (byte) 1);
    items.setTag(oobSlot);
    badSlotChest.setTag("Items", items);
    tiles.setTag(badSlotChest);
    level.setTag("TileEntities", tiles);
    return level;
  }

  private static NBTTagCompound entityBaseTag(String id, double mx, double my, double mz) {
    NBTTagCompound tag = new NBTTagCompound();
    tag.setString("id", id);
    NBTTagList pos = new NBTTagList();
    pos.setTag(new NBTTagDouble(0.0));
    pos.setTag(new NBTTagDouble(64.0));
    pos.setTag(new NBTTagDouble(0.0));
    tag.setTag("Pos", pos);
    NBTTagList mot = new NBTTagList();
    mot.setTag(new NBTTagDouble(mx));
    mot.setTag(new NBTTagDouble(my));
    mot.setTag(new NBTTagDouble(mz));
    tag.setTag("Motion", mot);
    NBTTagList rot = new NBTTagList();
    rot.setTag(new NBTTagFloat(0F));
    rot.setTag(new NBTTagFloat(0F));
    tag.setTag("Rotation", rot);
    return tag;
  }
}
