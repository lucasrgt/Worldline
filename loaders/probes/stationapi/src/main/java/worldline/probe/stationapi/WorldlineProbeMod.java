package worldline.probe.stationapi;

import java.lang.invoke.MethodHandles;
import net.mine_diver.unsafeevents.listener.EventListener;
import net.minecraft.block.Block;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.modificationstation.stationapi.api.event.block.entity.BlockEntityRegisterEvent;
import net.modificationstation.stationapi.api.event.entity.EntityRegisterEvent;
import net.modificationstation.stationapi.api.event.init.InitFinishedEvent;
import net.modificationstation.stationapi.api.event.recipe.RecipeRegisterEvent;
import net.modificationstation.stationapi.api.event.registry.BlockRegistryEvent;
import net.modificationstation.stationapi.api.event.registry.EntityHandlerRegistryEvent;
import net.modificationstation.stationapi.api.event.registry.ItemRegistryEvent;
import net.modificationstation.stationapi.api.event.registry.MessageListenerRegistryEvent;
import net.modificationstation.stationapi.api.event.world.gen.WorldGenEvent;
import net.modificationstation.stationapi.api.mod.entrypoint.EntrypointManager;
import net.modificationstation.stationapi.api.network.packet.MessagePacket;
import net.modificationstation.stationapi.api.network.packet.PacketHelper;
import net.modificationstation.stationapi.api.recipe.CraftingRegistry;
import net.modificationstation.stationapi.api.util.Identifier;
import net.modificationstation.stationapi.api.util.Namespace;

/** First-party StationAPI probe exercising namespaced registries, worldgen, and 0xFE packets. */
public final class WorldlineProbeMod {
    public static final String VERSION = "1.0.0";
    public static final int ORE_Y_BASE = 32;
    public static final Namespace NAMESPACE = Namespace.resolve();
    public static final Identifier BLOCK_ID = NAMESPACE.id("probe_block");
    public static final Identifier ITEM_ID = NAMESPACE.id("probe_item");
    public static final Identifier BLOCK_ENTITY_ID = NAMESPACE.id("probe_block_entity");
    public static final Identifier ENTITY_ID = NAMESPACE.id("probe_walker");
    public static final Identifier MESSAGE_ID = NAMESPACE.id("probe_event");

    public static ProbeBlock probeBlock;
    public static ProbeItem probeItem;
    private static int messagesSent;
    private static int messagesReceived;

    static {
        EntrypointManager.registerLookup(MethodHandles.lookup());
    }

    @EventListener
    public void registerBlocks(BlockRegistryEvent event) {
        probeBlock = new ProbeBlock(BLOCK_ID);
    }

    @EventListener
    public void registerItems(ItemRegistryEvent event) {
        probeItem = new ProbeItem(ITEM_ID);
    }

    @EventListener
    public void registerBlockEntities(BlockEntityRegisterEvent event) {
        event.register(BLOCK_ENTITY_ID, ProbeBlockEntity.class);
    }

    @EventListener
    public void registerEntities(EntityRegisterEvent event) {
        event.register(ENTITY_ID, ProbeWalkerEntity.class);
    }

    @EventListener
    public void registerEntityHandlers(EntityHandlerRegistryEvent event) {
        event.register(ENTITY_ID, ProbeWalkerEntity::new);
    }

    @EventListener
    public void registerRecipes(RecipeRegisterEvent event) {
        RecipeRegisterEvent.Vanilla type = RecipeRegisterEvent.Vanilla.fromType(event.recipeId);
        if (type == RecipeRegisterEvent.Vanilla.CRAFTING_SHAPED && probeItem != null) {
            CraftingRegistry.addShapedRecipe(new ItemStack(probeItem, 1),
                    " # ", "#X#", " # ", '#', Block.COBBLESTONE, 'X', Item.REDSTONE);
        }
    }

    @EventListener
    public void registerMessages(MessageListenerRegistryEvent event) {
        event.register(NAMESPACE).accept(MESSAGE_ID.path, this::handleProbeMessage);
    }

    @EventListener
    public void decorateChunk(WorldGenEvent.ChunkDecoration event) {
        if (probeBlock == null) {
            return;
        }
        int x = event.x + 7;
        int z = event.z + 7;
        int offset = Math.floorMod(event.x * 31 + event.z * 17, 16);
        int y = ORE_Y_BASE + offset;
        if (event.world.getBlockId(x, y, z) == Block.STONE.id) {
            event.world.setBlockWithoutNotifyingNeighbors(x, y, z, probeBlock.id);
        }
    }

    @EventListener
    public void onInitFinished(InitFinishedEvent event) {
        System.out.println("WORLDLINE_STATIONAPI_PROBE_REGISTERED mod=" + NAMESPACE
                + " version=" + VERSION + " block=" + BLOCK_ID + " item=" + ITEM_ID
                + " blockEntity=" + BLOCK_ENTITY_ID + " entity=" + ENTITY_ID
                + " message=" + MESSAGE_ID + " packetId=0xFE oreYBase=" + ORE_Y_BASE);
    }

    public static void sendProbeMessage(PlayerEntity player, int sequence, String eventName) {
        if (player == null) {
            return;
        }
        MessagePacket message = new MessagePacket(MESSAGE_ID);
        message.ints = new int[] {
            probeBlock == null ? -1 : probeBlock.id,
            probeItem == null ? -1 : probeItem.id,
            sequence
        };
        message.floats = new float[] { 1.0F };
        message.strings = new String[] { MESSAGE_ID.toString(), eventName };
        PacketHelper.sendTo(player, message);
        messagesSent++;
        System.out.println("WORLDLINE_STATIONAPI_PROBE_PACKET_TX packetId=0xFE id=" + MESSAGE_ID
                + " event=" + eventName + " count=" + messagesSent);
    }

    private void handleProbeMessage(PlayerEntity player, MessagePacket message) {
        messagesReceived++;
        int intCount = message.ints == null ? 0 : message.ints.length;
        String eventName = (message.strings != null && message.strings.length > 1)
                ? message.strings[1] : "unknown";
        System.out.println("WORLDLINE_STATIONAPI_PROBE_PACKET_RX packetId=0xFE id=" + MESSAGE_ID
                + " ints=" + intCount + " event=" + eventName + " count=" + messagesReceived);
    }
}
