package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * {@code stored WHAT ... EDIT...}: the game writes a thing as its save would hold it, the edits change that
 * tag, and the game's own reader takes it back. So a script meets the values that only a changed or damaged save
 * holds. An edit is {@code -PATH} (the name is gone) or {@code PATH=TYPE:VALUE}; a path walks compounds by name and
 * lists by index, as in {@code Items/0/Slot=b:99}. The line ends with a digest of what the reader made.
 */
final class ClientstepStored {
  private ClientstepStored() {
  }

  /** Places are relative to the script's origin, as in {@code fill}; numbers inside an edit are the save's own. */
  static String apply(net.minecraft.client.Minecraft mc, int[] origin, String[] op) {
    World world = mc.theWorld;
    NBTTagCompound tag = new NBTTagCompound();
    switch (op[1]) {
      case "entity": { // KIND X Y Z EDIT...
        Entity made = EntityList.createEntityInWorld(op[2], world);
        made.setPosition(origin[0] + Double.parseDouble(op[3]), origin[1] + Double.parseDouble(op[4]),
            origin[2] + Double.parseDouble(op[5]));
        if (made instanceof EntityPainting)
          ((EntityPainting) made).art = EnumArt.Kebab; // a new one has no picture yet and cannot be written
        ClientstepScript.require(made.addEntityID(tag), "the game does not store " + op[2]);
        Entity read = EntityList.createEntityFromNBT(edit(tag, op, 6), world);
        if (read == null)
          return line(op, "none");
        ClientstepScript.require(world.entityJoinedWorld(read), "no loaded chunk for " + op[2]);
        NBTTagCompound back = new NBTTagCompound();
        read.writeToNBT(back);
        return line(op, digest(back));
      }
      case "painting": // the client's painting packet reader takes a name
        try {
          EntityPainting made = new EntityPainting(world, origin[0], origin[1] + 12, origin[2], 0, op[2]);
          return line(op, made.art.title);
        } catch (NullPointerException error) {
          return line(op, "failed: " + error.getClass().getName());
        }
      case "entity-number": // the client's spawn packet reader takes a number
        return line(op, EntityList.createEntity(Integer.parseInt(op[2]), world) == null ? "none" : "made");
      case "tile": { // X Y Z EDIT...
        int x = origin[0] + Integer.parseInt(op[2]), y = origin[1] + Integer.parseInt(op[3]);
        int z = origin[2] + Integer.parseInt(op[4]);
        TileEntity old = world.getBlockTileEntity(x, y, z);
        ClientstepScript.require(old != null, "no block entity at " + x + " " + y + " " + z);
        old.writeToNBT(tag);
        TileEntity read = TileEntity.createAndLoadEntity(edit(tag, op, 5));
        if (read == null)
          return line(op, "none");
        world.setBlockTileEntity(x, y, z, read);
        NBTTagCompound back = new NBTTagCompound();
        read.writeToNBT(back);
        return line(op, digest(back));
      }
      case "player": { // EDIT...
        mc.thePlayer.writeToNBT(tag);
        mc.thePlayer.readFromNBT(edit(tag, op, 2));
        NBTTagCompound back = new NBTTagCompound();
        mc.thePlayer.writeToNBT(back);
        return line(op, digest(back));
      }
      case "map": { // EDIT...
        MapData map = new MapData("map_stored");
        map.writeToNBT(tag);
        map.readFromNBT(edit(tag, op, 2));
        NBTTagCompound back = new NBTTagCompound();
        map.writeToNBT(back);
        return line(op, digest(back));
      }
      case "chunk": { // CX CZ EDIT...
        Chunk chunk = world.getChunkFromChunkCoords(Integer.parseInt(op[2]), Integer.parseInt(op[3]));
        ChunkLoader.storeChunkInCompound(chunk, world, tag);
        Chunk read = ChunkLoader.loadChunkIntoWorldFromCompound(world, edit(tag, op, 4));
        NBTTagCompound back = new NBTTagCompound();
        ChunkLoader.storeChunkInCompound(read, world, back);
        return line(op, digest(back));
      }
      case "level": { // EDIT...
        NBTTagCompound level = mc.theWorld.getWorldInfo().getNBTTagCompound();
        return line(op, digest(new WorldInfo(edit(level, op, 2)).getNBTTagCompound()));
      }
      default:
        throw new IllegalArgumentException("unknown stored thing: " + op[1]);
    }
  }

