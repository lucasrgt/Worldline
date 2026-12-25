package worldline.b173;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.src.Entity;
import net.minecraft.src.EntityItem;
import net.minecraft.src.IInventory;
import net.minecraft.src.World;
import worldline.api.BlockPosition;
import worldline.api.BlockState;
import worldline.api.GameEntity;
import worldline.api.GamePosition;
import worldline.api.GameWorld;
import worldline.api.ItemCensus;

/** Neutral live world handle over the controlled mapped world. */
final class B173World implements GameWorld {
    private final B173ClientBackend owner;
    private B173Player player;
    private final B173ModKeys keys = new B173ModKeys();

    B173World(B173ClientBackend owner, B173Player player) { this.owner = owner; this.player = player; }

    /** The player of the world after it was opened again; the names of the mods stay. */
    void player(B173Player value) { player = value; }

    @Override public long time() { return world().getWorldTime(); }

    @Override public boolean peaceful() { return world().difficultySetting <= 0; }

    @Override public BlockState block(BlockPosition position) {
        require(position);
        World world = world();
        return new BlockState(world.getBlockId(position.x(), position.y(), position.z()),
                world.getBlockMetadata(position.x(), position.y(), position.z()));
    }

    @Override public boolean setBlock(BlockPosition position, BlockState state) {
        require(position);
        if (state == null) throw new NullPointerException("state");
        return world().setBlockAndMetadataWithNotify(position.x(), position.y(), position.z(),
                state.legacyId(), state.metadata());
    }

    @Override public boolean setMetadata(BlockPosition position, int metadata) {
        require(position);
        if (metadata < 0 || metadata > 15) throw new IllegalArgumentException("metadata must be 0..15");
        World world = world();
        if (world.getBlockId(position.x(), position.y(), position.z()) == 0) return false;
        world.setBlockMetadataWithNotify(position.x(), position.y(), position.z(), metadata);
        return true;
    }

    @Override public List<GameEntity> entities() {
        List<GameEntity> result = new ArrayList<>();
        result.add(player);
        for (Object value : world().loadedEntityList) {
            Entity entity = (Entity) value;
            if (entity != player.entity) result.add(new B173Entity(owner, entity));
        }
        return Collections.unmodifiableList(result);
    }

    @Override public Set<Long> loadedChunks() { return B173Chunks.loaded(world()); }

    @Override public ItemCensus itemsInChunks(Set<Long> chunks) {
        return B173Chunks.items(world(), chunks);
    }

    @Override public ItemCensus blocksInChunks(Set<Long> chunks) {
        return B173Blocks.inChunks(world(), chunks);
    }

    @Override public worldline.api.WearCensus wear() {
        return B173Items.wear(world());
    }

    @Override public ItemCensus blocks() {
        return B173Blocks.census(world(), ((int) Math.floor(player.position().x())) >> 4,
                ((int) Math.floor(player.position().z())) >> 4);
    }

    @Override public ItemCensus items() {
        ItemCensus census = ItemCensus.empty();
        for (Object value : world().loadedEntityList) {
            if (value instanceof EntityItem) census = B173Items.add(census, ((EntityItem) value).item);
            else if (value instanceof IInventory && value != player.entity) {
                census = B173Items.add(census, (IInventory) value);
            }
        }
        for (Object value : world().loadedTileEntityList) {
            if (value instanceof IInventory) census = B173Items.add(census, (IInventory) value);
        }
        return census;
    }

    @Override public GameEntity spawn(String type, GamePosition position) {
        return B173Entities.spawn(owner, world(), type, position);
    }

    @Override public boolean remove(GameEntity entity) {
        if (entity == null) throw new NullPointerException("entity");
        return B173Entities.remove(world(), entity);
    }

    @Override public ItemCensus itemsAt(BlockPosition position) {
        return B173Entities.itemsAt(world(), position);
    }

    @Override public int containerSize(BlockPosition position) {
        return B173Containers.size(world(), position);
    }

    @Override public worldline.api.RemoteItemStack containerSlot(BlockPosition position, int slot) {
        return B173Containers.slot(world(), position, slot);
    }

    @Override public void setContainerSlot(BlockPosition position, int slot,
            worldline.api.RemoteItemStack stack) {
        B173Containers.set(world(), position, slot, stack);
    }

    B173ModKeys keys() { return keys; }

    @Override public List<String> modNames() { return B173ModNames.all(); }

    @Override public int blockId(String key) {
        if (key == null) throw new NullPointerException("key");
        return keys.blockId(key);
    }

    @Override public int itemId(String key) {
        if (key == null) throw new NullPointerException("key");
        return keys.itemId(key);
    }

    @Override public GameEntity spawnItem(worldline.api.RemoteItemStack stack, GamePosition position) {
        return new B173Entity(owner, B173Harvest.spawn(world(), stack, position));
    }

    @Override public boolean breakBlock(BlockPosition position, int toolItemId) {
        return B173Harvest.breakBlock(world(), owner.client().thePlayer, position, toolItemId);
    }

    @Override public List<worldline.api.RemoteItemStack> droppedItems() { return B173Harvest.dropped(world()); }

    @Override public String tileEntityId(BlockPosition position) {
        return B173Containers.tileEntityId(world(), position);
    }

    @Override public Map<String, Object> savedData(BlockPosition position) {
        return B173Containers.savedData(world(), position);
    }

    @Override public Map<String, Object> savedData(GameEntity entity) { return B173Entities.savedData(entity); }

    @Override public List<worldline.api.WorldEffect> sounds() { return owner.effects().sounds(); }

    @Override public List<worldline.api.WorldEffect> particles() { return owner.effects().particles(); }

    @Override public void loadChunk(int chunkX, int chunkZ) { B173Chunks.load(world(), chunkX, chunkZ); }

    @Override public String biome(int x, int z) {
        return world().getWorldChunkManager().getBiomeGenAt(x, z).biomeName;
    }

    @Override public void useBlock(BlockPosition position, worldline.api.BlockFace face) {
        require(position); B173Actions.use(owner.client(), position, face);
    }

    @Override public boolean randomTick(BlockPosition position) {
        require(position); return B173Actions.randomTick(world(), position);
    }

    @Override public boolean scheduledTick(BlockPosition position) {
        require(position); return B173Actions.scheduledTick(world(), position);
    }

    @Override public List<BlockPosition> movingBlocks() { return B173Actions.moving(world()); }

    @Override public BlockPosition power(BlockPosition position) {
        require(position); return B173Actions.power(world(), position);
    }

    private static void require(BlockPosition position) {
        if (position == null) throw new NullPointerException("position");
    }

    private World world() { return owner.client().theWorld; }
}
