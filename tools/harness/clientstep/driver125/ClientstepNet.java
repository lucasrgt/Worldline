package net.minecraft.src;

import java.io.IOException;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The packet sequence the 1.2.5 client saw, for the {@code net} lines of a connect-mode trace.
 * Wraps the three NetworkManager queues already wrapped by {@code WireNetCounter} so read and
 * writer handling order is captured on the main thread.
 */
final class ClientstepNet {
  private final List<String> seen = Collections.synchronizedList(new ArrayList<String>());
  /** Chunks a handled Packet51MapChunk wrote this tick (chunk x in the high half), main thread only. */
  final Set<Long> mapped = new HashSet<Long>();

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
      lines = new ArrayList<String>(seen);
      seen.clear();
    }
    for (String line : lines) {
      out.line("net " + line);
    }
  }

  private static List<?> list(Object manager, String marker) {
    return (List<?>) ClientstepReflect.get(manager, NetworkManager.class, marker);
  }

  /** Delegates to the synchronized queue; records each removed packet and Packet51MapChunk coords. */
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
      return inner.isEmpty();
    }

    @Override
    public boolean add(Object element) {
      return ((Boolean) ClientstepWire.call(inner, List.class, "add",
          new Class<?>[] {Object.class}, element)).booleanValue();
    }

    @Override
    public void add(int index, Object element) {
      ClientstepWire.call(inner, List.class, "add",
          new Class<?>[] {int.class, Object.class}, Integer.valueOf(index), element);
    }

    @Override
    public Object set(int index, Object element) {
      return ClientstepWire.call(inner, List.class, "set",
          new Class<?>[] {int.class, Object.class}, Integer.valueOf(index), element);
    }

    @Override
    public Object remove(int index) {
      Packet packet = (Packet) inner.remove(index);
      if (packet instanceof Packet51MapChunk) {
        Packet51MapChunk map = (Packet51MapChunk) packet;
        mapped.add(Long.valueOf((((long) map.xCh) << 32) | (map.zCh & 0xffffffffL)));
      }
      seen.add(direction + " " + String.format("0x%02X", Integer.valueOf(packet.getPacketId()))
          + " " + packet.getPacketSize());
      return packet;
    }
  }
}
