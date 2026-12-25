package worldline.b173;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.src.NBTBase;
import net.minecraft.src.NBTTagByte;
import net.minecraft.src.NBTTagByteArray;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.NBTTagDouble;
import net.minecraft.src.NBTTagFloat;
import net.minecraft.src.NBTTagInt;
import net.minecraft.src.NBTTagList;
import net.minecraft.src.NBTTagLong;
import net.minecraft.src.NBTTagShort;
import net.minecraft.src.NBTTagString;

/** Plain Java values as the game's saved tags: the way back of {@link B173SavedData}. */
final class B173TagWriter {
    private static final Map<String, NBTBase> KEYS = new HashMap<>();

    static {
        for (String key : new String[] {"Slot", "Count", "note", "extending"}) KEYS.put(key, new NBTTagByte());
        for (String key : new String[] {"id", "Damage", "BurnTime", "CookTime", "Delay"})
            KEYS.put(key, new NBTTagShort());
        KEYS.put("progress", new NBTTagFloat());
    }

    private B173TagWriter() {}

    /** Writes the values over those of {@code tag}; each key keeps the type it has there. */
    static void merge(NBTTagCompound tag, Map<String, Object> values) {
        for (Map.Entry<String, Object> entry : values.entrySet())
            tag.setTag(entry.getKey(), tag(entry.getKey(), entry.getValue(), existing(tag, entry.getKey())));
    }

    private static NBTBase existing(NBTTagCompound tag, String key) {
        for (Object value : tag.func_28110_c()) if (((NBTBase) value).getKey().equals(key)) return (NBTBase) value;
        return KEYS.get(key);
    }

    private static NBTBase tag(String key, Object value, NBTBase type) {
        if (value instanceof Map) return compound((Map<?, ?>) value);
        if (value instanceof List) return list(key, (List<?>) value);
        if (value instanceof String) return new NBTTagString((String) value);
        if (value instanceof byte[]) return new NBTTagByteArray(((byte[]) value).clone());
        if (value instanceof Number) return number(key, (Number) value, type);
        throw new IllegalArgumentException(key + " cannot be saved: " + value);
    }

    private static NBTTagCompound compound(Map<?, ?> values) {
        NBTTagCompound tag = new NBTTagCompound();
        for (Map.Entry<?, ?> entry : values.entrySet()) {
            String key = (String) entry.getKey();
            tag.setTag(key, tag(key, entry.getValue(), KEYS.get(key)));
        }
        return tag;
    }

    private static NBTTagList list(String key, List<?> values) {
        NBTTagList tags = new NBTTagList();
        for (Object value : values) tags.setTag(tag(key, value, null));
        return tags;
    }

    /** A value of another Java type than Integer or Double was given that type on purpose. */
    private static NBTBase number(String key, Number value, NBTBase type) {
        boolean plain = value instanceof Integer || value instanceof Double;
        if (value instanceof Byte || plain && type instanceof NBTTagByte)
            return new NBTTagByte((byte) whole(key, value, Byte.MIN_VALUE, Byte.MAX_VALUE));
        if (value instanceof Short || plain && type instanceof NBTTagShort)
            return new NBTTagShort((short) whole(key, value, Short.MIN_VALUE, Short.MAX_VALUE));
        if (value instanceof Long || plain && type instanceof NBTTagLong) return new NBTTagLong(value.longValue());
        if (value instanceof Float || plain && type instanceof NBTTagFloat) return new NBTTagFloat(value.floatValue());
        if (value instanceof Double || type instanceof NBTTagDouble) return new NBTTagDouble(value.doubleValue());
        return new NBTTagInt(value.intValue());
    }

    private static long whole(String key, Number value, long lowest, long highest) {
        long whole = value.longValue();
        if (whole != value.doubleValue() || whole < lowest || whole > highest)
            throw new IllegalArgumentException(key + " must be a whole number from " + lowest + " to " + highest
                    + ", not " + value);
        return whole;
    }
}
