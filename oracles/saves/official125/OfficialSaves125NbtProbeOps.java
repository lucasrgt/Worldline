import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Official-JAR Minecraft 1.2.5 NBT equality, missing/wrong-type TileEntity/Entity, and Anvil probes. */
final class OfficialSaves125NbtProbeOps {
  private static final String[] MC125_TILES = {
      "Chest", "Furnace", "Sign", "MobSpawner", "Trap", "Music", "RecordPlayer", "Piston",
      "Cauldron", "EnchantTable", "Airportal"
  };

  private OfficialSaves125NbtProbeOps() {
  }

  static String probe(gp w, File tmpDir) throws IOException {
    SavesMcRegionSeed.mkdirs(tmpDir);
    ph empty = new ph(); // NBTTagCompound
    boolean defaultsOk = empty.d("m") == 0
        && empty.e("m") == 0
        && empty.f("m") == 0
        && empty.g("m") == 0L
        && empty.h("m") == 0F
        && empty.i("m") == 0.0
        && "".equals(empty.j("m"))
        && empty.k("m").length == 0
        && empty.l("m").length == 0
        && empty.m("m") != null
        && empty.n("m").d() == 0
        && !empty.o("m");

    ByteArrayOutputStream endBuf = new ByteArrayOutputStream();
    jz.a(new mq(), new DataOutputStream(endBuf)); // NBTBase.writeNamedTag(NBTTagEnd)
    boolean endWriteOk = endBuf.size() == 1 && endBuf.toByteArray()[0] == 0;
    boolean tagEndOk = jz.a((byte) 0, "e") instanceof mq;
    boolean tagUnknownNull = jz.a((byte) 99, "u") == null;
    byte[] listOfEnd = {10, 0, 0, 9, 0, 1, 'L', 0, 0, 0, 0, 1, 0};
    jz readEndList = jz.b(new DataInputStream(new ByteArrayInputStream(listOfEnd)));
    byte[] badTagStream = {99, 0, 1, 'X'};
    boolean badStreamOk = false;
    try {
      jz.b(new DataInputStream(new ByteArrayInputStream(badTagStream)));
    } catch (NullPointerException expected) {
      badStreamOk = true;
    }

    int tagNameCount = 0;
    byte[] allTypes = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 99};
    for (byte t : allTypes) {
      byte[] rawList = {10, 0, 0, 9, 0, 1, 'T', t, 0, 0, 0, 0, 0};
      ph c = (ph) jz.b(new DataInputStream(new ByteArrayInputStream(rawList)));
      if (c.n("T").toString().contains("entries of type ")) {
        tagNameCount++;
      }
    }

    boolean nullStrErr = false;
    try {
      new zo("k", null); // NBTTagString
    } catch (IllegalArgumentException expected) {
      nullStrErr = true;
    }

    boolean eqOk = probeAllTagEquals();

    File createdDir = new File(tmpDir, "missing_saves_dir");
    new uy(createdDir); // SaveFormatOld
    boolean dirCreated = createdDir.isDirectory();

    File noGenDir = new File(tmpDir, "nogen");
    SavesMcRegionSeed.mkdirs(noGenDir);
    Saves125EdgeSeed.write125LevelDat(new File(noGenDir, "level.dat"), 7L, 19133, 10L,
        null, -1, false, false);
    fj noGenInfo = new ux(tmpDir, "nogen", false).c(); // AnvilSaveHandler.loadWorldInfo
    boolean noGenOk = noGenInfo != null && noGenInfo.f() == 10L;

    int teEmptyOk = 0;
    int teWrongCaught = 0;
    for (String tid : MC125_TILES) {
      ph tc = new ph();
      tc.a("id", tid);
      if (qj.c(tc) != null) { // TileEntity.createAndLoadEntity
        teEmptyOk++;
      }
      ph bad = new ph();
      bad.a("id", tid);
      bad.a("x", "wrong");
      try {
        qj.c(bad);
      } catch (ClassCastException expected) {
        teWrongCaught++;
      }
    }

    ph bigVel = entityBaseTag("Pig", 99.0, -99.0, 50.0);
    tv clamped = kr.a(bigVel, w); // EntityList.createEntityFromNBT
    boolean motionClamped = clamped != null && clamped.bp == 0.0;
    ph badPaint = entityBaseTag("Painting", 0.0, 0.0, 0.0);
    badPaint.a("Motive", "NoSuchMotive");
    boolean paintOk = kr.a(badPaint, w) != null;
    ph badArrow = entityBaseTag("Arrow", 0.0, 0.0, 0.0);
    boolean arrowOk = kr.a(badArrow, w) != null;

    File addWorld = new File(tmpDir, "addworld");
    SavesMcRegionSeed.mkdirs(new File(addWorld, "region"));
    vr loader = new vr(addWorld); // AnvilChunkLoader
    my c = new my(w, 0, 0); // Chunk
    ix ebs = new ix(0); // ExtendedBlockStorage
    ebs.a(new ym(4096, 4)); // setBlockMSBArray(new NibbleArray)
    ebs.h().a(1, 1, 1, 5); // getBlockMSBArray().set
    ebs.a(2, 2, 2, 1); // setExtBlockID
    c.h()[0] = ebs; // getBlockStorageArray
    loader.a(w, c); // saveChunk
    dk.a.a(); // ThreadedFileIOBase.threadedIOInstance.waitForFinish
    my reloaded = loader.a(w, 0, 0); // loadChunk
    boolean addOk = reloaded != null && reloaded.h()[0] != null && reloaded.h()[0].h() != null;
    sn.a(); // RegionFileCache.clearRegionFileReferences

