import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A preemption-safe work queue of cases on a {@link CaseStore}, shared by fleet workers. Under
 * {@code runs/RUN/}: {@code tasks.tsv} (written once by the coordinator, in run order: last failures first,
 * then longest first), {@code leases/TASK/EPOCH} and {@code done/TASK}.
 *
 * <p>A worker claims a task by creating its next lease epoch: epoch 1 when there is none, or the next one when
 * the highest lease has expired. Creation is atomic ({@link CaseStore#create}), so exactly one worker wins each
 * epoch. The holder renews its lease while it works; a worker that vanishes (a preempted spot VM) stops renewing,
 * its lease expires, and another worker claims the task again. Only in-flight tasks are ever lost. A finished
 * task is written once to {@code done/TASK} with the ledger line of its result, and is never claimed again.
 */
final class CaseQueue {
  /** One case of one entry: its store-safe id, manifest entry, case id, input key and expected millis. */
  record Task(String id, String entry, String caseId, String key, long estimate) {
    String line() {
      return String.join("\t", id, entry, caseId, key, Long.toString(estimate));
    }

    static Task parse(String line) {
      String[] cell = line.split("\t", -1);
      if (cell.length != 5) throw new IllegalArgumentException("bad task line: " + line);
      return new Task(cell[0], cell[1], cell[2], cell[3], Long.parseLong(cell[4]));
    }

    static String id(String entry, String caseId) {
      return (entry + "/" + caseId).replaceAll("[^A-Za-z0-9._+/-]", "-").replace("..", "-");
    }
  }

  /** A held lease: the task, its epoch and the worker. */
  record Lease(Task task, int epoch, String worker) { }

  private final CaseStore store;
  private final String base;

  CaseQueue(CaseStore store, String run) {
    if (!run.matches("[a-z0-9][a-z0-9-]{0,40}")) throw new IllegalArgumentException("bad run name " + run);
    this.store = store;
    this.base = "runs/" + run + "/";
  }

  /** Publishes the run's tasks once; a second publish must list the same tasks. */
  void publish(List<Task> tasks) throws Exception {
    StringBuilder text = new StringBuilder();
    for (Task task : tasks) text.append(task.line()).append('\n');
    if (!store.create(base + "tasks.tsv", text.toString()) && !text.toString().equals(store.get(base + "tasks.tsv")))
      throw new IllegalStateException(base + "tasks.tsv already lists other tasks; pick a new run name");
  }

  List<Task> tasks() throws Exception {
    String text = store.get(base + "tasks.tsv");
    if (text == null) throw new IllegalStateException("no tasks under " + base);
    List<Task> tasks = new ArrayList<>();
    for (String line : text.split("\n")) if (!line.isEmpty()) tasks.add(Task.parse(line));
    return tasks;
  }

  /** The result line of each finished task, by task id. */
  Map<String, String> done() throws Exception {
    Map<String, String> done = new LinkedHashMap<>();
    for (String path : store.list(base + "done/"))
      done.put(path.substring((base + "done/").length()), store.get(path));
    return done;
  }

  /** Claims a task at {@code now}; null when it is finished or another worker holds a live lease. */
  Lease claim(Task task, String worker, long now, long ttlMillis) throws Exception {
    if (store.get(base + "done/" + task.id()) != null) return null;
    int epoch = 0;
    List<String> leases = store.list(base + "leases/" + task.id() + "/");
    if (!leases.isEmpty()) {
      String last = leases.get(leases.size() - 1);
      epoch = Integer.parseInt(last.substring(last.lastIndexOf('/') + 1));
      String holder = store.get(last);
      if (holder != null && now < Long.parseLong(holder.strip().split(" ")[1])) return null;
    }
    String next = base + "leases/" + task.id() + "/" + String.format("%06d", epoch + 1);
    return store.create(next, worker + " " + (now + ttlMillis) + "\n") ? new Lease(task, epoch + 1, worker) : null;
  }

  /** Renews a lease; false when another worker has taken the task since (this lease expired). */
  boolean renew(Lease lease, long now, long ttlMillis) throws Exception {
    List<String> leases = store.list(base + "leases/" + lease.task().id() + "/");
    String own = base + "leases/" + lease.task().id() + "/" + String.format("%06d", lease.epoch());
    if (leases.isEmpty() || !leases.get(leases.size() - 1).equals(own)) return false;
    store.put(own, lease.worker() + " " + (now + ttlMillis) + "\n");
    return true;
  }

  /** Records a task's result line once; true when this call recorded it. */
  boolean finish(Task task, String ledgerLine) throws Exception {
    return store.create(base + "done/" + task.id(), ledgerLine.endsWith("\n") ? ledgerLine : ledgerLine + "\n");
  }
}
