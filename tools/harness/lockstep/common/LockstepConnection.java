import java.util.ArrayList;
import java.util.List;

/**
 * Transport state of one socketless client connection. The twin's NetworkManager stand-in
 * (MappedLockstepConnection / OfficialLockstepConnection) reads the client's wire packets from
 * {@link #inbox} with the game's own Packet.readPacket, runs NetworkManager.processReadPackets
 * over them, and serializes every packet the server queues with Packet.writePacket into
 * {@link #outbox}. Nothing is buffered between ticks except what a real connection would hold:
 * packets the client sent but the server has not processed yet.
 */
final class LockstepConnection {
  final int index;
  final String name;
  /** Client-to-server wire packets (id byte + payload) not yet decoded by the server. */
  final List<byte[]> inbox = new ArrayList<>();
  /** Server-to-client wire packets queued since the client last read them. */
  final List<byte[]> outbox = new ArrayList<>();
  /** NetworkManager.isRunning, isTerminating, isServerTerminating, terminationReason. */
  boolean running = true, terminating, serverTerminating;
  String reason = "";
  Object[] reasonArguments = new Object[0];
  int timeSinceLastRead;

  LockstepConnection(int index, String name) {
    this.index = index;
    this.name = name;
  }

  /** NetworkManager.networkShutdown without its socket and NetworkMasterThread. */
  void shutdown(String why, Object[] arguments) {
    if (!running)
      return;
    terminating = true;
    reason = why;
    reasonArguments = arguments;
    running = false;
  }
}
