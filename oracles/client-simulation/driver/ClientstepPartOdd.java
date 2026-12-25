package net.minecraft.src;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.datatransfer.Transferable;
import java.nio.BufferOverflowException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.lwjgl.opengl.GL11;
import worldline.direct.DirectCalls;
import worldline.direct.DirectSearch;

/**
 * {@code @ TICK fault part NAME} for checks that the game's own callers never fail: the part calls the game's
 * code with a value that only a changed game or a mod would give it. {@code odd-tags}: a list that is there but
 * empty of a value; {@code odd-clock}; {@code odd-map} and {@code odd-terrain}: chunks that answer for places
 * outside them, and the last chunks a whole number can name; {@code odd-panel}: the crash window's text for
 * each driver; {@code odd-sizes}: a window of no size, and textures left when the display closes;
 * {@code clipboard}: the key that pastes.
 */
final class ClientstepPartOdd {
  private static DirectCalls calls;

  private ClientstepPartOdd() {
  }

  static String apply(net.minecraft.client.Minecraft mc, String name) {
    switch (name) {
      case "clipboard":
        return paste(mc);
      case "odd-tags":
        return tags(mc.theWorld);
      case "odd-clock":
        return clock();
      case "odd-map":
        return map(mc);
      case "odd-terrain":
        return terrain(mc.theWorld);
      case "odd-panel":
        return panel();
      case "odd-sizes":
        return sizes(mc);
      default:
        return null;
    }
  }

  /** A chunk whose two lists have a name and no value, and a save folder whose level has no name. */
  @SuppressWarnings("unchecked")
  private static String tags(World world) {
    NBTTagCompound level = new NBTTagCompound();
    ChunkLoader.storeChunkInCompound(world.getChunkFromChunkCoords(0, 0), world, level);
    Map<String, NBTBase> inside = (Map<String, NBTBase>) ClientstepReflect.get(level, NBTTagCompound.class,
        "@f:net/minecraft/src/NBTTagCompound:tagMap");
    inside.put("Entities", null);
    inside.put("TileEntities", null);
    Chunk read = ChunkLoader.loadChunkIntoWorldFromCompound(world, level);
    java.io.File saves = new java.io.File("part-nameless");
    ClientstepScript.require(new java.io.File(saves, "one").mkdirs(), "the save folder exists");
    List<?> found = new Nameless(saves).func_22176_b();
    return "chunk=" + read.xPosition + "," + read.zPosition + " held=" + read.chunkTileEntityMap.size()
        + " saves=" + found.size() + " " + ((SaveFormatComparator) found.get(0)).getDisplayName();
  }

  /** The saves of a folder, each with a level that has no name at all. */
  private static final class Nameless extends SaveConverterMcRegion {
    Nameless(java.io.File folder) {
      super(folder);
    }

    @Override
    public WorldInfo func_22173_b(String folder) {
      WorldInfo info = new WorldInfo(5L, "part");
      info.setWorldName(null);
      return info;
    }
  }

  /** The key that pastes, over a clipboard with nothing, with a picture, a short text, a long one, a full field. */
  private static String paste(net.minecraft.client.Minecraft mc) {
    ClientstepAwt.clipboard = new Clipboard("part");
    try {
      GuiTextField field = new GuiTextField(new GuiScreen(), mc.fontRenderer, 0, 0, 100, 20, "");
      field.isFocused = true;
      StringBuilder out = new StringBuilder("pasted=");
      for (Transferable held : new Transferable[] {null, new Picture(), new StringSelection("part"),
          new StringSelection("0123456789012345678901234567890123456789"), new StringSelection("more")}) {
        if (held != null)
          ClientstepAwt.clipboard.setContents(held, null);
        field.textboxKeyTyped((char) 22, 47);
        out.append(field.getText()).append('|');
      }
      return out.toString();
    } finally {
      ClientstepAwt.clipboard = null;
    }
  }

