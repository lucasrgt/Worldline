import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import net.minecraft.src.AnvilChunkLoader;
import net.minecraft.src.AnvilSaveHandler;
import net.minecraft.src.Chunk;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityList;
import net.minecraft.src.ExtendedBlockStorage;
import net.minecraft.src.ItemStack;
import net.minecraft.src.MinecraftException;
import net.minecraft.src.NBTBase;
import net.minecraft.src.NBTTagByte;
import net.minecraft.src.NBTTagByteArray;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.NBTTagDouble;
import net.minecraft.src.NBTTagEnd;
import net.minecraft.src.NBTTagFloat;
import net.minecraft.src.NBTTagInt;
import net.minecraft.src.NBTTagIntArray;
import net.minecraft.src.NBTTagList;
import net.minecraft.src.NBTTagLong;
import net.minecraft.src.NBTTagShort;
import net.minecraft.src.NBTTagString;
import net.minecraft.src.NibbleArray;
import net.minecraft.src.RegionFile;
import net.minecraft.src.RegionFileCache;
import net.minecraft.src.SaveFormatOld;
import net.minecraft.src.ThreadedFileIOBase;
import net.minecraft.src.TileEntity;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldServer;

/** Minecraft 1.2.5 NBT equality, missing/wrong-type TileEntity/Entity, and Anvil edge probes. */
final class MappedSaves125NbtProbeOps {
  private static final String[] MC125_TILES = {
      "Chest", "Furnace", "Sign", "MobSpawner", "Trap", "Music", "RecordPlayer", "Piston",
      "Cauldron", "EnchantTable", "Airportal"
  };

  private MappedSaves125NbtProbeOps() {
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
        && empty.func_48445_l("m").length == 0
        && empty.getCompoundTag("m") != null
        && empty.getTagList("m").tagCount() == 0
        && !empty.getBoolean("m");

    ByteArrayOutputStream endBuf = new ByteArrayOutputStream();
    NBTBase.writeNamedTag(new NBTTagEnd(), new DataOutputStream(endBuf));
    boolean endWriteOk = endBuf.size() == 1 && endBuf.toByteArray()[0] == 0;
    boolean tagEndOk = NBTBase.newTag((byte) 0, "e") instanceof NBTTagEnd;
    boolean tagUnknownNull = NBTBase.newTag((byte) 99, "u") == null;
    byte[] listOfEnd = {10, 0, 0, 9, 0, 1, 'L', 0, 0, 0, 0, 1, 0};
    NBTBase readEndList = NBTBase.readNamedTag(
        new DataInputStream(new ByteArrayInputStream(listOfEnd)));
    byte[] badTagStream = {99, 0, 1, 'X'};
    boolean badStreamOk = false;
    try {
      NBTBase.readNamedTag(new DataInputStream(new ByteArrayInputStream(badTagStream)));
    } catch (NullPointerException expected) {
      badStreamOk = true;
    }

    int tagNameCount = 0;
    byte[] allTypes = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 99};
    for (byte t : allTypes) {
      byte[] rawList = {10, 0, 0, 9, 0, 1, 'T', t, 0, 0, 0, 0, 0};
      NBTTagCompound c = (NBTTagCompound) NBTBase.readNamedTag(
          new DataInputStream(new ByteArrayInputStream(rawList)));
      if (c.getTagList("T").toString().contains("entries of type ")) {
        tagNameCount++;
      }
    }

    boolean nullStrErr = false;
    try {
      new NBTTagString("k", null);
    } catch (IllegalArgumentException expected) {
      nullStrErr = true;
    }

    boolean eqOk = probeAllTagEquals();

    File createdDir = new File(tmpDir, "missing_saves_dir");
    new SaveFormatOld(createdDir);
    boolean dirCreated = createdDir.isDirectory();

    File noGenDir = new File(tmpDir, "nogen");
    SavesMcRegionSeed.mkdirs(noGenDir);
    Saves125EdgeSeed.write125LevelDat(new File(noGenDir, "level.dat"), 7L, 19133, 10L,
        null, -1, false, false);
    WorldInfo noGenInfo = new AnvilSaveHandler(tmpDir, "nogen", false).loadWorldInfo();
    boolean noGenOk = noGenInfo != null && noGenInfo.getWorldTime() == 10L;

