import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Official-JAR Beta 1.7.3 NBT, TileEntity/Entity edge-read, SaveFormatOld, and region probes. */
final class OfficialSavesNbtProbeOps {
  private static final String[] B173_TILES = {
      "Chest", "Furnace", "Sign", "MobSpawner", "Trap", "Music", "RecordPlayer", "Piston"
  };

  private OfficialSavesNbtProbeOps() {
  }

  static String probe(dp w, File tmpDir) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    iq empty = new iq(); // NBTTagCompound
    boolean defaultsOk = empty.c("m") == 0
        && empty.d("m") == 0
        && empty.e("m") == 0
        && empty.f("m") == 0L
        && empty.g("m") == 0F
        && empty.h("m") == 0.0
        && "".equals(empty.i("m"))
        && empty.j("m").length == 0
        && empty.k("m") != null
        && empty.l("m").c() == 0
        && !empty.m("m");

    ByteArrayOutputStream endBuf = new ByteArrayOutputStream();
    fo.a(new hf(), new DataOutputStream(endBuf)); // NBTBase.writeTag(NBTTagEnd)
    boolean endWriteOk = endBuf.size() == 1 && endBuf.toByteArray()[0] == 0;

    boolean tagEndOk = fo.a((byte) 0) instanceof hf;
    boolean tagUnknownNull = fo.a((byte) 99) == null;
    byte[] listOfEnd = {10, 0, 0, 9, 0, 1, 'L', 0, 0, 0, 0, 1, 0};
    fo readEndList = fo.b(new DataInputStream(new ByteArrayInputStream(listOfEnd)));
    byte[] badTagStream = {99, 0, 1, 'X'};
    boolean badStreamOk = false;
    try {
      fo.b(new DataInputStream(new ByteArrayInputStream(badTagStream)));
    } catch (NullPointerException expected) {
      badStreamOk = true;
    }

    int tagNameCount = 0;
    byte[] allTypes = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 99};
    for (byte t : allTypes) {
      byte[] rawList = {10, 0, 0, 9, 0, 1, 'T', t, 0, 0, 0, 0, 0};
      iq c = (iq) fo.b(new DataInputStream(new ByteArrayInputStream(rawList)));
      String s = c.l("T").toString();
      if (s.contains("entries of type ")) {
        tagNameCount++;
      }
    }

    boolean nullStrErr = false;
    try {
      new ou(null); // NBTTagString
    } catch (IllegalArgumentException expected) {
      nullStrErr = true;
    }

    File createdDir = new File(tmpDir, "missing_saves_dir");
    new mi(createdDir); // SaveFormatOld
    boolean dirCreated = createdDir.isDirectory();

    cn nonMatch = new cn(new File(tmpDir, "not-a-chunk.txt")); // ChunkFile
    boolean chunkFileZero = nonMatch.b() == 0 && nonMatch.c() == 0;

    iq chunkTag = buildEdgeChunkTag();
    mg.a(w, chunkTag); // ChunkLoader.loadChunkIntoWorldFromCompound

    int teEmptyOk = 0;
    int teWrongCaught = 0;
    for (String tid : B173_TILES) {
      iq tc = new iq();
      tc.a("id", tid);
      if (jh.c(tc) != null) { // TileEntity.createAndLoadEntity
        teEmptyOk++;
      }
      iq bad = new iq();
      bad.a("id", tid);
      bad.a("x", "wrong");
      try {
        jh.c(bad);
      } catch (ClassCastException expected) {
        teWrongCaught++;
      }
    }

    iq bigVel = entityBaseTag("Pig", 99.0, -99.0, 50.0);
    lq clampedPig = ga.a(bigVel, w); // EntityList.createEntityFromNBT
    boolean motionClamped = clampedPig != null && clampedPig.aS == 0.0;

    iq badPaint = entityBaseTag("Painting", 0.0, 0.0, 0.0);
    badPaint.a("Motive", "NoSuchMotive");
    boolean paintOk = ga.a(badPaint, w) != null;

    iq badItem = entityBaseTag("Item", 0.0, 0.0, 0.0);
    boolean itemOk = ga.a(badItem, w) != null;

    File badLevel = new File(tmpDir, "badlevel");
    SavesMcRegionSeed.mkdirs(badLevel);
    Files.write(new File(badLevel, "level.dat").toPath(), new byte[0]);
    Files.write(new File(badLevel, "level.dat_old").toPath(), new byte[] {1, 2, 3});
    boolean bothCorruptNull = new mi(tmpDir).b("badlevel") == null;

    ie lockSh = new ie(tmpDir, "trunclock", false); // SaveOldDir
    Files.write(new File(new File(tmpDir, "trunclock"), "session.lock").toPath(), new byte[] {1});
    boolean truncLockErr = false;
    try {
      lockSh.b(); // checkSessionLock
    } catch (my expected) { // MinecraftException
      truncLockErr = true;
    }

    File regDir = new File(tmpDir, "truncreg");
    SavesUpgradeBlocksSeed.writeTruncatedRegionFixtures(regDir, ".mcr");
    int truncOob = 0;
    for (String fn : new String[] {"empty.mcr", "short100.mcr", "short5000.mcr", "badtail.mcr"}) {
      try {
        jx rf = new jx(new File(regDir, fn)); // RegionFile
        rf.a(0, 0); // getChunkDataInputStream
        rf.b(); // close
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

  private static iq buildEdgeChunkTag() {
    iq level = new iq();
    level.a("xPos", 40);
    level.a("zPos", 40);
    level.a("Blocks", new byte[32768]);
    level.a("Data", new byte[16384]);
    level.a("SkyLight", new byte[16384]);
    level.a("BlockLight", new byte[16384]);
    level.a("HeightMap", new byte[256]);
    lr entities = new lr();
    iq unkEnt = new iq();
    unkEnt.a("id", "UnknownEntity");
    entities.a(unkEnt);
    level.a("Entities", entities);
    lr tiles = new lr();
    iq unkTe = new iq();
    unkTe.a("id", "UnknownTile");
    tiles.a(unkTe);
    iq badSlotChest = new iq();
    badSlotChest.a("id", "Chest");
    badSlotChest.a("x", 640);
    badSlotChest.a("y", 64);
    badSlotChest.a("z", 640);
    lr items = new lr();
    iq oobSlot = new iq();
    oobSlot.a("Slot", (byte) 99);
    oobSlot.a("id", (short) 1);
    oobSlot.a("Count", (byte) 1);
    items.a(oobSlot);
    badSlotChest.a("Items", items);
    tiles.a(badSlotChest);
    level.a("TileEntities", tiles);
    return level;
  }

  private static iq entityBaseTag(String id, double mx, double my, double mz) {
    iq tag = new iq();
    tag.a("id", id);
    lr pos = new lr();
    pos.a(new lx(0.0));
    pos.a(new lx(64.0));
    pos.a(new lx(0.0));
    tag.a("Pos", pos);
    lr mot = new lr();
    mot.a(new lx(mx));
    mot.a(new lx(my));
    mot.a(new lx(mz));
    tag.a("Motion", mot);
    lr rot = new lr();
    rot.a(new k(0F)); // NBTTagFloat
    rot.a(new k(0F));
    tag.a("Rotation", rot);
    return tag;
  }
}