    File badLevel = new File(tmpDir, "badlevel");
    SavesMcRegionSeed.mkdirs(badLevel);
    Files.write(new File(badLevel, "level.dat").toPath(), new byte[0]);
    Files.write(new File(badLevel, "level.dat_old").toPath(), new byte[] {1, 2, 3});
    boolean bothCorruptNull = new uy(tmpDir).b("badlevel") == null;

    ux lockSh = new ux(tmpDir, "trunclock", false);
    Files.write(new File(new File(tmpDir, "trunclock"), "session.lock").toPath(), new byte[] {1});
    boolean truncLockErr = false;
    try {
      lockSh.b(); // checkSessionLock
    } catch (vx expected) { // MinecraftException
      truncLockErr = true;
    }

    File regDir = new File(tmpDir, "truncreg");
    SavesUpgradeBlocksSeed.writeTruncatedRegionFixtures(regDir, ".mca");
    int truncOob = 0;
    for (String fn : new String[] {"empty.mca", "short100.mca", "short5000.mca", "badtail.mca"}) {
      try {
        rm rf = new rm(new File(regDir, fn)); // RegionFile
        rf.a(0, 0);
        rf.a(); // close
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
    rt b1 = new rt("b", (byte) 3);
    b1.a((String) null); // setName(null)
    b1.a("b");
    int[] sharedInts = {7, 8, 9};
    ph c1 = buildFullCompound(sharedInts, (byte) 3);
    ph c2 = buildFullCompound(sharedInts, (byte) 3);
    ph c3 = buildFullCompound(new int[] {7, 8, 9}, (byte) 4);
    kp s1 = new kp(276, 1, 0);
    kp s2 = new kp(276, 1, 0);
    kp s3 = new kp(276, 1, 0);
    s1.d(c1); // setTagCompound
    s2.d(c2);
    s3.d(c3);

    boolean itemEq = kp.b(s1, s2) && !kp.b(s1, s3); // ItemStack.areItemStacksEqual

    boolean base = !b1.equals(null) && !b1.equals("str")
        && !b1.equals(new vu("b", (short) 3))
        && !b1.equals(new rt("other", (byte) 3))
        && b1.equals(new rt("b", (byte) 3))
        && !b1.equals(new rt("b", (byte) 4));
    boolean prims = !new vu("s", (short) 1).equals(null)
        && new vu("s", (short) 1).equals(new vu("s", (short) 1))
        && !new vu("s", (short) 1).equals(new vu("s", (short) 2))
        && !new qz("i", 1).equals(null)
        && new qz("i", 1).equals(new qz("i", 1))
        && !new qz("i", 1).equals(new qz("i", 2))
        && !new nu("l", 1L).equals(null)
        && new nu("l", 1L).equals(new nu("l", 1L))
        && !new nu("l", 1L).equals(new nu("l", 2L))
        && !new r("f", 1.5F).equals(null)
        && new r("f", 1.5F).equals(new r("f", 1.5F))
        && !new r("f", 1.5F).equals(new r("f", 2.5F))
        && !new ud("d", 1.5).equals(null)
        && new ud("d", 1.5).equals(new ud("d", 1.5))
        && !new ud("d", 1.5).equals(new ud("d", 2.5));
    boolean arrs = !new je("ba", new byte[] {1}).equals(null)
        && new je("ba", new byte[] {1}).equals(new je("ba", new byte[] {1}))
        && !new je("ba", new byte[] {1}).equals(new je("ba", new byte[] {2}))
        && !new js("ia", sharedInts).equals(null)
        && new js("ia", sharedInts).equals(new js("ia", sharedInts))
        && !new js("ia", sharedInts).equals(new js("ia", new int[] {7, 8, 9}))
        && !new zo("st", "hi").equals(null)
        && new zo("st", "hi").equals(new zo("st", "hi"))
        && !new zo("st", "hi").equals(new zo("st", "bye"))
        && new mq().equals(new mq())
        && !new mq().equals(null);
    tx l1 = new tx("ls");
    l1.a(new qz("", 5));
    tx l2 = new tx("ls");
    l2.a(new qz("", 6));
    tx l3 = new tx("ls");
    l3.a(new rt("", (byte) 5));
    boolean lists = !l1.equals(null) && !l1.equals(l2) && !l1.equals(l3) && !c1.equals(null);
    return itemEq && base && prims && arrs && lists;
  }

  private static ph buildFullCompound(int[] ints, byte bv) {
    ph c = new ph("tag");
    c.a("b", bv);
    c.a("s", (short) 12);
    c.a("i", 123);
    c.a("l", 123456L);
    c.a("f", 1.5F);
    c.a("d", 2.5);
    c.a("ba", new byte[] {1, 2});
    c.a("st", "val");
    c.a("ia", ints);
    tx ls = new tx("ls");
    ls.a(new qz("", 9));
    c.a("ls", ls);
    ph sub = new ph("sub");
    sub.a("k", (byte) 1);
    c.a("sub", sub);
    return c;
  }

  private static ph entityBaseTag(String id, double mx, double my, double mz) {
    ph tag = new ph();
    tag.a("id", id);
    tx pos = new tx("Pos");
    pos.a(new ud("", 0.0));
    pos.a(new ud("", 64.0));
    pos.a(new ud("", 0.0));
    tag.a("Pos", pos);
    tx mot = new tx("Motion");
    mot.a(new ud("", mx));
    mot.a(new ud("", my));
    mot.a(new ud("", mz));
    tag.a("Motion", mot);
    tx rot = new tx("Rotation");
    rot.a(new r("", 0F)); // NBTTagFloat
    rot.a(new r("", 0F));
    tag.a("Rotation", rot);
    return tag;
  }
}
