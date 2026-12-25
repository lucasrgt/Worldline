package worldline.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lazuria.playtest.Fixture;
import org.lazuria.playtest.Playtest;
import org.lazuria.playtest.vanilla.Blocks;

/** {@code worldline playtest export} writes a box of blocks of a saved world to a fixture file. */
final class ExportCommand {
    static final String USAGE = "   or: worldline playtest export --world DIR --from X Y Z --to X Y Z --name NAME"
            + " [--block ID=KEY]... [--sources DIR]";
    private final Map<Integer, String> keys = new HashMap<>();
    private Path world, sources = Path.of("src", "playtest");
    private int[] from, to;
    private String name;

    private ExportCommand() {}

    static int run(String[] arguments, PrintStream output, PrintStream error) throws IOException {
        ExportCommand command = new ExportCommand();
        try {
            command.read(List.of(arguments).subList(2, arguments.length));
            command.export(output);
            return 0;
        } catch (IllegalArgumentException refused) {
            error.println("export: " + refused.getMessage());
            return 2;
        }
    }

    private void read(List<String> arguments) {
        List<String> words = new ArrayList<>();
        for (String argument : arguments) { // --to=1,2,3 is the same as --to 1 2 3
            int equals = argument.startsWith("--") ? argument.indexOf('=') : -1;
            words.add(equals < 0 ? argument : argument.substring(0, equals));
            if (equals < 0) continue;
            String value = argument.substring(equals + 1);
            if (argument.startsWith("--from=") || argument.startsWith("--to=")) words.addAll(List.of(value.split(",")));
            else words.add(value);
        }
        for (int at = 0; at < words.size(); at++) {
            String option = words.get(at);
            switch (option) {
                case "--world": world = Path.of(word(words, ++at, option)); break;
                case "--sources": sources = Path.of(word(words, ++at, option)); break;
                case "--name": name = word(words, ++at, option); break;
                case "--from": from = corner(words, at, option); at += 3; break;
                case "--to": to = corner(words, at, option); at += 3; break;
                case "--block": block(word(words, ++at, option)); break;
                default: throw new IllegalArgumentException("unknown option " + option);
            }
        }
        if (world == null || from == null || to == null || name == null)
            throw new IllegalArgumentException("--world, --from, --to and --name are all needed");
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}"))
            throw new IllegalArgumentException("invalid fixture name: " + name);
    }

    private static String word(List<String> words, int at, String option) {
        if (at < words.size()) return words.get(at);
        throw new IllegalArgumentException(option + " needs a value");
    }

    private static int[] corner(List<String> words, int at, String option) {
        try {
            return new int[] {Integer.parseInt(words.get(at + 1)), Integer.parseInt(words.get(at + 2)),
                    Integer.parseInt(words.get(at + 3))};
        } catch (NumberFormatException | IndexOutOfBoundsException wrong) {
            throw new IllegalArgumentException(option + " needs three whole numbers: X Y Z");
        }
    }

    private void block(String value) {
        if (!value.matches("\\d{1,3}=[^\\s:{]+:[^\\s:{]+"))
            throw new IllegalArgumentException("--block needs ID=KEY, such as 200=examplemod:pump, not " + value);
        int equals = value.indexOf('=');
        keys.put(Integer.parseInt(value.substring(0, equals)), value.substring(equals + 1));
    }

    private void export(PrintStream output) throws IOException {
        int x = Math.min(from[0], to[0]), y = Math.min(from[1], to[1]), z = Math.min(from[2], to[2]);
        Fixture box = Playtest.empty(Math.abs(from[0] - to[0]) + 1, Math.abs(from[1] - to[1]) + 1,
                Math.abs(from[2] - to[2]) + 1);
        SavedRegion region = new SavedRegion(world);
        List<String> lines = new ArrayList<>(List.of("# " + name + " " + box));
        for (int right = 0; right < box.width(); right++)
            for (int up = 0; up < box.height(); up++)
                for (int back = 0; back < box.depth(); back++) {
                    String block = block(region, x + right, y + up, z + back);
                    if (block != null) lines.add(right + " " + up + " " + back + "  " + block);
                }
        Path file = sources.resolve("fixtures").resolve(name + ".fixture");
        Files.createDirectories(file.getParent());
        Files.writeString(file, String.join("\n", lines) + "\n");
        output.println(" EXPORT  " + name + "  " + box + "  " + (lines.size() - 1) + " blocks");
        output.println(" wrote " + file.toString().replace('\\', '/'));
    }

    private String block(SavedRegion region, int x, int y, int z) throws IOException {
        int id = region.id(x, y, z), metadata = region.metadata(x, y, z);
        if (id == 0) return null;
        String at = " at " + x + " " + y + " " + z, key = keys.get(id);
        if (key == null) {
            Blocks vanilla = Blocks.byId(id);
            if (vanilla == null) throw new IllegalArgumentException("block " + id + at
                    + " is not a block of the game; name it with --block " + id + "=yourmod:its_name");
            key = vanilla.key();
        }
        Map<?, ?> saved = region.blockEntity(x, y, z);
        try {
            String data = saved == null ? "" : FixtureText.data(saved);
            return key + (metadata == 0 ? "" : ":" + metadata) + (data.isEmpty() ? "" : "  " + data);
        } catch (IllegalArgumentException refused) {
            throw new IllegalArgumentException(key + at + ": " + refused.getMessage());
        }
    }
}