  private static String line(String[] op, String result) {
    return "i " + String.join(" ", op) + " -> " + result;
  }

  private static NBTTagCompound edit(NBTTagCompound tag, String[] op, int from) {
    for (int index = from; index < op.length; index++) {
      boolean gone = op[index].startsWith("-");
      int equals = op[index].indexOf('=');
      ClientstepScript.require(gone || equals > 0, "not an edit: " + op[index]);
      String[] path = (gone ? op[index].substring(1) : op[index].substring(0, equals)).split("/");
      NBTBase at = tag;
      for (int step = 0; step < path.length - 1; step++)
        at = at instanceof NBTTagList ? ((NBTTagList) at).tagAt(Integer.parseInt(path[step]))
            : (NBTBase) names((NBTTagCompound) at).get(path[step]);
      ClientstepScript.require(at != null, "no such tag: " + op[index]);
      put(at, path[path.length - 1], gone ? null : value(op[index].substring(equals + 1)));
    }
    return tag;
  }

  @SuppressWarnings("unchecked")
  private static void put(NBTBase at, String name, NBTBase value) {
    if (at instanceof NBTTagList) {
      List<Object> items = (List<Object>) ClientstepReflect.get(at, NBTTagList.class,
          "@f:net/minecraft/src/NBTTagList:tagList");
      int index = Integer.parseInt(name);
      if (value == null)
        items.remove(index);
      else if (index == items.size())
        ((NBTTagList) at).setTag(value); // one more; this also sets the type of an empty list
      else
        items.set(index, value);
    } else if (value == null) {
      ClientstepScript.require(names((NBTTagCompound) at).remove(name) != null, "no such tag: " + name);
    } else {
      ((NBTTagCompound) at).setTag(name, value);
    }
  }

  private static Map<?, ?> names(NBTTagCompound tag) {
    return (Map<?, ?>) ClientstepReflect.get(tag, NBTTagCompound.class,
        "@f:net/minecraft/src/NBTTagCompound:tagMap");
  }

  /** {@code b s i l f d}: a number; {@code t}: text; {@code a:LENGTH:BYTE}: bytes; {@code c list}: empty. */
  private static NBTBase value(String text) {
    String[] part = text.split(":", 3);
    switch (part[0]) {
      case "b": return new NBTTagByte(Byte.parseByte(part[1]));
      case "s": return new NBTTagShort(Short.parseShort(part[1]));
      case "i": return new NBTTagInt(Integer.parseInt(part[1]));
      case "l": return new NBTTagLong(Long.parseLong(part[1]));
      case "f": return new NBTTagFloat(Float.parseFloat(part[1]));
      case "d": return new NBTTagDouble(Double.parseDouble(part[1]));
      case "t": return new NBTTagString(part[1]);
      case "a": {
        byte[] bytes = new byte[Integer.parseInt(part[1])];
        Arrays.fill(bytes, Byte.parseByte(part[2]));
        return new NBTTagByteArray(bytes);
      }
      case "c": return new NBTTagCompound();
      case "list": return new NBTTagList();
      default: throw new IllegalArgumentException("unknown tag type: " + text);
    }
  }

  private static String digest(NBTTagCompound tag) {
    try {
      ByteArrayOutputStream bytes = new ByteArrayOutputStream();
      CompressedStreamTools.func_1139_a(tag, new DataOutputStream(bytes));
      StringBuilder hex = new StringBuilder();
      for (byte value : MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()))
        hex.append(Character.forDigit(value >> 4 & 15, 16)).append(Character.forDigit(value & 15, 16));
      return hex.substring(0, 16);
    } catch (IOException | java.security.NoSuchAlgorithmException error) {
      throw new IllegalStateException(error);
    }
  }
}
