package worldline.cli;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.DeflaterOutputStream;

/** {@code playtest export} on a region file with one chunk on each side of x 0. */
public final class ExportCommandTest {
    private static final int SECTOR = 4096;
    private static Path root;

    private ExportCommandTest() {}

    public static void main(String[] arguments) throws Exception {
        root = Files.createTempDirectory("worldline-export-");
        Path region = Files.createDirectories(root.resolve("Lab/region"));
        Files.write(region.resolve("r.-1.-1.mcr"), region(31, 30, chunk(-1, -2)));
        Files.write(region.resolve("r.0.-1.mcr"), region(0, 30, chunk(0, -2)));
        exports();
        refusals();
        System.out.println("ExportCommandTest passed");
    }

    private static void exports() throws Exception {
        String told = export(0, "--world", root.resolve("Lab").toString(), "--from", "1", "66", "-19",
                "--to", "-2", "64", "-20", "--name", "line", "--block", "200=examplemod:pump",
                "--sources", root.resolve("specs").toString());
        Path file = root.resolve("specs/fixtures/line.fixture");
        require(told.startsWith(" EXPORT  line  4 x 3 x 2  8 blocks\n wrote ") && told.contains("line.fixture"), told);
        List<String> expected = List.of("# line 4 x 3 x 2",
                "0 0 0  b1.7.3:stone",
                "0 1 0  b1.7.3:chest:3  {Items: [{Slot: 0, id: 263, Count: 16},"
                        + " {Slot: 26, id: 35, Count: 2, Damage: 14}]}",
                "0 1 1  b1.7.3:chest",
                "1 0 0  b1.7.3:stone",
                "2 0 0  b1.7.3:stone",
                "2 1 0  examplemod:pump:7  {Items: [{Slot: 0b, id: 5s, Count: 1b, Damage: 0s}],"
                        + " Level: 0, Name: \"a \\\"b\\\"\","
                        + " heat: 0.5f, total: 9L}",
                "2 1 1  b1.7.3:mob_spawner  {Delay: 0, EntityId: \"Pig\"}",
                "3 0 0  b1.7.3:stone");
        require(Files.readAllLines(file).equals(expected), String.join("\n", Files.readAllLines(file)));
        byte[] before = Files.readAllBytes(file);
        export(0, "--world=" + root.resolve("Lab"), "--from=-2,64,-20", "--to=1,66,-19", "--name=line",
                "--block=200=examplemod:pump", "--sources=" + root.resolve("specs"));
        require(java.util.Arrays.equals(before, Files.readAllBytes(file)), "the same box gives the same file");
    }

    private static void refusals() throws Exception {
        String lab = "--world=" + root.resolve("Lab"), from = "--from=-2,64,-20", name = "--name=x";
        refused("--world, --from, --to and --name are all needed", lab);
        refused("block 200 at 0 65 -20 is not a block of the game; name it with --block 200=yourmod:its_name",
                lab, from, "--to=1,66,-19", name);
        refused("the world has no saved chunk at x 16..31, z -32..-17", lab, from, "--to=16,64,-20", name);
        refused("is not a saved world: it has no region folder", "--world=" + root, from, "--to=1,66,-19", name);
        refused("y goes from 0 to 127, not 128", lab, "--from=0,128,-20", "--to=0,128,-20", name);
        refused("a fixture is 1..128 x 1..62 x 1..128 blocks, not 1 x 64 x 1", lab, "--from=0,0,-20", "--to=0,63,-20",
                name);
        refused("--from needs three whole numbers: X Y Z", lab, "--from", "1", "2", "--to=1,2,3", name);
        refused("--block needs ID=KEY", lab, "--block=pump", name);
        refused("invalid fixture name: ../x", lab, from, "--to=1,66,-19", "--name=../x");
        refused("unknown option --size", lab, "--size=3");
        require(Files.notExists(Path.of("src/playtest/fixtures/x.fixture")), "a refused export writes nothing");
    }

