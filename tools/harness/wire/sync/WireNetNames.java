/**
 * Member names of one game's {@code NetworkManager}, so the barrier and the writer model attach to
 * the official classes ({@code jl} b1.7.3 server, {@code pf} b1.7.3 client, {@code qq} 1.2.5 server,
 * {@code lg} 1.2.5 client) and to the RetroMCP-mapped Beta 1.7.3 client
 * ({@code net.minecraft.src.NetworkManager}) that the client lockstep's mapped twin runs.
 */
record WireNetNames(String sendLock, String readQueue, String dataQueue, String chunkQueue,
    String running, String serverTerminating, String terminating, String reason, String stream,
    String writer, String socket, String warmUp, String sendPacket, String onError,
    String shutdown, boolean sleepWriter, boolean server) {

  static WireNetNames of(Class<?> type) {
    return switch (type.getName()) {
      case "jl" -> official("f", true, true);
      case "qq" -> official("g", false, true);
      case "pf" -> official("d", true, false);
      case "lg" -> official("d", false, false);
      case "net.minecraft.src.NetworkManager" -> new WireNetNames("sendQueueLock", "readPackets",
          "dataPackets", "chunkDataPackets", "isRunning", "isServerTerminating", "isTerminating",
          "terminationReason", "socketOutputStream", "writeThread", "networkSocket",
          Boolean.getBoolean("wire.mappedServer") ? "field_20175_w" : "field_20100_w",
          "sendPacket", "onNetworkError", "networkShutdown", true, Boolean.getBoolean("wire.mappedServer"));
      default -> throw new IllegalStateException("unknown NetworkManager " + type.getName());
    };
  }

  private static WireNetNames official(String sendPacket, boolean sleepWriter, boolean server) {
    return new WireNetNames("g", "m", "n", "o", "l", "q", "t", "u", "k", "r", "h", "y", sendPacket,
        "a", "a", sleepWriter, server);
  }
}
