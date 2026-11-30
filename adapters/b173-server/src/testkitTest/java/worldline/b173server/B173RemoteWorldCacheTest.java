package worldline.b173server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.zip.Deflater;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.RemoteWorldView;

/**
 * Feeds the cache the Packet50/51 bytes the Beta 1.7.3 server writes. When ten or more blocks of
 * one chunk change in one tick, the server sends a Packet51 sub-volume instead of Packet52.
 */
final class B173RemoteWorldCacheTest {
    private B173RemoteWorldCacheTest() { }

    static void verify() throws IOException {
        B173RemoteWorldCache cache = new B173RemoteWorldCache();
        cache.preChunk(stream(out -> { out.writeInt(-1); out.writeInt(2); out.writeBoolean(true); }));
        require(cache.accept(B173ChunkCodec.read(stream(out -> chunk(out, -16, 0, 32, 16, 128, 16, 1)))),
                "full Packet51 was not stored");
        // Column x=-11, z=35, y=60..73: the shape of a vertical run of ten or more changes.
        require(!cache.accept(B173ChunkCodec.read(stream(out -> chunk(out, -11, 60, 35, 1, 14, 1, 9)))),
                "partial Packet51 reported as a full chunk");
        RemoteWorldView view = cache.snapshot();
        require(view.blockAt(-11, 60, 35).equals(new BlockState(9, 9))
                        && view.blockAt(-11, 73, 35).equals(new BlockState(9, 9)),
                "partial Packet51 ids or metadata were not merged");
        require(view.blockAt(-11, 59, 35).equals(new BlockState(1, 1))
                        && view.blockAt(-11, 74, 35).equals(new BlockState(1, 1))
                        && view.blockAt(-12, 60, 35).equals(new BlockState(1, 1)),
                "partial Packet51 changed blocks outside its sub-volume");
        require(view.chunkAt(-1, 2).blockLightAt(5, 61, 3) == 9
                        && view.chunkAt(-1, 2).skyLightAt(5, 61, 3) == 9
                        && view.chunkAt(-1, 2).skyLightAt(5, 59, 3) == 1,
                "partial Packet51 light planes were not merged");
        require(cache.changes() == 1 && cache.matches(new BlockPosition(-11, 66, 35), new BlockState(9, 9)),
                "partial Packet51 merge was not counted");
        try {
            cache.accept(B173ChunkCodec.read(stream(out -> chunk(out, -2, 60, 35, 4, 2, 1, 9))));
            throw new AssertionError("partial Packet51 across a chunk border was accepted");
        } catch (IOException expected) {
            require(expected.getMessage().contains("crosses"), "unexpected cross-chunk failure");
        }
    }

    /** Writes Packet51 fields after the id: every id, nibble and light value is {@code fill}. */
    private static void chunk(DataOutputStream out, int x, int y, int z, int width, int height,
            int depth, int fill) throws IOException {
        int volume = width * height * depth;
        byte[] raw = new byte[volume * 5 / 2];
        java.util.Arrays.fill(raw, 0, volume, (byte) fill);
        java.util.Arrays.fill(raw, volume, raw.length, (byte) (fill | fill << 4));
        Deflater deflater = new Deflater();
        deflater.setInput(raw); deflater.finish();
        byte[] compressed = new byte[raw.length + 64];
        int length = deflater.deflate(compressed); deflater.end();
        out.writeInt(x); out.writeShort(y); out.writeInt(z);
        out.writeByte(width - 1); out.writeByte(height - 1); out.writeByte(depth - 1);
        out.writeInt(length); out.write(compressed, 0, length);
    }

    private interface Body { void write(DataOutputStream out) throws IOException; }

    private static DataInputStream stream(Body body) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        body.write(out); out.flush();
        return new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
