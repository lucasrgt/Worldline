import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** The official names of what {@link LockstepParts} and its two neighbours reach by reflection. */
final class OfficialLockstepPartNames {
  private static final String[] NAMES = {
      "AxisAlignedBB=cz", "AxisAlignedBB.getBoundingBox()=a", "Block=na", "Block.sand=F", "Block.torchWood=ar",
      "BlockSand=ei", "BlockSand.tryToFall()=g", "BlockTorch=np", "BlockTorch.updateTick()=a", "Chunk=hi",
      "Chunk.chunkTileEntityMap=l", "Chunk.xPosition=j", "Chunk.zPosition=k", "ChunkCache=dd",
      "ChunkCache.getBlockMetadata()=c", "ChunkLoader=mg", "ChunkLoader.loadChunkIntoWorldFromCompound()=a",
      "ChunkLoader.storeChunkInCompound()=a", "ConsoleLogFormatter=oh", "ConvertProgressUpdater=br",
      "ConvertProgressUpdater.lastTimeMillis=b", "ConvertProgressUpdater.setLoadingProgress()=a", "Entity=lq",
      "Entity.distanceWalkedModified=bm", "Entity.entityId=aG", "Entity.moveEntity()=a",
      "Entity.setLocationAndAngles()=c", "EntityPig=oc", "EntitySnowball=be", "EnumSkyBlock=co",
      "EnumSkyBlock.Block=b", "GuiLogOutputHandler=ci", "GuiStatsComponent=gy",
      "GuiStatsComponent.displayStrings=c", "GuiStatsComponent.updateStats()=a", "IUpdatePlayerListBox=dg",
      "IUpdatePlayerListBox.update()=a", "IWorldAccess=jp", "MinecraftServer.commands=s",
      "MinecraftServer.field_9010_p=r", "MinecraftServer.func_6022_a()=a",
      "MinecraftServer.initiateShutdown()=a", "MinecraftServer.networkServer=c",
      "MinecraftServer.serverRunning=q", "MinecraftServer.serverStopped=g", "MinecraftServer.worldMngr=e",
      "NBTTagCompound=iq", "NBTTagCompound.tagMap=a", "NetLoginHandler=ee",
      "NetLoginHandler.finishedProcessing=c", "NetLoginHandler.netManager=b", "NetworkAcceptThread=ld",
      "NetworkListenThread=cu", "NetworkListenThread.field_973_b=b", "NetworkListenThread.pendingConnections=g",
      "NetworkListenThread.serverSocket=d", "NetworkManager=jl", "NetworkManager.addToSendQueue()=a",
      "NetworkManager.chunkDataPackets=o", "NetworkManager.dataPackets=n", "NetworkManager.isRunning=l",
      "NetworkManager.isServerTerminating=q", "NetworkManager.isTerminating=t", "NetworkManager.netHandler=p",
      "NetworkManager.networkShutdown()=a", "NetworkManager.processReadPackets()=b",
      "NetworkManager.readPacket()=g", "NetworkManager.readPackets=m", "NetworkManager.readThread=s",
      "NetworkManager.remoteSocketAddress=i", "NetworkManager.sendPacket()=f",
      "NetworkManager.sendQueueByteLength=x", "NetworkManager.sendQueueLock=g",
      "NetworkManager.socketInputStream=j", "NetworkManager.socketOutputStream=k",
      "NetworkManager.terminationReason=u", "NetworkManager.timeSinceLastRead=w",
      "NetworkManager.writeThread=r", "NetworkMasterThread=ow", "NetworkReaderThread=oy",
      "NetworkWriterThread=oz", "Packet=gt", "Packet0KeepAlive=hs", "Packet24MobSpawn=gf",
      "Packet24MobSpawn.writePacketData()=a", "PlayerListBox=i", "RegionFile=jx", "RegionFile.close()=b",
      "RegionFileCache=kq", "RegionFileCache.field_22125_a=a", "RegionFileCache.func_22122_a()=a",
      "RegionFileCache.func_22123_a()=a", "ServerGUI=nf", "ServerGuiCommandListener=r", "ServerWindowAdapter=q",
      "ThreadCommandReader=bs", "ThreadMonitorConnection=ox", "World=dj", "World.addWorldAccess()=a",
      "World.getBlockLightValue_do()=a", "World.getBlockMetadata()=c", "World.getChunkFromChunkCoords()=c",
      "World.getIsAnyLiquid()=c", "World.getSavedLightValue()=a", "World.setBlock()=b",
      "World.setBlockMetadata()=d", "World.setBlockMetadataWithNotify()=c", "World.setLightValue()=b"
  };

  private OfficialLockstepPartNames() {
  }

  static Map<String, String> table() {
    Map<String, String> table = new HashMap<>();
    for (String entry : NAMES)
      table.put(entry.substring(0, entry.indexOf('=')), entry.substring(entry.indexOf('=') + 1));
    return Collections.unmodifiableMap(table);
  }
}
