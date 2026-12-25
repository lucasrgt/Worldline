package net.minecraft.src;

import java.util.Arrays;

/**
 * {@code @ TICK fault part NAME} for values no lockstep run makes: a system clock that jumps, a stored
 * map of another size, a compound without its names, years of play, a kind of entity from another
 * version. Each part calls the vanilla class with the value and prints what it answers.
 */
final class ClientstepPartData {
  private ClientstepPartData() {
  }

  static String apply(net.minecraft.client.Minecraft mc, String name) {
    switch (name) {
      case "clock":
        return clock();
      case "map-sizes":
        return mapSizes();
      case "no-names":
        return noNames();
      case "played":
        return played();
      case "unknown-kinds":
        return unknownKinds(mc);
      case "pack-picture":
        return packPicture(mc);
      case "nameless-worlds":
        return namelessWorlds(mc);
      case "walk-length":
        return walkLength(mc);
      case "star-field":
        return starField(mc);
      case "borders":
        return ClientstepPartBorders.apply(mc);
      case "last-played":
        return "at=" + new WorldInfo(5L, "part").getNBTTagCompound().getLong("LastPlayed");
      default:
        return null;
    }
  }

  /** Steps whose length lies so close to the middle of two floats that one rounding more changes it. */
  private static String walkLength(net.minecraft.client.Minecraft mc) {
    double[][] steps = {{0x1.38ea4a7dc2e2fp+0, 0x1.5b9969cb45e14p+0}, {0x1.dd2395aafb410p-2, 0x1.8cd5d6575edb2p+0},
        {0x1.1676047a33d53p+0, 0x1.db3c5bebf7feap-1}, {0x1.4153784b57331p+0, 0x1.b67a16131e8bep-1},
        {0x1.3eecc2cc1b5fap+0, 0x1.71eb8d578a6bbp-1}, {0x1.e8efef19716a0p-2, 0x1.856407af1caf2p+0},
        {0x1.64eadbbd900a0p-2, 0x1.77d0d6d582a4bp+0}, {0x1.49d3c6bdd0e94p+0, 0x1.fd00bd884badbp-1}};
    StringBuilder out = new StringBuilder();
    for (double[] step : steps) {
      Entity ball = new EntitySnowball(mc.theWorld, 0.5D, 120D, 0.5D);
      ball.moveEntity(step[0], 0D, step[1]);
      out.append(out.length() == 0 ? "" : " ")
          .append(Integer.toHexString(Float.floatToRawIntBits(ball.distanceWalkedModified)));
    }
    return out.toString();
  }

  private static final int STAR_CORNERS = 780 * 6; // the stars the fixed seed keeps, two triangles each

  /** The corners of the stars as they reach the graphics library: a fixed picture, built from one seed. */
  private static String starField(net.minecraft.client.Minecraft mc) {
    ClientstepReflect.call(mc.renderGlobal, RenderGlobal.class, "@m:net/minecraft/src/RenderGlobal:renderStars:()V");
    int[] raw = (int[]) ClientstepReflect.get(Tessellator.instance, Tessellator.class,
        "@f:net/minecraft/src/Tessellator:rawBuffer");
    int hash = 1;
    for (int corner = 0; corner < STAR_CORNERS; corner++) {
      for (int axis = 0; axis < 3; axis++) {
        hash = 31 * hash + raw[corner * 8 + axis];
      }
    }
    return Integer.toHexString(hash);
  }

  /**
   * The frame timer over pairs of clocks, wall and running, in milliseconds since the last look: a
   * jump ahead, a step back, two clocks that part, a stall, and a running clock that goes back.
   */
  private static String clock() {
    long[][] steps = {{50, 50}, {5000, 50}, {-3000, 50}, {600, 600}, {600, 600}, {900, 1800}, {900, 100},
        {900, 900}, {50, -400}, {50, 50}, {1000, 1000}, {0, 0}};
    long wall = ClientstepClock.millis();
    long running = 10_000_000L;
    StringBuilder out = new StringBuilder();
    long[] kept = ClientstepClock.apart(wall, running);
    try {
      Timer timer = new Timer(20.0F);
      for (long[] step : steps) {
        wall += step[0];
        running += step[1];
        ClientstepClock.apart(wall, running);
        timer.updateTimer();
        out.append(out.length() == 0 ? "" : " ").append(timer.elapsedTicks).append(':')
            .append(Integer.toHexString(Float.floatToRawIntBits(timer.renderPartialTicks)));
      }
    } finally {
      ClientstepClock.restore(kept);
    }
    return out.toString();
  }

