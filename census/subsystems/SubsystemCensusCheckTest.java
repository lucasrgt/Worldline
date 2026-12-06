import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Properties;

/** Fast self-test for {@link SubsystemClassFile}, {@link SubsystemExtractor}, and {@link SubsystemCensusCheck}. */
public final class SubsystemCensusCheckTest {
    private SubsystemCensusCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        Path fixture = Files.createTempDirectory("worldline-subsystems-test-");
        try {
            Files.createDirectories(fixture.resolve("evidence/b1.7.3/vanilla/protocol/smokes/fake-smoke"));
            testSyntheticBytecodeExtraction();
            testVerifierContracts(fixture);
            System.out.println("  subsystem census self-test: passed");
        } finally {
            SafeTreeDelete.delete(fixture);
        }
    }

    private static void testSyntheticBytecodeExtraction() throws IOException {
        byte[] guiBytes = buildClass("net/minecraft/src/GuiFakeScreen", "net/minecraft/src/GuiScreen", null, null);
        byte[] sndBytes = buildClass("net/minecraft/src/FakeSoundCaller", "java/lang/Object",
                "trigger", "random.test");
        SubsystemClassFile.ClassInfo gui = SubsystemClassFile.read(guiBytes);
        SubsystemClassFile.ClassInfo snd = SubsystemClassFile.read(sndBytes);
        Map<String, SubsystemClassFile.ClassInfo> client = Map.of(gui.name(), gui, snd.name(), snd);
        List<SubsystemExtractor.Item> items = SubsystemExtractor.extractFromModels(
                client, SubsystemMappings.empty(), Map.of(), SubsystemMappings.empty());
        require(items.size() == 2, "expected 2 synthetic items, got " + items);
        require("gui:GuiFakeScreen".equals(items.get(0).subsystem()), "missing gui item: " + items);
        require("sound:random.test".equals(items.get(1).subsystem()), "missing sound item: " + items);
    }

    private static void testVerifierContracts(Path root) {
        SubsystemExtractor.Item guiItem = new SubsystemExtractor.Item(
                "gui:GuiFakeScreen", "gui-screen", "net/minecraft/src/GuiFakeScreen", "rendering");
        SubsystemExtractor.Item sndItem = new SubsystemExtractor.Item(
                "sound:random.test", "sound", "net/minecraft/src/FakeSoundCaller#trigger", "client-simulation");
        List<SubsystemExtractor.Item> extracted = List.of(guiItem, sndItem);
        SubsystemCensus.Row guiRow = new SubsystemCensus.Row(
                guiItem.subsystem(), guiItem.kind(), guiItem.classOrMember(),
                guiItem.domain(), "COVERED", "evidence/b1.7.3/vanilla/protocol/smokes/fake-smoke");
        SubsystemCensus.Row sndRow = new SubsystemCensus.Row(
                sndItem.subsystem(), sndItem.kind(), sndItem.classOrMember(),
                sndItem.domain(), "UNCOVERED", "none");
        Properties okBase = baseline(1, Map.of("sound", 1));
        List<String> clean = SubsystemCensusCheck.verifyData(root, List.of(guiRow, sndRow), extracted, okBase);
        require(clean.isEmpty(), "clean fixture failed: " + clean);

        List<String> missing = SubsystemCensusCheck.verifyData(root, List.of(guiRow), extracted,
                baseline(0, Map.of()));
        require(has(missing, "unlisted bytecode subsystem"), "missing item not caught: " + missing);

        SubsystemCensus.Row staleRow = new SubsystemCensus.Row(
                "gui:GuiGhost", "gui-screen", "net/minecraft/src/GuiGhost", "rendering", "UNCOVERED", "none");
        List<String> stale = SubsystemCensusCheck.verifyData(root, List.of(guiRow, staleRow, sndRow),
                extracted, baseline(2, Map.of("gui-screen", 1, "sound", 1)));
        require(has(stale, "stale census row"), "stale row not caught: " + stale);

        List<String> grew = SubsystemCensusCheck.verifyData(root, List.of(guiRow, sndRow), extracted,
                baseline(0, Map.of()));
        require(has(grew, "grew"), "ratchet growth not caught: " + grew);

        List<String> shrank = SubsystemCensusCheck.verifyData(root, List.of(guiRow, sndRow), extracted,
                baseline(2, Map.of("sound", 2)));
        require(has(shrank, "shrank"), "ratchet shrink not caught: " + shrank);

        SubsystemCensus.Row badEv = new SubsystemCensus.Row(
                guiRow.subsystem(), guiRow.kind(), guiRow.classOrMember(),
                guiRow.domain(), "COVERED", "evidence/b1.7.3/vanilla/protocol/smokes/nonexistent-smoke");
        List<String> badEvRes = SubsystemCensusCheck.verifyData(root, List.of(badEv, sndRow), extracted, okBase);
        require(has(badEvRes, "missing evidence path"), "missing evidence not caught: " + badEvRes);

        SubsystemCensus.Row badUnc = new SubsystemCensus.Row(
                sndRow.subsystem(), sndRow.kind(), sndRow.classOrMember(),
                sndRow.domain(), "UNCOVERED", "evidence/b1.7.3/vanilla/protocol/smokes/fake-smoke");
        List<String> badUncRes = SubsystemCensusCheck.verifyData(root, List.of(guiRow, badUnc), extracted, okBase);
        require(has(badUncRes, "evidence=none"), "non-none UNCOVERED evidence not caught: " + badUncRes);

        List<String> unsorted = SubsystemCensusCheck.verifyData(root, List.of(sndRow, guiRow), extracted, okBase);
        require(has(unsorted, "unsorted"), "unsorted rows not caught: " + unsorted);
    }

    private static Properties baseline(int total, Map<String, Integer> perKind) {
        Properties props = new Properties();
        props.setProperty("schema", "1");
        props.setProperty("uncovered.total", Integer.toString(total));
        for (String kind : SubsystemExtractor.KINDS) {
            props.setProperty("uncovered." + kind, Integer.toString(perKind.getOrDefault(kind, 0)));
        }
        return props;
    }

    private static byte[] buildClass(String name, String superName, String method, String soundLit)
            throws IOException {
        ByteArrayOutputStream raw = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(raw);
        out.writeInt(0xCAFEBABE);
        out.writeShort(0);
        out.writeShort(52);
        boolean withSound = method != null && soundLit != null;
        out.writeShort(withSound ? 16 : 5);
        writeUtf8(out, name);
        writeClass(out, 1);
        writeUtf8(out, superName);
        writeClass(out, 3);
        if (withSound) {
            writeUtf8(out, method);
            writeUtf8(out, "()V");
            writeUtf8(out, "Code");
            writeUtf8(out, soundLit);
            out.writeByte(8); out.writeShort(8);
            writeUtf8(out, "net/minecraft/src/World");
            writeClass(out, 10);
            writeUtf8(out, "playSoundEffect");
            writeUtf8(out, "(DDDLjava/lang/String;FF)V");
            out.writeByte(12); out.writeShort(12); out.writeShort(13);
            out.writeByte(10); out.writeShort(11); out.writeShort(14);
        }
        out.writeShort(0x0021);
        out.writeShort(2);
        out.writeShort(4);
        out.writeShort(0);
        out.writeShort(0);
        if (!withSound) {
            out.writeShort(0);
        } else {
            out.writeShort(1);
            out.writeShort(0x0001); out.writeShort(5); out.writeShort(6);
            out.writeShort(1);
            out.writeShort(7);
            byte[] code = new byte[] { 18, 9, (byte) 182, 0, 15, (byte) 177 };
            out.writeInt(12 + code.length);
            out.writeShort(4); out.writeShort(1);
            out.writeInt(code.length); out.write(code);
            out.writeShort(0); out.writeShort(0);
        }
        out.writeShort(0);
        return raw.toByteArray();
    }

    private static void writeUtf8(DataOutputStream out, String value) throws IOException {
        out.writeByte(1); out.writeUTF(value);
    }

    private static void writeClass(DataOutputStream out, int utf8Idx) throws IOException {
        out.writeByte(7); out.writeShort(utf8Idx);
    }

    private static boolean has(List<String> problems, String needle) {
        return problems.stream().anyMatch(p -> p.contains(needle));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }
}
