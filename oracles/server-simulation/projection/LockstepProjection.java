import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Projects two server-simulation traces of one mod scenario onto what the mod owns, and compares
 * them. Built for cross-era runs (a mod on its native era against the same mod on Beta 1.7.3
 * through a bridge), where the worlds differ and only the mod's own state can be compared.
 *
 * <pre>java oracles/server-simulation/projection/LockstepProjection.java SPEC A.trace B.trace</pre>
 *
 * The spec ({@code lockstep-projection 1}) names the mod's block ids, item ids, entity names,
 * TileEntity names and payload channels. Each observation class is compared as a sequence of
 * (tick, value): {@code match}, {@code match-shifted} (same values, every tick moved by one
 * constant) or {@code differ} (first difference shown). Exit status 1 when any class differs.
 */
public final class LockstepProjection {
    private static final String[] CLASSES = {"registry", "blocks", "tiles", "entities", "items",
        "packets", "inputs"};
    private final Set<String> blocks = new HashSet<>();
    private final Set<String> items = new HashSet<>();
    private final Set<String> entities = new HashSet<>();
    private final Set<String> tiles = new HashSet<>();
    private final Set<String> channels = new HashSet<>();
    private final Set<String> skipInputs = new HashSet<>();
    /** {@code tile-ends-with-block}: a TileEntity's state ends when its mod block leaves its cell. */
    private boolean tileEndsWithBlock;
    /**
     * {@code relative-to-spawn}: for scripts without a fixed spawn, block and TileEntity cells are
     * compared relative to each trace's spawn and entities by name and flags only (their double
     * positions cannot be shifted exactly).
     */
    private boolean relative;

    public static void main(String[] args) throws IOException {
        if (args.length != 3) {
            System.err.println("usage: LockstepProjection SPEC A.trace B.trace");
            System.exit(2);
        }
        LockstepProjection projection = new LockstepProjection(Path.of(args[0]));
        Map<String, List<String[]>> a = projection.project(Path.of(args[1]));
        Map<String, List<String[]>> b = projection.project(Path.of(args[2]));
        boolean differ = false;
        System.out.println("lockstep-projection-report 1");
        for (String name : CLASSES) {
            String verdict = compare(a.get(name), b.get(name));
            differ |= verdict.startsWith("differ");
            System.out.println("class " + name + " " + verdict);
        }
        System.exit(differ ? 1 : 0);
    }

    private LockstepProjection(Path spec) throws IOException {
        List<String> lines = Files.readAllLines(spec, StandardCharsets.UTF_8);
        if (lines.isEmpty() || !lines.get(0).equals("lockstep-projection 1")) {
            throw new IllegalArgumentException(spec + ": expected 'lockstep-projection 1'");
        }
        for (String line : lines.subList(1, lines.size())) {
            String[] cols = line.trim().split(" ");
            if (cols[0].isEmpty() || cols[0].startsWith("#")) {
                continue;
            }
            if (cols[0].equals("relative-to-spawn")) {
                relative = true;
                continue;
            }
            if (cols[0].equals("tile-ends-with-block")) {
                tileEndsWithBlock = true;
                continue;
            }
            Set<String> target = switch (cols[0]) {
                case "block" -> blocks;
                case "item" -> items;
                case "entity" -> entities;
                case "tile" -> tiles;
                case "channel" -> channels;
                case "skip-input" -> skipInputs;
                default -> throw new IllegalArgumentException(spec + ": unknown key " + cols[0]);
            };
            target.add(cols[1]);
        }
    }