    /** Stone at y 64 of the row z -20, x -2..1, and the blocks with data on it. */
    private static byte[] chunk(int chunkX, int chunkZ) throws IOException {
        byte[] blocks = new byte[16 * 16 * 128], data = new byte[blocks.length / 2];
        List<Object> entities = new ArrayList<>();
        for (int x = Math.max(-2, chunkX * 16); x < Math.min(2, chunkX * 16 + 16); x++)
            put(blocks, data, x, 64, -20, 1, 0);
        if (chunkX < 0) {
            put(blocks, data, -2, 65, -20, 54, 3);
            put(blocks, data, -2, 65, -19, 54, 0);
            entities.add(entity("Chest", -2, 65, -20,
                    Map.of("Items", List.of(item(0, 263, 16, 0), item(26, 35, 2, 14)))));
            entities.add(entity("Chest", -2, 65, -19, Map.of("Items", List.of())));
        } else {
            put(blocks, data, 0, 65, -20, 200, 7);
            put(blocks, data, 0, 65, -19, 52, 0);
            entities.add(entity("Pump", 0, 65, -20, Map.of("Level", 0, "heat", 0.5f, "total", 9L, "Name", "a \"b\"",
                    "Items", List.of(item(0, 5, 1, 0)))));
            entities.add(entity("MobSpawner", 0, 65, -19, Map.of("EntityId", "Pig", "Delay", (short) 0)));
        }
        Map<String, Object> level = Map.of("Blocks", blocks, "Data", data, "TileEntities", entities, "xPos", chunkX,
                "zPos", chunkZ);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(bytes))) {
            out.writeByte(10); out.writeUTF("");
            write(out, Map.of("Level", level));
        }
        return bytes.toByteArray();
    }

    private static void put(byte[] blocks, byte[] data, int x, int y, int z, int id, int metadata) {
        int index = (x & 15) << 11 | (z & 15) << 7 | y;
        blocks[index] = (byte) id;
        data[index >> 1] |= (byte) (index % 2 == 0 ? metadata : metadata << 4);
    }

    private static Map<String, Object> entity(String id, int x, int y, int z, Map<String, Object> more) {
        Map<String, Object> entity = new TreeMap<>(more);
        entity.putAll(Map.of("id", id, "x", x, "y", y, "z", z));
        return entity;
    }

    private static Map<String, Object> item(int slot, int id, int count, int damage) {
        return Map.of("Slot", (byte) slot, "id", (short) id, "Count", (byte) count, "Damage", (short) damage);
    }

    private static byte[] region(int x, int z, byte[] chunk) {
        int sectors = (chunk.length + 5 + SECTOR - 1) / SECTOR;
        ByteBuffer file = ByteBuffer.allocate((2 + sectors) * SECTOR);
        file.putInt((x + z * 32) * 4, 2 << 8 | sectors);
        file.position(2 * SECTOR);
        file.putInt(chunk.length + 1).put((byte) 2).put(chunk);
        return file.array();
    }

    private static int type(Object value) {
        return value instanceof Byte ? 1 : value instanceof Short ? 2 : value instanceof Integer ? 3
                : value instanceof Long ? 4 : value instanceof Float ? 5 : value instanceof byte[] ? 7
                : value instanceof String ? 8 : value instanceof List ? 9 : 10;
    }

    private static void write(DataOutputStream out, Object value) throws IOException {
        switch (type(value)) {
            case 1: out.writeByte((Byte) value); break;
            case 2: out.writeShort((Short) value); break;
            case 3: out.writeInt((Integer) value); break;
            case 4: out.writeLong((Long) value); break;
            case 5: out.writeFloat((Float) value); break;
            case 7: out.writeInt(((byte[]) value).length); out.write((byte[]) value); break;
            case 8: out.writeUTF((String) value); break;
            case 9:
                List<?> list = (List<?>) value;
                out.writeByte(list.isEmpty() ? 1 : type(list.get(0)));
                out.writeInt(list.size());
                for (Object each : list) write(out, each);
                break;
            default:
                for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
                    out.writeByte(type(entry.getValue()));
                    out.writeUTF((String) entry.getKey());
                    write(out, entry.getValue());
                }
                out.writeByte(0);
        }
    }

    private static void refused(String message, String... options) throws Exception {
        String told = export(2, options);
        require(told.contains(message), "expected " + message + " but: " + told);
    }

    private static String export(int status, String... options) throws Exception {
        List<String> command = new ArrayList<>(List.of("playtest", "export"));
        command.addAll(List.of(options));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream stream = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        int actual = PlaytestCommand.run(command.toArray(String[]::new), stream, stream);
        String told = bytes.toString(StandardCharsets.UTF_8).replace("\r", "");
        require(actual == status, "exit " + actual + ": " + told);
        return told;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