  /** Something on the clipboard that is not a text. */
  private static final class Picture implements Transferable {
    @Override public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] {DataFlavor.imageFlavor}; }
    @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
      return flavor.equals(DataFlavor.imageFlavor);
    }
    @Override public Object getTransferData(DataFlavor flavor) { return null; }
  }

  private static String clock() {
    Timer timer = new Timer(20F);
    ClientstepReflect.set(timer, Timer.class, "@f:net/minecraft/src/Timer:field_28132_i", -5000L);
    ClientstepReflect.set(timer, Timer.class, "@f:net/minecraft/src/Timer:lastSyncHRClock", -1L);
    timer.updateTimer();
    Object last = ClientstepReflect.get(timer, Timer.class, "@f:net/minecraft/src/Timer:lastSyncHRClock");
    boolean read = (Long) last != -1L;
    return "read=" + read + " ticks=" + timer.elapsedTicks;
  }

  /** A world whose every chunk is the one given. */
  private static final class One extends World {
    private Chunk chunk;

    private One(World world) { // never run: the object is made without it
      super(world, world.worldProvider);
    }

    static One of(World world, Chunk chunk) {
      One one = ClientstepReflect.allocate(One.class);
      ClientstepReflect.set(one, World.class, "@f:net/minecraft/src/World:worldProvider", world.worldProvider);
      one.chunk = chunk;
      return one;
    }

    @Override public Chunk getChunkFromBlockCoords(int x, int z) { return chunk; }
    @Override public Chunk getChunkFromChunkCoords(int x, int z) { return chunk; }
  }

  /** Air down to the bottom, and below it a block of the given number; under -1, that number everywhere. */
  private static final class Bottomless extends Chunk {
    private final int below;

    Bottomless(World world, int below) {
      super(world, 0, 0);
      this.below = below;
    }

    @Override public int getHeightValue(int x, int z) { return 2; }
    @Override public int getBlockID(int x, int y, int z) { return y < 0 || below < -1 ? below : 0; }
  }

  private static String map(net.minecraft.client.Minecraft mc) {
    StringBuilder out = new StringBuilder("map=");
    for (int below : new int[] {Block.stone.blockID, -1, -2}) {
      MapData data = new MapData("part");
      data.field_28178_d = (byte) mc.theWorld.worldProvider.worldType;
      data.field_28180_b = MathHelper.floor_double(mc.thePlayer.posX);
      data.field_28179_c = MathHelper.floor_double(mc.thePlayer.posZ);
      String end = "drawn";
      try {
        Item.mapItem.func_28011_a(One.of(mc.theWorld, new Bottomless(mc.theWorld, below)), mc.thePlayer, data);
      } catch (ArrayIndexOutOfBoundsException error) {
        end = "index";
      }
      out.append(end).append(',');
      out.append(Integer.toHexString(java.util.Arrays.hashCode(data.field_28176_f))).append(' ');
    }
    return out.toString().trim();
  }

  /** Whether a direct call was made: it may leave the shared drawing state half open, so no frame follows. */
  static boolean called() {
    return calls != null;
  }

  /** {@code direct SEEDS OFFICIAL MAPPED} or {@code craft LINE}: a method over values no play leads to. */
  static String direct(net.minecraft.client.Minecraft mc, String[] op) throws java.io.IOException {
    calls = calls == null ? new DirectCalls(mc.getClass().getClassLoader(), mc) : calls;
    if (op[2].equals("craft"))
      return calls.craft(op[3]);
    return op[3].equals("search") ? DirectSearch.run(calls, op[4], Integer.parseInt(op[5]))
        : calls.line(op[3], op[4].replace('~', '#'), op[5].replace('~', '#')); // # starts a comment
  }

  /** The preview of an empty chunk, then of the chunks whose first or last block is the last whole number. */
  private static String terrain(World world) {
    TerrainTextureManager painter = new TerrainTextureManager();
    IsoImageBuffer empty = new IsoImageBuffer(One.of(world, new EmptyChunk(world, new byte[32768], 0, 0)), 0, 0);
    painter.func_799_a(empty);
    StringBuilder out = new StringBuilder("empty=").append(empty.field_1351_f);
    World all = One.of(world, new Chunk(world, new byte[32768], 0, 0));
    int[] ends = {-(1 << 27), 0, (1 << 27) - 1};
    for (int x : ends)
      for (int z : ends) {
        IsoImageBuffer buffer = new IsoImageBuffer(all, x, z);
        String end = "index";
        try {
          painter.func_799_a(buffer);
          int[] picture = buffer.field_1348_a.getRGB(0, 0, 32, 160, null, 0, 32);
          end = Integer.toHexString(java.util.Arrays.hashCode(picture));
        } catch (ArrayIndexOutOfBoundsException error) {
          // the loop counts past the lowest whole number and leaves the picture
        }
        out.append(' ').append(end);
      }
    return out.toString();
  }

  /** The text is ready before the window's text field asks for a desktop. */
  private static String panel() {
    StringBuilder out = new StringBuilder("panel=");
    try {
      for (String vendor : new String[] {"NVIDIA Corporation", "ATI Technologies Inc.", "Part"})
        for (String message : new String[] {"Pixel format not accelerated", "part"}) {
          GL11.worldlineVendor = vendor;
          RuntimeException thrown = new RuntimeException(message);
          thrown.setStackTrace(new StackTraceElement[0]);
          String end = "shown";
          try {
            new PanelCrashReport(new UnexpectedThrowable("part", thrown));
          } catch (java.awt.HeadlessException error) {
            end = "headless";
          }
          out.append(end).append(' ');
        }
    } finally {
      GL11.worldlineVendor = null;
    }
    return out.toString().trim();
  }

  @SuppressWarnings("unchecked")
  private static String sizes(net.minecraft.client.Minecraft mc) {
    ClientstepPartGame game = new ClientstepPartGame(null, null, 854, 480, false).share(mc);
    ClientstepReflect.call(game, net.minecraft.client.Minecraft.class,
        "@m:net/minecraft/client/Minecraft:resize:(II)V", new Class<?>[] {int.class, int.class}, 0, -3);
    StringBuilder out = new StringBuilder("size=").append(game.displayWidth).append('x').append(game.displayHeight);
    List<Object> names = (List<Object>) ClientstepReflect.get(null, GLAllocation.class,
        "@f:net/minecraft/src/GLAllocation:textureNames");
    List<Object> lists = (List<Object>) ClientstepReflect.get(null, GLAllocation.class,
        "@f:net/minecraft/src/GLAllocation:displayLists");
    List<Object> keptNames = new ArrayList<>(names), keptLists = new ArrayList<>(lists);
    lists.clear();
    names.clear();
    names.add(7);
    try {
      GLAllocation.deleteTexturesAndDisplayLists();
      out.append(" freed");
    } catch (BufferOverflowException error) { // the game closes its buffer before it writes the first name
      out.append(" overflow");
    }
    names.clear();
    names.addAll(keptNames);
    lists.addAll(keptLists);
    return out.toString();
  }
}
