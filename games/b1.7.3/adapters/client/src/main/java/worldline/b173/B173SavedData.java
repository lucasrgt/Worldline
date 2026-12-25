package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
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

/** The game's saved tags as plain Java values; see {@code GameWorld.savedData}. */
final class B173SavedData {
    private B173SavedData() {}

    static Map<String, Object> of(NBTTagCompound compound) {
        Map<String, Object> values = new TreeMap<>();
        for (Object tag : compound.func_28110_c()) values.put(((NBTBase) tag).getKey(), value((NBTBase) tag));
        return Collections.unmodifiableMap(values);
    }

    private static Object value(NBTBase tag) {
        if (tag instanceof NBTTagCompound) return of((NBTTagCompound) tag);
        if (tag instanceof NBTTagList) return list((NBTTagList) tag);
        if (tag instanceof NBTTagByte) return (int) ((NBTTagByte) tag).byteValue;
        if (tag instanceof NBTTagShort) return (int) ((NBTTagShort) tag).shortValue;
        if (tag instanceof NBTTagInt) return ((NBTTagInt) tag).intValue;
        if (tag instanceof NBTTagLong) return ((NBTTagLong) tag).longValue;
        if (tag instanceof NBTTagFloat) return ((NBTTagFloat) tag).floatValue;
        if (tag instanceof NBTTagDouble) return ((NBTTagDouble) tag).doubleValue;
        if (tag instanceof NBTTagString) return ((NBTTagString) tag).stringValue;
        if (tag instanceof NBTTagByteArray) return ((NBTTagByteArray) tag).byteArray.clone();
        throw new IllegalStateException("unknown saved tag type " + tag.getType());
    }

    private static List<Object> list(NBTTagList tags) {
        List<Object> values = new ArrayList<>();
        for (int index = 0; index < tags.tagCount(); index++) values.add(value(tags.tagAt(index)));
        return Collections.unmodifiableList(values);
    }
}
