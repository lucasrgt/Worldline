package worldline.testkit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Observations of one tick of a server or client trace: a block, a player, the entities of a name, or any line.
 * The setup state is tick 0. Block coordinates are those of the script: x and z
 * from the spawn point of a server, and all three from the origin of a client.
 */
final class TickObservations {
    static final List<String> KINDS = List.of("block-at", "player-at", "entities-at", "sound-at",
            "particle-at", "line-at", "no-line");
    private static final List<String> CLIENT_PLAYER = List.of("x", "y", "z", "mx", "my", "mz", "yaw", "pitch");

    private static final String BLOCK = "block-at TICK X Y Z ID [META]";

    private final TreeMap<Integer, List<String>> ticks = new TreeMap<Integer, List<String>>();
    private final boolean client;
    private int spawnX;
    private int spawnY;
    private int spawnZ;

    TickObservations(String[] lines) {
        client = lines.length > 0 && lines[0].startsWith("client-trace");
        List<String> current = new ArrayList<String>();
        for (String line : lines) {
            if (line.startsWith("t ")) {
                current = new ArrayList<String>();
                ticks.put(Integer.parseInt(line.split(" ")[1]), current);
            } else if (line.startsWith("setup ")) {
                ticks.put(0, current);
            } else if (line.startsWith("spawn ") || line.startsWith("origin ")) {
                spawnX = Integer.parseInt(line.split(" ")[1]);
                spawnY = client ? Integer.parseInt(line.split(" ")[2]) : 0;
                spawnZ = Integer.parseInt(line.split(" ")[3]);
            }
            current.add(line);
        }
    }

    /** Null when the observation holds, else what the trace has instead. */
    String check(String kind, List<String> args) {
        if (kind.equals("no-line")) {
            need(args, 1, "no-line TOKEN...");
            for (Map.Entry<Integer, List<String>> tick : ticks.entrySet()) {
                for (String line : tick.getValue()) {
                    if (matches(line, args)) {
                        return "no-line broke at tick " + tick.getKey() + ": " + line;
                    }
                }
            }
            return null;
        }
        need(args, 2, kind + " TICK ...");
        if (!args.get(0).matches("[0-9]{1,9}")) {
            throw new IllegalArgumentException("write observe " + kind + " TICK ..., not " + args.get(0));
        }
        int tick = Integer.parseInt(args.get(0));
        String at = kind + " " + String.join(" ", args) + ": ";
        List<String> rest = args.subList(1, args.size());
        if (kind.equals("block-at")) {
            need(args, 5, BLOCK);
            for (String number : args) {
                if (!number.matches("-?[0-9]{1,9}")) {
                    throw new IllegalArgumentException("write observe " + BLOCK + ", each one a whole number");
                }
            }
        } else if (kind.equals("player-at")) {
            need(args, 3, "player-at TICK PLAYER KEY=VALUE...");
        } else if (kind.equals("entities-at")) {
            need(args, 3, "entities-at TICK NAME COUNT");
        } else if (kind.equals("sound-at") || kind.equals("particle-at")) {
            need(args, 2, kind + " TICK NAME [COUNT]");
        }
        if (!ticks.containsKey(tick)) {
            return at + "the run has no tick " + tick;
        }
        String found = switch (kind) {
            case "block-at" -> block(tick, rest);
            case "player-at" -> player(tick, rest);
            case "entities-at" -> entities(tick, rest);
            case "sound-at" -> effects(tick, "s ", rest);
            case "particle-at" -> effects(tick, "f ", rest);
            default -> ticks.get(tick).stream().anyMatch(line -> matches(line, rest)) ? null : "no such line";
        };
        return found == null ? null : at + found;
    }

    private String block(int tick, List<String> args) {
        int x = Integer.parseInt(args.get(0)) + spawnX, y = Integer.parseInt(args.get(1)) + spawnY;
        String prefix = "b " + x + " " + y + " " + (Integer.parseInt(args.get(2)) + spawnZ) + " ";
        String wanted = args.get(3) + (args.size() > 4 ? ":" + args.get(4) : "");
        for (Map.Entry<Integer, List<String>> entry : ticks.headMap(tick, true).descendingMap().entrySet()) {
            for (String line : overworld(entry.getValue())) {
                if (line.startsWith(prefix)) {
                    String state = line.substring(prefix.length()).replace(' ', ':');
                    return state.equals(wanted) || args.size() == 4 && state.startsWith(wanted + ":") ? null
                            : "it is " + state + " since tick " + entry.getKey();
                }
            }
        }
        return "the block did not change up to that tick, and a trace has only the changes";
    }