  private static String mapSizes() {
    StringBuilder out = new StringBuilder();
    int[][] shapes = {{-1, 128, 128}, {9, 128, 128}, {2, 64, 64}, {2, 64, 128}, {2, 128, 64}, {0, 200, 100},
        {0, 100, 200}, {0, 0, 0}};
    for (int[] shape : shapes) {
      NBTTagCompound tag = new NBTTagCompound();
      byte[] colors = new byte[shape[1] * shape[2]];
      for (int i = 0; i < colors.length; i++) {
        colors[i] = (byte) (i * 7 + 1);
      }
      tag.setByte("scale", (byte) shape[0]);
      tag.setShort("width", (short) shape[1]);
      tag.setShort("height", (short) shape[2]);
      tag.setByteArray("colors", colors);
      MapData map = new MapData("part");
      String result;
      try {
        map.readFromNBT(tag);
        result = Integer.toHexString(Arrays.hashCode(map.field_28176_f));
      } catch (ArrayIndexOutOfBoundsException outside) {
        result = "outside:" + Integer.toHexString(Arrays.hashCode(map.field_28176_f));
      }
      out.append(out.length() == 0 ? "" : " ").append(map.field_28177_e).append(':').append(result);
    }
    return out.toString();
  }

  /** What the reader gives for each kind of value when the name is not there. */
  private static String noNames() {
    NBTTagCompound tag = new NBTTagCompound();
    return tag.getByte("a") + " " + tag.getShort("a") + " " + tag.getInteger("a") + " " + tag.getLong("a") + " "
        + tag.getFloat("a") + " " + tag.getDouble("a") + " [" + tag.getString("a") + "] "
        + tag.getByteArray("a").length + " " + tag.getCompoundTag("a").func_28110_c().size() + " "
        + tag.getTagList("a").tagCount() + " " + tag.getBoolean("a");
  }

  private static String played() {
    StringBuilder out = new StringBuilder();
    IStatType time = new StatTypeTime();
    for (int ticks : new int[] {0, 100, 700, 40000, 72000, 1728000, 17280000, 630720000, Integer.MAX_VALUE}) {
      out.append(out.length() == 0 ? "" : " ").append(time.func_27192_a(ticks).replace(' ', '_'));
    }
    return out.toString();
  }

  private static String unknownKinds(net.minecraft.client.Minecraft mc) {
    NBTTagCompound entity = new NBTTagCompound();
    entity.setString("id", "FromLater");
    return (EntityList.createEntityInWorld("FromLater", mc.theWorld) == null ? "0" : "1")
        + (EntityList.createEntity(9999, mc.theWorld) == null ? "0" : "1")
        + (EntityList.createEntityFromNBT(entity, mc.theWorld) == null ? "0" : "1")
        + (TileEntity.createAndLoadEntity(entity) == null ? "0" : "1");
  }

  /** The default pack's picture could not be read from the jar, and the pack leaves the list. */
  private static String packPicture(net.minecraft.client.Minecraft mc) {
    String picture = "@f:net/minecraft/src/TexturePackDefault:texturePackThumbnail";
    TexturePackDefault pack = new TexturePackDefault();
    boolean there = ClientstepReflect.get(pack, TexturePackDefault.class, picture) != null;
    pack.bindThumbnailTexture(mc);
    pack.func_6484_b(mc);
    ClientstepReflect.set(pack, TexturePackDefault.class, picture, there ? null
        : new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB));
    pack.bindThumbnailTexture(mc);
    pack.func_6484_b(mc);
    return "picture=" + (there ? 1 : 0);
  }

  /** The list of worlds with an entry that has no name and one with an empty name. */
  private static String namelessWorlds(net.minecraft.client.Minecraft mc) {
    GuiScreen before = mc.currentScreen;
    GuiSelectWorld screen = new GuiSelectWorld(null);
    mc.displayGuiScreen(screen);
    ClientstepReflect.set(screen, GuiSelectWorld.class, "@f:net/minecraft/src/GuiSelectWorld:saveList",
        new java.util.ArrayList<Object>(Arrays.asList(new SaveFormatComparator("World1", null, 0L, 0L, false),
            new SaveFormatComparator("World2", "", 0L, 0L, true),
            new SaveFormatComparator("World3", "Third", 0L, 0L, false))));
    screen.drawScreen(0, 0, 0.0F);
    String names = screen.getSaveName(0) + "|" + screen.getSaveName(1) + "|" + screen.getSaveName(2);
    mc.displayGuiScreen(before);
    return names.replace(' ', '_');
  }
}
