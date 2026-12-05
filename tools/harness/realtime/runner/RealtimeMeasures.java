import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Turns the arrivals of one {@link RealtimeSession} into one value per server property. A value
 * that cannot be observed (a kick that never came, a chunk that never arrived) takes the
 * property's cap, which lies far outside every band.
 */
final class RealtimeMeasures {
  static final long MS = RealtimeSession.MS;
  /** Server packets closer than this belong to the same flush. */
  static final long BURST_GAP = 4 * MS;
  private final RealtimeSession session;
  private final Map<String, Double> values = new LinkedHashMap<>();

  private RealtimeMeasures(RealtimeSession session) {
    this.session = session;
  }

  static Map<String, Double> of(RealtimeSession session) {
    RealtimeMeasures measures = new RealtimeMeasures(session);
    measures.ticks();
    measures.stalls();
    measures.connections();
    measures.chunks();
    measures.peer();
    return measures.values;
  }

  private void ticks() {
    long from = session.start + 6_000 * MS, to = session.shortStall[0] - 500 * MS;
    List<Double> intervals = differences(starts(bursts(window(session.observer.arrivals(), from, to))));
    values.put("tick.interval.mean-ms", mean(intervals));
    values.put("tick.interval.stdev-ms", stdev(intervals));
    List<Long> updates = new ArrayList<>();
    for (RealtimeProbe.Arrival arrival : window(session.observer.arrivals(), from, to))
      if (arrival.id() == 0x04)
        updates.add(arrival.nanos());
    values.put("time-update.interval.mean-ms", mean(differences(updates)));
    values.put("keepalive.count", (double) RealtimeSession.count(session.observer, 0x00));
  }

  /** Ticks the server owes after each stall: the change of (wall time / 50 ms - world time). */
  private void stalls() {
    values.put("stall.500.debt-ticks", debt(session.shortStall));
    values.put("stall.3000.debt-ticks", debt(session.longStall));
  }

  private double debt(long[] stall) {
    List<Double> before = new ArrayList<>(), after = new ArrayList<>();
    for (RealtimeProbe.Arrival arrival : session.observer.arrivals()) {
      if (arrival.id() != 0x04)
        continue;
      double offset = (arrival.nanos() - session.start) / (50.0 * MS) - arrival.time();
      if (arrival.nanos() >= stall[0] - 3_500 * MS && arrival.nanos() < stall[0])
        before.add(offset);
      if (arrival.nanos() >= stall[1] + 1_000 * MS && arrival.nanos() < stall[1] + 4_500 * MS)
        after.add(offset);
    }
    return before.isEmpty() || after.isEmpty() ? 1_000 : mean(after) - mean(before);
  }

  private void connections() {
    RealtimeProbe.Arrival loginKick = first(session.loginOnly, 0xFF, -1);
    values.put("login.timeout-ms", loginKick == null ? 120_000
        : millis(loginKick.nanos() - session.loginOnly.connectNanos));
    long eof = session.silent.eofNanos();
    values.put("read-timeout-ms", eof == 0 ? 120_000 : millis(eof - session.silent.lastSendNanos()));
    RealtimeProbe.Arrival kick = first(session.kicked, 0xFF, -1);
    long closed = session.kicked.eofNanos();
    values.put("kick.close-ms", kick == null || closed == 0 ? 120_000 : millis(closed - kick.nanos()));
  }

  /**
   * For the flooding probe: login to its 49th distinct whole view chunk, and the most whole chunks in
   * one flush.
   */
  private void chunks() {
    RealtimeProbe.Arrival login = first(session.chunks, 0x01, -1);
    java.util.Set<Long> seen = new java.util.HashSet<>();
    double initial = 60_000;
    for (RealtimeProbe.Arrival arrival : session.chunks.arrivals())
      if (fullChunk(arrival) && seen.add(chunkKey(arrival)) && seen.size() == RealtimeSession.VIEW_CHUNKS) {
        initial = millis(arrival.nanos() - login.nanos());
        break;
      }
    values.put("chunks.flood.initial-ms", initial);
    long from = session.chunks.connectNanos;
    int most = 0;
    for (List<RealtimeProbe.Arrival> burst : bursts(window(session.chunks.arrivals(), from, from + 8_000 * MS))) {
      int count = 0;
      for (RealtimeProbe.Arrival arrival : burst)
        count += fullChunk(arrival) ? 1 : 0;
      most = Math.max(most, count);
    }
    values.put("chunks.flood.burst-max", (double) most);
  }

  /**
   * A whole 16x128x16 MapChunk; the server also sends MapChunk for a region of ten or more changed
   * blocks, which these counts leave out.
   */
  static long chunkKey(RealtimeProbe.Arrival arrival) {
    ByteBuffer raw = ByteBuffer.wrap(arrival.raw());
    return (long) raw.getInt(1) << 32 | (raw.getInt(7) & 0xFFFFFFFFL);
  }

  static boolean fullChunk(RealtimeProbe.Arrival arrival) {
    byte[] raw = arrival.raw();
    return arrival.id() == 0x33 && raw.length > 13 && raw[11] == 15 && raw[12] == 127 && raw[13] == 15;
  }

