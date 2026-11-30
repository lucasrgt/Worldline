import java.util.Comparator;
import java.util.Map;
import java.util.TreeMap;

/**
 * Version-3 tile-entity lines of one world: {@code te x y z name hash} for each tile entity that is
 * new or whose name or canonical NBT hash (LockstepNbt) changed since the previous observation, and
 * {@code te- x y z} for each that is gone, sorted by x, then z, then y like {@code b} lines. The
 * setup observation lists every loaded tile entity. Two tile entities at one cell keep the last
 * in World.loadedTileEntityList order, as World.getBlockTileEntity would find only one.
 */
final class LockstepTiles {
  private static final Comparator<int[]> CELLS = Comparator.<int[]>comparingInt(cell -> cell[0])
      .thenComparingInt(cell -> cell[2]).thenComparingInt(cell -> cell[1]);
  private final LockstepGame game;
  private final LockstepTrace trace;
  private Map<int[], String> previous = new TreeMap<>(CELLS);

  LockstepTiles(LockstepGame game, LockstepTrace trace) {
    this.game = game;
    this.trace = trace;
  }

  void observe() {
    Map<int[], String> current = new TreeMap<>(CELLS);
    game.tileEntities((x, y, z, name, compound) -> current.put(new int[] {x, y, z},
        name + " " + LockstepNbt.hash(compound, game.nbt())));
    Map<int[], String> lines = new TreeMap<>(CELLS);
    current.forEach((cell, state) -> {
      if (!state.equals(previous.get(cell)))
        lines.put(cell, "te " + cell[0] + " " + cell[1] + " " + cell[2] + " " + state);
    });
    previous.keySet().stream().filter(cell -> !current.containsKey(cell))
        .forEach(cell -> lines.put(cell, "te- " + cell[0] + " " + cell[1] + " " + cell[2]));
    lines.values().forEach(trace::line);
    previous = current;
  }
}
