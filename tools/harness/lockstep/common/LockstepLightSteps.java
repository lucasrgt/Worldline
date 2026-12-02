import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/** Midpoint snapshot of the first pair available during a world tick. Queue order never enters the trace. */
public final class LockstepLightSteps {
  interface Access {
    Box box(Object job);
    int dimension(Object world);
    /** Both stored nibbles (sky in the high four bits), or -1 for a cell outside the loaded world. */
    int levels(Object world, int x, int y, int z);
  }

  static final class Box {
    final int x0, y0, z0, x1, y1, z1;

    Box(int x0, int y0, int z0, int x1, int y1, int z1) {
      this.x0 = x0; this.y0 = y0; this.z0 = z0; this.x1 = x1; this.y1 = y1; this.z1 = z1;
    }

    void addTo(TreeSet<Cell> cells) {
      for (int x = x0; x <= x1; x++)
        for (int y = Math.max(0, y0); y <= Math.min(127, y1); y++)
          for (int z = z0; z <= z1; z++)
            cells.add(new Cell(x, y, z));
    }
  }

  static final class Cell implements Comparable<Cell> {
    final int x, y, z;

    Cell(int x, int y, int z) {
      this.x = x; this.y = y; this.z = z;
    }

    public int compareTo(Cell other) {
      int order = Integer.compare(x, other.x);
      if (order == 0) order = Integer.compare(y, other.y);
      return order == 0 ? Integer.compare(z, other.z) : order;
    }
  }

  private static Access access;
  private static Object ticking, first, second;
  private static Box a, b;
  private static boolean done;
  private static final List<String> snapshot = new ArrayList<>();

  static void enable(Access view) {
    access = view;
  }

  public static void tick(Object world) {
    ticking = world;
  }

  public static void entities(Object world) {
    if (ticking == world) ticking = null;
  }

  /** Called before the game's pop and before the optional mapped-only inversion. Copy both footprints now. */
  public static void pair(List<?> queue, int index, Object world) {
    if (access == null || world != ticking || done || first != null || index < 1 || index != queue.size() - 1)
      return;
    first = queue.get(index);
    second = queue.get(index - 1);
    a = access.box(first);
    b = access.box(second);
  }

  /** Called on the actual returning job. Sample both footprints at the same instant on either twin. */
  public static void after(Object job, Object world) {
    if (world != ticking || done || first == null || job != first && job != second)
      return;
    done = true;
    TreeSet<Cell> cells = new TreeSet<>();
    a.addTo(cells);
    b.addTo(cells);
    int dimension = access.dimension(world);
    for (Cell cell : cells) {
      int light = access.levels(world, cell.x, cell.y, cell.z);
      if (light >= 0)
        snapshot.add("midlight " + dimension + " " + cell.x + " " + cell.y + " " + cell.z
            + " " + (light >>> 4) + " " + (light & 15));
    }
    first = second = null;
    a = b = null;
  }

  static void write(LockstepTrace trace) {
    for (String line : snapshot) trace.line(line);
    snapshot.clear();
  }

  private LockstepLightSteps() {}
}
