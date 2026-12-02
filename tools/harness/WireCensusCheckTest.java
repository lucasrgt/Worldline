import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** Self-tests for {@link WireCensusCheck}. */
public final class WireCensusCheckTest {
    private static final List<String> REQUIRED_FILES = List.of(
            RatchetCheck.POLICY,
            "evidence/b1.7.3/vanilla/wire/PIN",
            "evidence/1.2.5/vanilla/wire/PIN",
            "tools/harness/wire/evidence/session.trace",
            "tools/harness/wire/evidence/b1.7.3-multi/session.trace",
            "tools/harness/wire/evidence/b1.7.3-rare/session.trace",
            "tools/harness/wire/evidence/b1.7.3-rare-multi/session.trace",
            "tools/harness/wire/evidence/1.2.5/session.trace",
            "tools/harness/wire/evidence/1.2.5-multi/session.trace",
            "tools/harness/wire/evidence/1.2.5-rare/session.trace",
            "tools/harness/wire/evidence/1.2.5-rare-multi/session.trace");

    private WireCensusCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        String live = WireCensusCheck.execute(root);
        if (!live.contains("b1.7.3 64/71 (64/64 reachable)")
                || !live.contains("1.2.5 78/85 (78/78 reachable)")) {
            throw new IllegalStateException("unexpected live wire census: " + live);
        }

        Path tmp = Files.createTempDirectory("wire-census-test");
        try {
            copyFixture(root, tmp);
            WireCensusCheck.execute(tmp);

            Path rare = tmp.resolve("tools/harness/wire/evidence/b1.7.3-rare/session.trace");
            String origTrace = Files.readString(rare, StandardCharsets.UTF_8);
            String dropped = origTrace.replaceAll("(?m)^.*\\b0x3C\\b.*\\R?", "");
            Files.writeString(rare, dropped, StandardCharsets.UTF_8);
            expectFailure(tmp, "dropped packet-dir 0x3C");
            Files.writeString(rare, origTrace, StandardCharsets.UTF_8);

            Path pin = tmp.resolve("evidence/1.2.5/vanilla/wire/PIN");
            String origPin = Files.readString(pin, StandardCharsets.UTF_8);
            Files.writeString(pin, origPin.replace("coverage.floor.packet-dirs=91",
                    "coverage.floor.packet-dirs=50"), StandardCharsets.UTF_8);
            expectFailure(tmp, "lowered PIN floor");
        } finally {
            deleteTree(tmp);
        }
        System.out.println("  wire census check self-test: passed (" + live + ")");
    }

    private static void copyFixture(Path srcRoot, Path dstRoot) throws Exception {
        for (String rel : REQUIRED_FILES) {
            Path src = srcRoot.resolve(rel);
            Path dst = dstRoot.resolve(rel);
            Files.createDirectories(dst.getParent());
            Files.copy(src, dst);
        }
    }

    private static void expectFailure(Path root, String label) throws Exception {
        try {
            WireCensusCheck.execute(root);
        } catch (IllegalStateException expected) {
            return;
        }
        throw new IllegalStateException("WireCensusCheck should have rejected " + label);
    }

    private static void deleteTree(Path target) throws Exception {
        try (Stream<Path> walk = Files.walk(target)) {
            for (Path p : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
