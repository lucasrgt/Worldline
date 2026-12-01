package net.minecraft.src;

import java.io.ByteArrayOutputStream;
import java.io.DataOutput;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.security.MessageDigest;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Deterministic canonical NBT serializer and SHA-256 digester for Minecraft 1.2.5 ItemStack and
 * TileEntity tags. Sorts compound keys so {@code NBTTagCompound.tagMap} hash order never leaks.
 */
final class ClientstepNbt {
  private static final String WRITE_MARKER =
      "@m:net/minecraft/src/NBTBase:write:(Ljava/io/DataOutput;)V";
  private static Method writeMethod;

  private ClientstepNbt() {
  }

  static String hash(NBTTagCompound tag) {
    if (tag == null) {
      return null;
    }
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    DataOutputStream out = new DataOutputStream(bytes);
    try {
      emit(tag, out);
      out.flush();
    } catch (IOException error) {
      throw new IllegalStateException("NBT serialization failed", error);
    }
    return hex(ClientstepReflect.sha256().digest(bytes.toByteArray())).substring(0, 16);
  }

  private static void emit(NBTBase tag, DataOutput out) throws IOException {
    byte id = tag.getId();
    out.writeByte(id);
    if (id == 10) {
      Map<?, ?> raw = (Map<?, ?>) ClientstepReflect.get(
          tag, NBTTagCompound.class, "@f:net/minecraft/src/NBTTagCompound:tagMap");
      TreeMap<String, NBTBase> sorted = new TreeMap<String, NBTBase>();
      for (Object entryObj : raw.entrySet()) {
        Map.Entry<?, ?> entry = (Map.Entry<?, ?>) entryObj;
        sorted.put((String) entry.getKey(), (NBTBase) entry.getValue());
      }
      out.writeInt(sorted.size());
      for (Map.Entry<String, NBTBase> entry : sorted.entrySet()) {
        out.writeUTF(entry.getKey());
        emit(entry.getValue(), out);
      }
      return;
    }
    if (id == 9) {
      List<?> items = (List<?>) ClientstepReflect.get(
          tag, NBTTagList.class, "@f:net/minecraft/src/NBTTagList:tagList");
      byte elemType = ((Byte) ClientstepReflect.get(
          tag, NBTTagList.class, "@f:net/minecraft/src/NBTTagList:tagType")).byteValue();
      out.writeByte(elemType);
      out.writeInt(items.size());
      for (Object item : items) {
        emit((NBTBase) item, out);
      }
      return;
    }
    writePayload(tag, out);
  }

  private static void writePayload(NBTBase tag, DataOutput out) throws IOException {
    try {
      if (writeMethod == null) {
        String name = WRITE_MARKER.substring(
            WRITE_MARKER.indexOf(':', 3) + 1, WRITE_MARKER.lastIndexOf(':'));
        writeMethod = NBTBase.class.getDeclaredMethod(name, DataOutput.class);
        writeMethod.setAccessible(true);
      }
      writeMethod.invoke(tag, out);
    } catch (ReflectiveOperationException error) {
      throw new IllegalStateException("cannot invoke NBTBase.write", error);
    }
  }

  static String hex(byte[] bytes) {
    StringBuilder text = new StringBuilder(bytes.length * 2);
    for (byte value : bytes) {
      text.append(Character.forDigit((value >> 4) & 15, 16))
          .append(Character.forDigit(value & 15, 16));
    }
    return text.toString();
  }

  static String sha(byte[] data) {
    return hex(ClientstepReflect.sha256().digest(data));
  }

  static String sha(String text) {
    MessageDigest md = ClientstepReflect.sha256();
    return hex(md.digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
  }
}