  private void peer() {
    int walker = session.walker.entityId();
    List<RealtimeProbe.Arrival> seen = new ArrayList<>();
    for (RealtimeProbe.Arrival arrival : session.observer.arrivals())
      if (arrival.id() >= 0x14 && arrival.id() <= 0x22 && arrival.id() != 0x1D && arrival.raw().length >= 5
          && arrival.entity() == walker)
        seen.add(arrival);
    List<Long> moves = new ArrayList<>();
    for (RealtimeProbe.Arrival arrival : window(seen, session.walkStart + 1_000 * MS, session.shortStall[0]))
      if (arrival.id() >= 0x1F)
        moves.add(arrival.nanos());
    values.put("peer.move.interval-ms", mean(differences(moves)));
    RealtimeProbe.Arrival spawn = null, teleport = null;
    for (RealtimeProbe.Arrival arrival : window(seen, 0, session.shortStall[0])) {
      if (arrival.id() == 0x14 && spawn == null)
        spawn = arrival;
      else if (arrival.id() == 0x22 && spawn != null && teleport == null)
        teleport = arrival;
    }
    values.put("peer.teleport.first-ms", spawn == null || teleport == null ? 60_000
        : millis(teleport.nanos() - spawn.nanos()));
    long resume = session.longStall[1];
    int teleports = 0;
    for (RealtimeProbe.Arrival arrival : window(seen, resume, resume + 1_000 * MS))
      teleports += arrival.id() == 0x22 ? 1 : 0;
    values.put("stall.3000.peer-teleports", (double) teleports);
    values.put("stall.3000.drain-ms", drain(seen, resume));
    values.put("lag.corrections", (double) Math.max(0, RealtimeSession.count(session.walker, 0x0D) - 1));
  }

  /** Time from the resume until the observer's copy of the walker is within one block of it. */
  private double drain(List<RealtimeProbe.Arrival> seen, long resume) {
    double x = Double.NaN;
    for (RealtimeProbe.Arrival arrival : seen) {
      ByteBuffer raw = ByteBuffer.wrap(arrival.raw());
      if (arrival.id() == 0x14)
        x = raw.getInt(7 + 2 * raw.getShort(5)) / 32.0;
      else if (arrival.id() == 0x22)
        x = raw.getInt(5) / 32.0;
      else if (arrival.id() == 0x1F || arrival.id() == 0x21)
        x += raw.get(5) / 32.0;
      if (arrival.nanos() >= resume && Math.abs(x - walkerX(arrival.nanos())) < 1.0)
        return millis(arrival.nanos() - resume);
    }
    return 10_000;
  }

  private double walkerX(long nanos) {
    double x = Double.NaN;
    synchronized (session.walkerMoves) {
      for (double[] move : session.walkerMoves) {
        if (move[0] > nanos)
          break;
        x = move[1];
      }
    }
    return x;
  }

  static RealtimeProbe.Arrival first(RealtimeProbe probe, int id, long after) {
    for (RealtimeProbe.Arrival arrival : probe.arrivals())
      if (arrival.id() == id && arrival.nanos() > after)
        return arrival;
    return null;
  }

  static List<RealtimeProbe.Arrival> window(List<RealtimeProbe.Arrival> arrivals, long from, long to) {
    List<RealtimeProbe.Arrival> inside = new ArrayList<>();
    for (RealtimeProbe.Arrival arrival : arrivals)
      if (arrival.nanos() >= from && arrival.nanos() < to)
        inside.add(arrival);
    return inside;
  }

  /** Groups arrivals into flushes: a new burst starts after a gap longer than {@link #BURST_GAP}. */
  static List<List<RealtimeProbe.Arrival>> bursts(List<RealtimeProbe.Arrival> arrivals) {
    List<List<RealtimeProbe.Arrival>> bursts = new ArrayList<>();
    long last = Long.MIN_VALUE;
    for (RealtimeProbe.Arrival arrival : arrivals) {
      if (bursts.isEmpty() || arrival.nanos() - last > BURST_GAP)
        bursts.add(new ArrayList<>());
      bursts.get(bursts.size() - 1).add(arrival);
      last = arrival.nanos();
    }
    return bursts;
  }

  static List<Long> starts(List<List<RealtimeProbe.Arrival>> bursts) {
    List<Long> starts = new ArrayList<>();
    for (List<RealtimeProbe.Arrival> burst : bursts)
      starts.add(burst.get(0).nanos());
    return starts;
  }

  static List<Double> differences(List<Long> times) {
    List<Double> differences = new ArrayList<>();
    for (int i = 1; i < times.size(); i++)
      differences.add(millis(times.get(i) - times.get(i - 1)));
    return differences;
  }

  static double millis(long nanos) {
    return nanos / (double) MS;
  }

  static double mean(List<Double> values) {
    if (values.isEmpty())
      return 100_000;
    double sum = 0;
    for (double value : values)
      sum += value;
    return sum / values.size();
  }

  static double stdev(List<Double> values) {
    if (values.size() < 2)
      return 100_000;
    double mean = mean(values), sum = 0;
    for (double value : values)
      sum += (value - mean) * (value - mean);
    return Math.sqrt(sum / (values.size() - 1));
  }
}
