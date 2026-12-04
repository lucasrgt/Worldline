/**
 * Member names of one game's {@code NetworkManager}, so the barrier and the writer model attach to
 * the official classes ({@code jl} b1.7.3 server, {@code pf} b1.7.3 client, {@code qq} 1.2.5 server,
 * {@code lg} 1.2.5 client) and to the RetroMCP-mapped client
 * ({@code net.minecraft.src.NetworkManager}) that the client lockstep's mapped twin runs.
 */
final class WireNetNames {
  final String sendLock;
  final String readQueue;
  final String dataQueue;
  final String chunkQueue;
  final String running;
  final String serverTerminating;
  final String terminating;
  final String reason;
  final String stream;
  final String writer;
  final String socket;
  final String warmUp;
  final String sendPacket;
  final String onError;
  final String shutdown;
  final boolean sleepWriter;
  final boolean server;

  WireNetNames(String sendLock, String readQueue, String dataQueue, String chunkQueue,
      String running, String serverTerminating, String terminating, String reason, String stream,
      String writer, String socket, String warmUp, String sendPacket, String onError,
      String shutdown, boolean sleepWriter, boolean server) {
    this.sendLock = sendLock;
    this.readQueue = readQueue;
    this.dataQueue = dataQueue;
    this.chunkQueue = chunkQueue;
    this.running = running;
    this.serverTerminating = serverTerminating;
    this.terminating = terminating;
    this.reason = reason;
    this.stream = stream;
    this.writer = writer;
    this.socket = socket;
    this.warmUp = warmUp;
    this.sendPacket = sendPacket;
    this.onError = onError;
    this.shutdown = shutdown;
    this.sleepWriter = sleepWriter;
    this.server = server;
  }

  String sendLock() { return sendLock; }
  String readQueue() { return readQueue; }
  String dataQueue() { return dataQueue; }
  String chunkQueue() { return chunkQueue; }
  String running() { return running; }
  String serverTerminating() { return serverTerminating; }
  String terminating() { return terminating; }
  String reason() { return reason; }
  String stream() { return stream; }
  String writer() { return writer; }
  String socket() { return socket; }
  String warmUp() { return warmUp; }
  String sendPacket() { return sendPacket; }
  String onError() { return onError; }
  String shutdown() { return shutdown; }
  boolean sleepWriter() { return sleepWriter; }
  boolean server() { return server; }

  static WireNetNames of(Class<?> type) {
    String name = type.getName();
    if ("jl".equals(name)) return official("f", true, true);
    if ("qq".equals(name)) return official("g", false, true);
    if ("pf".equals(name)) return official("d", true, false);
    if ("lg".equals(name)) return official("d", false, false);
    if ("net.minecraft.src.NetworkManager".equals(name)) {
      boolean mappedServer = Boolean.getBoolean("wire.mappedServer");
      boolean sleep = !"1.2.5-server".equals(System.getProperty("wire.compat", ""))
          && (mappedServer || !"1.2.5".equals(System.getProperty("clientstep.game")));
      return new WireNetNames("sendQueueLock", "readPackets", "dataPackets", "chunkDataPackets",
          "isRunning", "isServerTerminating", "isTerminating", "terminationReason",
          "socketOutputStream", "writeThread", "networkSocket",
          mappedServer ? "field_20175_w" : "field_20100_w",
          "sendPacket", "onNetworkError", "networkShutdown", sleep, mappedServer);
    }
    throw new IllegalStateException("unknown NetworkManager " + name);
  }

  private static WireNetNames official(String sendPacket, boolean sleepWriter, boolean server) {
    return new WireNetNames("g", "m", "n", "o", "l", "q", "t", "u", "k", "r", "h", "y", sendPacket,
        "a", "a", sleepWriter, server);
  }
}
