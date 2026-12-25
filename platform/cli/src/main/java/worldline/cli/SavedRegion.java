package worldline.cli;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/** The blocks of a saved Beta 1.7.3 dimension, read from its {@code region} folder and never written. */
final class SavedRegion {
    private static final int SECTOR = 4096, WIDTH = 32, HEIGHT = 128, LONGEST = 1 << 24;
    private final Path folder;
    private final Map<Long, Map<?, ?>> chunks = new HashMap<>();

    SavedRegion(Path world) {
        folder = world.resolve("region");
        if (!Files.isDirectory(folder))
            throw new IllegalArgumentException(world + " is not a saved world: it has no region folder");
    }

    int id(int x, int y, int z) throws IOException { return bytes(x, z, "Blocks")[index(x, y, z)] & 255; }

    int metadata(int x, int y, int z) throws IOException {
        int index = index(x, y, z), pair = bytes(x, z, "Data")[index >> 1];
        return index % 2 == 0 ? pair & 15 : pair >> 4 & 15;
    }

    /** The data of the block entity there, as the file holds it, or null. */
    Map<?, ?> blockEntity(int x, int y, int z) throws IOException {
        for (Object entry : (List<?>) chunk(x, z).get("TileEntities")) {
            Map<?, ?> data = (Map<?, ?>) entry;
            if (data.get("x").equals(x) && data.get("y").equals(y) && data.get("z").equals(z)) return data;
        }
        return null;
    }

    private static int index(int x, int y, int z) {
        if (y < 0 || y >= HEIGHT) throw new IllegalArgumentException("y goes from 0 to 127, not " + y);
        return (x & 15) << 11 | (z & 15) << 7 | y;
    }

    private byte[] bytes(int x, int z, String name) throws IOException { return (byte[]) chunk(x, z).get(name); }

    private Map<?, ?> chunk(int x, int z) throws IOException {
        long key = (long) (x >> 4) << 32 | (z >> 4) & 0xffffffffL;
        Map<?, ?> chunk = chunks.get(key);
        if (chunk == null) chunks.put(key, chunk = read(x >> 4, z >> 4));
        return chunk;
    }

    private Map<?, ?> read(int x, int z) throws IOException {
        Path region = folder.resolve("r." + (x >> 5) + "." + (z >> 5) + ".mcr");
        if (!Files.isRegularFile(region)) throw missing(x, z);
        try (RandomAccessFile file = new RandomAccessFile(region.toFile(), "r")) {
            file.seek(((x & WIDTH - 1) + (z & WIDTH - 1) * WIDTH) * 4L);
            int sector = file.readInt() >>> 8;
            if (sector == 0) throw missing(x, z);
            file.seek((long) sector * SECTOR);
            int length = file.readInt() - 1, packing = file.readUnsignedByte();
            if (length < 0 || length > LONGEST) throw new IOException("chunk " + x + ", " + z + " is damaged");
            byte[] packed = new byte[length];
            file.readFully(packed);
            ByteArrayInputStream raw = new ByteArrayInputStream(packed);
            try (DataInputStream in = new DataInputStream(
                    packing == 1 ? new GZIPInputStream(raw) : new InflaterInputStream(raw))) {
                in.readUnsignedByte(); in.readUTF();
                return (Map<?, ?>) ((Map<?, ?>) tag(in, 10)).get("Level");
            }
        }
    }

    private static IllegalArgumentException missing(int x, int z) {
        return new IllegalArgumentException("the world has no saved chunk at x " + (x << 4) + ".." + ((x << 4) + 15)
                + ", z " + (z << 4) + ".." + ((z << 4) + 15));
    }

    private static Object tag(DataInputStream in, int type) throws IOException {
        switch (type) {
            case 1: return in.readByte();
            case 2: return in.readShort();
            case 3: return in.readInt();
            case 4: return in.readLong();
            case 5: return in.readFloat();
            case 6: return in.readDouble();
            case 7:
                byte[] bytes = new byte[in.readInt()];
                in.readFully(bytes);
                return bytes;
            case 8: return in.readUTF();
            case 9:
                int each = in.readUnsignedByte();
                List<Object> values = new ArrayList<>();
                for (int left = in.readInt(); left > 0; left--) values.add(tag(in, each));
                return values;
            case 10:
                Map<String, Object> named = new LinkedHashMap<>();
                for (int next = in.readUnsignedByte(); next != 0; next = in.readUnsignedByte()) {
                    String name = in.readUTF();
                    named.put(name, tag(in, next));
                }
                return named;
            default: throw new IOException("unknown tag type " + type);
        }
    }
}
