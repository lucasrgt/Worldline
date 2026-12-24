package net.minecraft.src;

import java.io.IOException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The packet sequence the client saw, for the {@code net} lines of a connect-mode trace. The
 * connection's three queues (already wrapped by WireNetCounter) are wrapped once more: a packet is
 * written when {@code NetworkManager.processReadPackets} takes it from the read queue to handle it
 * ({@code <}, server to client) and when the writer's {@code sendPacket} takes it from the data or
 * chunk queue to put it on the socket ({@code >}, client to server, in wire order). Both happen on
 * the main thread inside {@code runTick}, so the order is the order the game handled them.
 */
final class ClientstepNet {
  private final List<String> seen = Collections.synchronizedList(new ArrayList<>());
  private int hold; // ticks for which nothing more reaches the game
  private int holdAfter = -1, holdNext; // hold for holdNext ticks once a packet of this number is handled
  /** Chunks a handled Packet51MapChunk wrote this tick (chunk x in the high half), main thread only. */
  final java.util.Set<Long> mapped = new java.util.HashSet<>();

  /**
   * A slow line: for TICKS ticks the packets the client has read stay in its queue, from now on or,
   * with a packet number, from the moment the game handles a packet of that number.
   */
  void hold(int ticks, int packet) {
    ClientstepScript.require(ticks > 0 && ticks <= 1000 && hold == 0 && holdAfter < 0,
        "hold is 1..1000, one at a time");
    if (packet < 0) {
      hold = ticks;
    } else {
      holdAfter = packet;
      holdNext = ticks;
    }
  }

  void tick() {
    if (hold > 0)
      hold--;
  }

  void attach(Object manager) {
    Class<?> type = NetworkManager.class;
    String read = "@f:net/minecraft/src/NetworkManager:readPackets";
    String data = "@f:net/minecraft/src/NetworkManager:dataPackets";
    String chunk = "@f:net/minecraft/src/NetworkManager:chunkDataPackets";
    ClientstepReflect.set(manager, type, read, new Recorded(list(manager, read), "<"));
    ClientstepReflect.set(manager, type, data, new Recorded(list(manager, data), ">"));
    ClientstepReflect.set(manager, type, chunk, new Recorded(list(manager, chunk), ">"));
  }

  /** {@code net < 0xID SIZE} / {@code net > 0xID SIZE} lines in handling order, then cleared. */
  void observe(ClientstepObserver out) throws IOException {
    List<String> lines;
    synchronized (seen) {
      lines = new ArrayList<>(seen);
      seen.clear();
    }
    for (String line : lines)
      out.line("net " + line);
  }

  private static List<?> list(Object manager, String marker) {
    return (List<?>) ClientstepReflect.get(manager, NetworkManager.class, marker);
  }

  /** Delegates to the synchronized queue; records the packet a remove hands out. */
  private final class Recorded extends AbstractList<Object> {
    private final List<?> inner;
    private final String direction;

    Recorded(List<?> inner, String direction) {
      this.inner = inner;
      this.direction = direction;
    }

    @Override
    public Object get(int index) {
      return inner.get(index);
    }

    @Override
    public int size() {
      return inner.size();
    }

    @Override
    public boolean isEmpty() {
      return hold > 0 && direction.equals("<") || inner.isEmpty();
    }

    @Override
    public boolean add(Object element) { // the queue holds packets; List<?> takes no element
      return (Boolean) ClientstepWire.call(inner, List.class, "add", new Class<?>[] {Object.class}, element);
    }

    @Override
    public void add(int index, Object element) {
      ClientstepWire.call(inner, List.class, "add", new Class<?>[] {int.class, Object.class}, index, element);
    }

    @Override
    public Object set(int index, Object element) {
      return ClientstepWire.call(inner, List.class, "set", new Class<?>[] {int.class, Object.class}, index, element);
    }

    @Override
    public Object remove(int index) {
      Packet packet = (Packet) inner.remove(index);
      if (packet instanceof Packet51MapChunk) {
        Packet51MapChunk map = (Packet51MapChunk) packet;
        for (int x = map.xPosition >> 4; x <= (map.xPosition + map.xSize - 1) >> 4; x++)
          for (int z = map.zPosition >> 4; z <= (map.zPosition + map.zSize - 1) >> 4; z++)
            mapped.add(((long) x << 32) | (z & 0xffffffffL));
      }
      if (direction.equals("<") && packet.getPacketId() == holdAfter) {
        hold = holdNext;
        holdAfter = -1;
      }
      seen.add(direction + " " + String.format("0x%02X", packet.getPacketId()) + " " + packet.getPacketSize());
      return packet;
    }
  }
}
