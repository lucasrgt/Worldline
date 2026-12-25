package worldline.b173;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.src.Block;
import net.minecraft.src.Chunk;
import net.minecraft.src.ChunkLoader;
import net.minecraft.src.CompressedStreamTools;
import net.minecraft.src.IChunkLoader;
import net.minecraft.src.ISaveHandler;
import net.minecraft.src.NBTTagCompound;
import net.minecraft.src.World;
import net.minecraft.src.WorldInfo;
import net.minecraft.src.WorldProvider;

/** Deterministic in-memory persistence boundary for the b1.7.3 client. */
@SuppressWarnings("rawtypes")
final class B173MemoryWorld implements ISaveHandler, IChunkLoader {
    private static final int HEIGHT = 128;
    private static final int STONE_TOP = 64, GROUND = 8;
    private final WorldInfo info;
    private final B173VirtualFileSystem files;
    private final Map<String, byte[]> chunks = new HashMap<>();
    private final B173Terrain terrain;
    private byte[] level;

    B173MemoryWorld(long seed, String name, B173VirtualFileSystem files, B173Terrain terrain) {
        info = new WorldInfo(seed, name);
        if (terrain == B173Terrain.GENERATED) info.setSpawn(0, 64, 0);
        else info.setSpawn(8, 65, 8);
        this.files = files; this.terrain = terrain;
    }

    boolean generated() { return terrain == B173Terrain.GENERATED; }

    public WorldInfo loadWorldInfo() {
        files.record("world.loadInfo");
        return level == null ? info : new WorldInfo(read(level));
    }
    public void func_22150_b() { files.record("world.lock"); }
    public IChunkLoader getChunkLoader(WorldProvider provider) { return this; }
    public void saveWorldInfoAndPlayer(WorldInfo worldInfo, List players) {
        files.record("world.savePlayers");
        level = bytes(worldInfo.getNBTTagCompoundWithPlayer(players));
    }
    public void saveWorldInfo(WorldInfo worldInfo) { files.record("world.saveInfo"); }
    public File func_28113_a(String name) { files.record("world.file"); return null; }

    public Chunk loadChunk(World world, int chunkX, int chunkZ) throws IOException {
        files.record("chunk.load");
        byte[] saved = chunks.get(key(world, chunkX, chunkZ));
        if (saved != null) return kept(ChunkLoader.loadChunkIntoWorldFromCompound(world, read(saved)));
        if (generated()) return null;
        byte[] blocks = new byte[16 * HEIGHT * 16];
        if (terrain == B173Terrain.EMPTY) {
            if (chunkX == 0 && chunkZ == 0)
                blocks[GROUND << 11 | GROUND << 7 | STONE_TOP] = (byte) Block.bedrock.blockID;
        } else for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y <= STONE_TOP; y++) {
                    blocks[x << 11 | z << 7 | y] =
                            (byte) (y == 0 ? Block.bedrock.blockID : Block.stone.blockID);
                }
            }
        }
        Chunk chunk = new Chunk(world, blocks, chunkX, chunkZ);
        chunk.isTerrainPopulated = true;
        chunk.func_1024_c();
        return kept(chunk);
    }

    /** The game's own autosave leaves the chunks alone; only {@link #write} saves them. */
    private static Chunk kept(Chunk chunk) { chunk.neverSave = true; return chunk; }

    /** Saves the world as {@code World.saveWorld} does, with every loaded chunk. */
    void write(World world) {
        List<Chunk> loaded = new ArrayList<>();
        for (long key : B173Chunks.loaded(world))
            loaded.add(world.getChunkFromChunkCoords((int) (key >> 32), (int) key));
        for (Chunk chunk : loaded) { chunk.neverSave = false; chunk.isModified = true; }
        world.saveWorld(true, null);
        for (Chunk chunk : loaded) kept(chunk);
    }

    public void saveChunk(World world, Chunk chunk) throws IOException {
        files.record("chunk.save");
        NBTTagCompound tag = new NBTTagCompound();
        ChunkLoader.storeChunkInCompound(chunk, world, tag);
        chunks.put(key(world, chunk.xPosition, chunk.zPosition), bytes(tag));
    }

    private static String key(World world, int chunkX, int chunkZ) {
        return world.worldProvider.worldType + "/" + chunkX + "/" + chunkZ;
    }

    private static byte[] bytes(NBTTagCompound tag) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try { CompressedStreamTools.func_1139_a(tag, new DataOutputStream(bytes)); }
        catch (IOException error) { throw new UncheckedIOException(error); }
        return bytes.toByteArray();
    }

    private static NBTTagCompound read(byte[] bytes) {
        try { return CompressedStreamTools.func_1141_a(new DataInputStream(new ByteArrayInputStream(bytes))); }
        catch (IOException error) { throw new UncheckedIOException(error); }
    }
    public void saveExtraChunkData(World world, Chunk chunk) throws IOException {
        files.record("chunk.saveExtra");
    }
    public void func_814_a() { files.record("chunk.flush"); }
    public void saveExtraData() { files.record("chunk.saveAll"); }
}