    int teEmptyOk = 0;
    int teWrongCaught = 0;
    for (String tid : MC125_TILES) {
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

    NBTTagCompound bigVel = entityBaseTag("Pig", 99.0, -99.0, 50.0);
    Entity clamped = EntityList.createEntityFromNBT(bigVel, w);
    boolean motionClamped = clamped != null && clamped.motionX == 0.0;
    NBTTagCompound badPaint = entityBaseTag("Painting", 0.0, 0.0, 0.0);
    badPaint.setString("Motive", "NoSuchMotive");
    boolean paintOk = EntityList.createEntityFromNBT(badPaint, w) != null;
    NBTTagCompound badArrow = entityBaseTag("Arrow", 0.0, 0.0, 0.0);
    boolean arrowOk = EntityList.createEntityFromNBT(badArrow, w) != null;

    // ExtendedBlockStorage Add nibble array write+read round-trip via AnvilChunkLoader.
    File addWorld = new File(tmpDir, "addworld");
    SavesMcRegionSeed.mkdirs(new File(addWorld, "region"));
    AnvilChunkLoader loader = new AnvilChunkLoader(addWorld);
    Chunk c = new Chunk(w, 0, 0);
    ExtendedBlockStorage ebs = new ExtendedBlockStorage(0);
    ebs.setBlockMSBArray(new NibbleArray(4096, 4));
    ebs.getBlockMSBArray().set(1, 1, 1, 5);
    ebs.setExtBlockID(2, 2, 2, 1);
    c.getBlockStorageArray()[0] = ebs;
    loader.saveChunk(w, c);
    try {
      ThreadedFileIOBase.threadedIOInstance.waitForFinish();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    Chunk reloaded = loader.loadChunk(w, 0, 0);
    boolean addOk = reloaded != null && reloaded.getBlockStorageArray()[0] != null
        && reloaded.getBlockStorageArray()[0].getBlockMSBArray() != null;
    RegionFileCache.clearRegionFileReferences();

    File badLevel = new File(tmpDir, "badlevel");
    SavesMcRegionSeed.mkdirs(badLevel);
    Files.write(new File(badLevel, "level.dat").toPath(), new byte[0]);
    Files.write(new File(badLevel, "level.dat_old").toPath(), new byte[] {1, 2, 3});
    boolean bothCorruptNull = new SaveFormatOld(tmpDir).getWorldInfo("badlevel") == null;

    AnvilSaveHandler lockSh = new AnvilSaveHandler(tmpDir, "trunclock", false);
    Files.write(new File(new File(tmpDir, "trunclock"), "session.lock").toPath(), new byte[] {1});
    boolean truncLockErr = false;
    try {
      lockSh.checkSessionLock();
    } catch (MinecraftException expected) {
      truncLockErr = true;
    }

    File regDir = new File(tmpDir, "truncreg");
    SavesUpgradeBlocksSeed.writeTruncatedRegionFixtures(regDir, ".mca");
    int truncOob = 0;
    for (String fn : new String[] {"empty.mca", "short100.mca", "short5000.mca", "badtail.mca"}) {
      try {
        RegionFile rf = new RegionFile(new File(regDir, fn));
        rf.getChunkDataInputStream(0, 0);
        rf.close();
      } catch (IndexOutOfBoundsException expected) {
        truncOob++;
      }
    }

    boolean ok = defaultsOk && endWriteOk && tagEndOk && tagUnknownNull && readEndList != null
        && badStreamOk && tagNameCount == allTypes.length && nullStrErr && eqOk && dirCreated
        && noGenOk && teEmptyOk == MC125_TILES.length && teWrongCaught == MC125_TILES.length
        && motionClamped && paintOk && arrowOk && addOk && bothCorruptNull && truncLockErr
        && truncOob == 1;
    return "ok=" + ok + ":tagNames=" + tagNameCount + ":eq=" + eqOk + ":add=" + addOk
        + ":teEmpty=" + teEmptyOk + ":teWrong=" + teWrongCaught + ":noGen=" + noGenOk
        + ":truncOob=" + truncOob;
  }

  private static boolean probeAllTagEquals() {
    NBTTagByte b1 = new NBTTagByte("b", (byte) 3);
    b1.setName(null);
    b1.setName("b");
    int[] sharedInts = {7, 8, 9};
    NBTTagCompound c1 = buildFullCompound(sharedInts, (byte) 3);
    NBTTagCompound c2 = buildFullCompound(sharedInts, (byte) 3);
    NBTTagCompound c3 = buildFullCompound(new int[] {7, 8, 9}, (byte) 4);
    ItemStack s1 = new ItemStack(276, 1, 0);
    ItemStack s2 = new ItemStack(276, 1, 0);
    ItemStack s3 = new ItemStack(276, 1, 0);
    s1.setTagCompound(c1);
    s2.setTagCompound(c2);
    s3.setTagCompound(c3);

    boolean itemEq = ItemStack.areItemStacksEqual(s1, s2)
        && !ItemStack.areItemStacksEqual(s1, s3);

    boolean base = !b1.equals(null) && !b1.equals("str")
        && !b1.equals(new NBTTagShort("b", (short) 3))
        && !b1.equals(new NBTTagByte("other", (byte) 3))
        && b1.equals(new NBTTagByte("b", (byte) 3))
        && !b1.equals(new NBTTagByte("b", (byte) 4));
    boolean prims = !new NBTTagShort("s", (short) 1).equals(null)
        && new NBTTagShort("s", (short) 1).equals(new NBTTagShort("s", (short) 1))
        && !new NBTTagShort("s", (short) 1).equals(new NBTTagShort("s", (short) 2))
        && !new NBTTagInt("i", 1).equals(null)
        && new NBTTagInt("i", 1).equals(new NBTTagInt("i", 1))
        && !new NBTTagInt("i", 1).equals(new NBTTagInt("i", 2))
        && !new NBTTagLong("l", 1L).equals(null)
        && new NBTTagLong("l", 1L).equals(new NBTTagLong("l", 1L))
        && !new NBTTagLong("l", 1L).equals(new NBTTagLong("l", 2L))
        && !new NBTTagFloat("f", 1.5F).equals(null)
        && new NBTTagFloat("f", 1.5F).equals(new NBTTagFloat("f", 1.5F))
        && !new NBTTagFloat("f", 1.5F).equals(new NBTTagFloat("f", 2.5F))
        && !new NBTTagDouble("d", 1.5).equals(null)
        && new NBTTagDouble("d", 1.5).equals(new NBTTagDouble("d", 1.5))
        && !new NBTTagDouble("d", 1.5).equals(new NBTTagDouble("d", 2.5));
    boolean arrs = !new NBTTagByteArray("ba", new byte[] {1}).equals(null)
        && new NBTTagByteArray("ba", new byte[] {1}).equals(new NBTTagByteArray("ba", new byte[] {1}))
        && !new NBTTagByteArray("ba", new byte[] {1}).equals(new NBTTagByteArray("ba", new byte[] {2}))
        && !new NBTTagIntArray("ia", sharedInts).equals(null)
        && new NBTTagIntArray("ia", sharedInts).equals(new NBTTagIntArray("ia", sharedInts))
        && !new NBTTagIntArray("ia", sharedInts).equals(new NBTTagIntArray("ia", new int[] {7, 8, 9}))
        && !new NBTTagString("st", "hi").equals(null)
        && new NBTTagString("st", "hi").equals(new NBTTagString("st", "hi"))
        && !new NBTTagString("st", "hi").equals(new NBTTagString("st", "bye"))
        && new NBTTagEnd().equals(new NBTTagEnd())
        && !new NBTTagEnd().equals(null);
    NBTTagList l1 = new NBTTagList("ls");
    l1.appendTag(new NBTTagInt("", 5));
    NBTTagList l2 = new NBTTagList("ls");
    l2.appendTag(new NBTTagInt("", 6));
    NBTTagList l3 = new NBTTagList("ls");
    l3.appendTag(new NBTTagByte("", (byte) 5));
    boolean lists = !l1.equals(null) && !l1.equals(l2) && !l1.equals(l3) && !c1.equals(null);
    return itemEq && base && prims && arrs && lists;
  }

  private static NBTTagCompound buildFullCompound(int[] ints, byte bv) {
    NBTTagCompound c = new NBTTagCompound("tag");
    c.setByte("b", bv);
    c.setShort("s", (short) 12);
    c.setInteger("i", 123);
    c.setLong("l", 123456L);
    c.setFloat("f", 1.5F);
    c.setDouble("d", 2.5);
    c.setByteArray("ba", new byte[] {1, 2});
    c.setString("st", "val");
    c.func_48446_a("ia", ints);
    NBTTagList ls = new NBTTagList("ls");
    ls.appendTag(new NBTTagInt("", 9));
    c.setTag("ls", ls);
    NBTTagCompound sub = new NBTTagCompound("sub");
    sub.setByte("k", (byte) 1);
    c.setTag("sub", sub);
    return c;
  }

  private static NBTTagCompound entityBaseTag(String id, double mx, double my, double mz) {
    NBTTagCompound tag = new NBTTagCompound();
    tag.setString("id", id);
    NBTTagList pos = new NBTTagList("Pos");
    pos.appendTag(new NBTTagDouble("", 0.0));
    pos.appendTag(new NBTTagDouble("", 64.0));
    pos.appendTag(new NBTTagDouble("", 0.0));
    tag.setTag("Pos", pos);
    NBTTagList mot = new NBTTagList("Motion");
    mot.appendTag(new NBTTagDouble("", mx));
    mot.appendTag(new NBTTagDouble("", my));
    mot.appendTag(new NBTTagDouble("", mz));
    tag.setTag("Motion", mot);
    NBTTagList rot = new NBTTagList("Rotation");
    rot.appendTag(new NBTTagFloat("", 0F));
    rot.appendTag(new NBTTagFloat("", 0F));
    tag.setTag("Rotation", rot);
    return tag;
  }
}
