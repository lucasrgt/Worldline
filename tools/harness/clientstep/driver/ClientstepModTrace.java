package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Version-2 modded client trace surfaces: registry snapshot ({@code r} lines), namespaced id
 * resolution for script inputs, canonical NBT hashing and tile entity diffing ({@code te}/{@code te-}).
 * Active only when {@code script.modded} is true; vanilla {@code client-script 1} runs never call it.
 */
final class ClientstepModTrace {
  private static final List<String> KINDS = Arrays.asList("block", "item", "entity", "tile");
  private static final Comparator<int[]> CELLS = new Comparator<int[]>() {
    @Override
    public int compare(int[] a, int[] b) {
      int cmp = Integer.compare(a[0], b[0]);
      if (cmp != 0)
        return cmp;
      cmp = Integer.compare(a[2], b[2]);
      return cmp != 0 ? cmp : Integer.compare(a[1], b[1]);
    }
  };

  private final Map<String, List<String[]>> named = new HashMap<String, List<String[]>>();
  private Map<int[], String> previousTiles = new TreeMap<int[], String>(CELLS);
  private World tileWorld;

  void snapshot(ClientstepObserver out) throws IOException {
    List<String[]> rows = new ArrayList<String[]>();
    for (int i = 0; i < Block.blocksList.length; i++) {
      Block block = Block.blocksList[i];
      if (block != null)
        addRow(rows, "block", block.blockID, strip(block.getBlockName(), "tile."), block.getClass());
    }
    for (int i = 0; i < Item.itemsList.length; i++) {
      Item item = Item.itemsList[i];
      if (item != null && item.shiftedIndex >= 256)
        addRow(rows, "item", item.shiftedIndex, strip(item.getItemName(), "item."), item.getClass());
    }
    Map<?, ?> entityNames = (Map<?, ?>) ClientstepReflect.get(null, EntityList.class,
        "@f:net/minecraft/src/EntityList:classToStringMapping");
    Map<?, ?> entityIds = (Map<?, ?>) ClientstepReflect.get(null, EntityList.class,
        "@f:net/minecraft/src/EntityList:classToIDMapping");
    for (Map.Entry<?, ?> entry : entityIds.entrySet()) {
      Class<?> type = (Class<?>) entry.getKey();
      addRow(rows, "entity", ((Integer) entry.getValue()).intValue(),
          (String) entityNames.get(type), type);
    }
    for (Map.Entry<?, ?> entry : entityNames.entrySet()) {
      if (!entityIds.containsKey(entry.getKey()))
        addRow(rows, "entity", -1, (String) entry.getValue(), (Class<?>) entry.getKey());
    }
    Map<?, ?> tileNames = (Map<?, ?>) ClientstepReflect.get(null, TileEntity.class,
        "@f:net/minecraft/src/TileEntity:classToNameMap");
    for (Map.Entry<?, ?> entry : tileNames.entrySet())
      addRow(rows, "tile", -1, (String) entry.getValue(), (Class<?>) entry.getKey());
    Collections.sort(rows, new Comparator<String[]>() {
      @Override
      public int compare(String[] a, String[] b) {
        int cmp = Integer.compare(KINDS.indexOf(a[0]), KINDS.indexOf(b[0]));
        if (cmp != 0)
          return cmp;
        int ra = a[1].equals("-") ? -1 : Integer.parseInt(a[1]);
        int rb = b[1].equals("-") ? -1 : Integer.parseInt(b[1]);
        cmp = Integer.compare(ra, rb);
        return cmp != 0 ? cmp : a[2].compareTo(b[2]);
      }
    });
    for (int i = 0; i < rows.size(); i++) {
      String[] row = rows.get(i);
      out.line("r " + row[0] + " " + row[1] + " " + row[2] + " " + row[3]);
      String key = row[0] + " " + row[2];
      List<String[]> list = named.get(key);
      if (list == null) {
        list = new ArrayList<String[]>();
        named.put(key, list);
      }
      list.add(row);
    }
  }

  int id(String kind, String token) {
    if (token.indexOf(':') < 0)
      return Integer.parseInt(token);
    return Integer.parseInt(resolve(kind, token)[1]);
  }

  String entity(String token) {
    if (token.indexOf(':') < 0)
      return token;
    String full = resolve("entity", token)[2];
    return full.substring(full.indexOf(':') + 1);
  }