    private String player(int tick, List<String> args) {
        for (String line : ticks.get(tick)) {
            String[] cell = line.split(" ");
            if (!cell[0].equals("p") || !client && !cell[1].equals(args.get(0)) && !cell[2].equals(args.get(0))) {
                continue;
            }
            for (String wanted : args.subList(1, args.size())) {
                int equals = wanted.indexOf('=');
                String key = equals < 0 ? wanted : wanted.substring(0, equals);
                String value = client && CLIENT_PLAYER.contains(key) ? cell[1 + CLIENT_PLAYER.indexOf(key)]
                        : value(cell, key);
                if (equals < 0 || value == null) {
                    return equals < 0 ? "write KEY=VALUE, not " + wanted : "the player has no " + key + " there";
                }
                if (!same(wanted.substring(equals + 1), value)) {
                    return key + " is " + readable(value);
                }
            }
            return null;
        }
        return "no such player";
    }

    private String entities(int tick, List<String> args) {
        long count = overworld(ticks.get(tick)).stream().filter(line -> line.startsWith("e ")
                && line.split(" ")[2].equals(args.get(0))).count();
        return count == Long.parseLong(args.get(1)) ? null : "there are " + count;
    }

    /** The sounds or the particles the game asked for in a tick of a client. */
    private String effects(int tick, String prefix, List<String> args) {
        if (!client) {
            return "only a client trace has sounds and particles";
        }
        List<String> heard = ticks.get(tick).stream().filter(line -> line.startsWith(prefix))
                .map(line -> line.substring(prefix.length())).toList();
        for (String line : heard) {
            String[] cell = line.split(" ");
            if (cell[0].equals(args.get(0)) && (args.size() == 1 || cell[1].equals(args.get(1)))) {
                return null;
            }
        }
        return heard.isEmpty() ? "there are none" : "there are only " + String.join(", ", heard);
    }

    /** The lines of a server's tick before those of its nether; a client has one dimension at a time. */
    private List<String> overworld(List<String> lines) {
        for (int index = 0; !client && index < lines.size(); index++) {
            if (lines.get(index).startsWith("w ")) {
                return lines.subList(0, index);
            }
        }
        return lines;
    }

    /** Each token is the one of its place, any with {@code *}, or a KEY=VALUE anywhere in the line. */
    private static boolean matches(String line, List<String> tokens) {
        String[] cell = line.split(" ");
        int place = 0;
        for (String token : tokens) {
            boolean any = token.equals("*") && place < cell.length;
            if (!any && !(place < cell.length && cell[place].equals(token))
                    && !(token.indexOf('=') > 0 && Arrays.asList(cell).contains(token))) {
                return false;
            }
            place++;
        }
        return true;
    }

    private static String value(String[] cell, String key) {
        for (String item : cell) {
            if (item.startsWith(key + "=")) {
                return item.substring(key.length() + 1);
            }
        }
        return null;
    }

    private static boolean same(String wanted, String value) {
        return wanted.equals(value) || wanted.equals(readable(value));
    }

    /** The bits of a decimal as the decimal; any other text as it is. */
    private static String readable(String value) {
        StringBuilder text = new StringBuilder();
        for (String part : value.split(",", -1)) {
            text.append(text.length() == 0 ? "" : ",").append(part.matches("[0-9a-f]{16}")
                    ? plain(Double.toString(Double.longBitsToDouble(Long.parseUnsignedLong(part, 16))))
                    : part.matches("[0-9a-f]{8}")
                            ? plain(Float.toString(Float.intBitsToFloat(Integer.parseUnsignedInt(part, 16)))) : part);
        }
        return text.toString();
    }

    private static String plain(String number) {
        return number.endsWith(".0") ? number.substring(0, number.length() - 2) : number;
    }

    private static void need(List<String> args, int count, String usage) {
        if (args.size() < count) {
            throw new IllegalArgumentException("write observe " + usage);
        }
    }
}