    /** Class name -> list of {tick, value}. */
    private Map<String, List<String[]>> project(Path trace) throws IOException {
        Map<String, List<String[]>> out = new LinkedHashMap<>();
        for (String name : CLASSES) {
            out.put(name, new ArrayList<>());
        }
        Set<String> modCells = new HashSet<>();
        Set<String> endedTiles = new HashSet<>();
        String tick = "0";
        Map<String, Integer> itemsThisTick = new TreeMap<>();
        int entityIndex = 0;
        long[] spawn = {0, 0, 0};
        for (String line : Files.readAllLines(trace, StandardCharsets.UTF_8)) {
            String[] c = line.split(" ");
            if (c[0].equals("spawn") && relative) {
                spawn = new long[] {Long.parseLong(c[1]), Long.parseLong(c[2]), Long.parseLong(c[3])};
                continue;
            }
            if (relative && (c[0].equals("b") || c[0].equals("te") || c[0].equals("te-"))) {
                c[1] = Long.toString(Long.parseLong(c[1]) - spawn[0]);
                c[2] = Long.toString(Long.parseLong(c[2]) - spawn[1]);
                c[3] = Long.toString(Long.parseLong(c[3]) - spawn[2]);
            }
            switch (c[0]) {
                case "t" -> {
                    flushItems(out, tick, itemsThisTick);
                    tick = c[1];
                    entityIndex = 0;
                }
                case "r" -> {
                    String key = c[3].substring(c[3].indexOf(':') + 1);
                    if (c[1].equals("block") && blocks.contains(c[2])
                            || c[1].equals("item") && items.contains(c[2])
                            || c[1].equals("entity") && entities.contains(key)
                            || c[1].equals("tile") && tiles.contains(key)) {
                        add(out, "registry", tick, c[1] + " " + c[2] + " " + key);
                    }
                }
                case "b" -> {
                    String cell = c[1] + " " + c[2] + " " + c[3];
                    if (blocks.contains(c[4]) || modCells.contains(cell)) {
                        modCells.add(cell);
                        add(out, "blocks", tick, cell + " " + c[4] + " " + c[5]);
                        if (tileEndsWithBlock && modCells.contains("te " + cell)) {
                            if (blocks.contains(c[4])) {
                                endedTiles.remove(cell);
                            } else if (endedTiles.add(cell)) {
                                add(out, "tiles", tick, cell + " removed");
                            }
                        }
                    }
                }
                case "te" -> {
                    if (tiles.contains(c[4]) && !endedTiles.contains(c[1] + " " + c[2] + " " + c[3])) {
                        modCells.add("te " + c[1] + " " + c[2] + " " + c[3]);
                        add(out, "tiles", tick, String.join(" ", c[1], c[2], c[3], c[4], c[5]));
                    }
                }
                case "te-" -> {
                    String cell = c[1] + " " + c[2] + " " + c[3];
                    if (modCells.contains("te " + cell) && !endedTiles.contains(cell)) {
                        add(out, "tiles", tick, cell + " removed");
                    }
                }
                case "e" -> {
                    if (entities.contains(c[2])) {
                        // Drop the entity id and its Random state: both follow world history.
                        StringBuilder value = new StringBuilder(entityIndex++ + " " + c[2]);
                        for (int index = relative ? 11 : 3; index < c.length
                                && !c[index].startsWith("rng=")
                                && !(relative && c[index].contains("nbt=")); index++) {
                            value.append(' ').append(c[index]);
                        }
                        add(out, "entities", tick, value.toString());
                    } else if (c[2].equals("Item")) {
                        countModItem(c, itemsThisTick);
                    }
                }
                case "k" -> {
                    String channel = c[3].startsWith("custom:") ? c[3].substring(7) : c[3];
                    if (channels.contains(channel)) {
                        add(out, "packets", tick, c[1] + " " + c[2] + " " + c[3] + " " + c[4]
                                + " " + c[5]);
                    }
                }
                case "i" -> {
                    if (!skipInputs.contains(c[1])) {
                        add(out, "inputs", tick, line.substring(2));
                    }
                }
                default -> {
                }
            }
        }
        flushItems(out, tick, itemsThisTick);
        return out;
    }

    private void countModItem(String[] c, Map<String, Integer> itemsThisTick) {
        for (String field : c[c.length - 2].split(",")) {
            if (field.startsWith("item=")) {
                String stack = field.substring(5);
                if (items.contains(stack.substring(0, stack.indexOf(':')))) {
                    itemsThisTick.merge(stack, 1, Integer::sum);
                }
            }
        }
    }

    private static void flushItems(Map<String, List<String[]>> out, String tick,
            Map<String, Integer> itemsThisTick) {
        if (!itemsThisTick.isEmpty()) {
            add(out, "items", tick, itemsThisTick.toString());
            itemsThisTick.clear();
        }
    }

    private static void add(Map<String, List<String[]>> out, String name, String tick,
            String value) {
        out.get(name).add(new String[] {tick, value});
    }

    private static String compare(List<String[]> a, List<String[]> b) {
        int shift = Integer.MIN_VALUE;
        boolean shifted = false;
        int count = Math.min(a.size(), b.size());
        for (int index = 0; index < count; index++) {
            if (!a.get(index)[1].equals(b.get(index)[1])) {
                return "differ at " + index + " a=[t" + a.get(index)[0] + " " + a.get(index)[1]
                        + "] b=[t" + b.get(index)[0] + " " + b.get(index)[1] + "]";
            }
            int delta = Integer.parseInt(b.get(index)[0]) - Integer.parseInt(a.get(index)[0]);
            if (shift == Integer.MIN_VALUE) {
                shift = delta;
            } else if (shift != delta) {
                return "differ at " + index + " tick a=t" + a.get(index)[0] + " b=t"
                        + b.get(index)[0] + " (" + a.get(index)[1] + ")";
            }
            shifted |= delta != 0;
        }
        if (a.size() != b.size()) {
            List<String[]> longer = a.size() > b.size() ? a : b;
            return "differ count a=" + a.size() + " b=" + b.size() + " next=[t"
                    + longer.get(count)[0] + " " + longer.get(count)[1] + "]";
        }
        return shifted ? "match-shifted n=" + count + " dt=" + shift : "match n=" + count;
    }
}