  void observeTiles(World world, ClientstepObserver out) throws IOException {
    if (world != tileWorld) {
      previousTiles = new TreeMap<int[], String>(CELLS);
      tileWorld = world;
    }
    Map<?, ?> tileNames = (Map<?, ?>) ClientstepReflect.get(null, TileEntity.class,
        "@f:net/minecraft/src/TileEntity:classToNameMap");
    Map<int[], String> current = new TreeMap<int[], String>(CELLS);
    for (int i = 0; i < world.loadedTileEntityList.size(); i++) {
      TileEntity tile = (TileEntity) world.loadedTileEntityList.get(i);
      NBTTagCompound tag = new NBTTagCompound();
      tile.writeToNBT(tag);
      String name = (String) tileNames.get(tile.getClass());
      current.put(new int[] {tile.xCoord, tile.yCoord, tile.zCoord},
          (name == null ? "unnamed" : name) + " " + nbtHash(tag));
    }
    Map<int[], String> lines = new TreeMap<int[], String>(CELLS);
    for (Map.Entry<int[], String> entry : current.entrySet()) {
      int[] cell = entry.getKey();
      String state = entry.getValue();
      if (!state.equals(previousTiles.get(cell)))
        lines.put(cell, "te " + cell[0] + " " + cell[1] + " " + cell[2] + " " + state);
    }
    for (int[] cell : previousTiles.keySet()) {
      if (!current.containsKey(cell))
        lines.put(cell, "te- " + cell[0] + " " + cell[1] + " " + cell[2]);
    }
    for (String line : lines.values())
      out.line(line);
    previousTiles = current;
  }

  static String entityNbtSuffix(Entity entity) {
    if (ClientstepLoaderHooks.owner(entity.getClass()).equals("minecraft"))
      return "";
    NBTTagCompound tag = new NBTTagCompound();
    entity.writeToNBT(tag);
    return " nbt=" + nbtHash(tag);
  }

  static String nbtHash(NBTBase tag) {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(bytes);
    try {
      writeTag(tag, out);
      out.close();
    } catch (IOException error) {
      throw new IllegalStateException("failed to encode NBT", error);
    }
    return ClientstepObserver.sha(bytes.toByteArray()).substring(0, 16);
  }

  private static void writeTag(NBTBase tag, DataOutputStream out) throws IOException {
    int type = tag.getType();
    out.writeByte(type);
    if (type == 10) {
      Map<?, ?> map = (Map<?, ?>) ClientstepReflect.get(tag, NBTTagCompound.class,
          "@f:net/minecraft/src/NBTTagCompound:tagMap");
      TreeMap<String, NBTBase> sorted = new TreeMap<String, NBTBase>();
      for (Map.Entry<?, ?> entry : map.entrySet())
        sorted.put((String) entry.getKey(), (NBTBase) entry.getValue());
      for (Map.Entry<String, NBTBase> entry : sorted.entrySet()) {
        out.writeUTF(entry.getKey());
        writeTag(entry.getValue(), out);
      }
      out.writeByte(0);
    } else if (type == 9) {
      List<?> list = (List<?>) ClientstepReflect.get(tag, NBTTagList.class,
          "@f:net/minecraft/src/NBTTagList:tagList");
      byte elemType = ((Byte) ClientstepReflect.get(tag, NBTTagList.class,
          "@f:net/minecraft/src/NBTTagList:tagType")).byteValue();
      out.writeByte(elemType);
      out.writeInt(list.size());
      for (int i = 0; i < list.size(); i++)
        writeTag((NBTBase) list.get(i), out);
    } else {
      tag.writeTagContents(out);
    }
  }

  private String[] resolve(String kind, String token) {
    List<String[]> rows = named.get(kind + " " + token);
    if ((rows == null || rows.isEmpty()) && kind.equals("item"))
      rows = named.get("block " + token);
    ClientstepScript.require(rows != null && rows.size() == 1,
        "namespaced " + kind + " id must name one registration: " + token);
    return rows.get(0);
  }

  private static void addRow(List<String[]> rows, String kind, int raw, String key, Class<?> type) {
    rows.add(new String[] {kind, raw < 0 ? "-" : Integer.toString(raw),
        ClientstepLoaderHooks.owner(type) + ":" + (key == null ? "unnamed" : key),
        type.getName().replace('.', '/')});
  }

  private static String strip(String name, String prefix) {
    if (name == null)
      return null;
    return name.startsWith(prefix) ? name.substring(prefix.length()) : name;
  }
}
