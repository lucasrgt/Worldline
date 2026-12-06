import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Isolated positive and fail-closed self-tests for multi-game EvidencePin verification. */
public final class EvidencePinTest {
    private static final String B173_SRV = "1".repeat(64);
    private static final String B173_CLI = "2".repeat(64);
    private static final String M125_SRV = "3".repeat(64);
    private static final String M125_CLI = "4".repeat(64);

    private EvidencePinTest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 0) throw new IllegalArgumentException("no arguments expected");
        testMultiGameVerifyAndSeal();
        testCrossGameHashMismatchFailsClosed();
        testWrongPinPathFailsClosed();
        testMissingGameArtifactDescriptorFailsClosed();
        testSchema3KeyRule();
        testGameJdk();
        System.out.println("  evidence pin self-test: passed");
    }

    private static void testMultiGameVerifyAndSeal() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-ok-");
        try {
            seedFixture(root, M125_SRV, M125_CLI, "evidence/1.2.5/vanilla/protocol/PIN");
            EvidencePin.verify(root);
            Files.writeString(root.resolve("evidence/1.2.5/vanilla/protocol/suite.tsv"),
                    "updated-suite\n", StandardCharsets.UTF_8);
            expectFail(() -> EvidencePin.verify(root), "drifted from its PIN");
            EvidencePin.seal(root, "1.2.5/vanilla/protocol");
            EvidencePin.verify(root);
            Path receipt = root.resolve("evidence/1.2.5/vanilla/protocol/receipts/seal.properties");
            String sealed = Files.readString(receipt, StandardCharsets.UTF_8);
            Files.writeString(receipt, sealed.replaceAll("evidence.sha256=[0-9a-f]{64}",
                    "evidence.sha256=" + "0".repeat(64)), StandardCharsets.UTF_8);
            expectFail(() -> EvidencePin.verify(root), "does not match its PIN");
            Files.writeString(receipt, sealed.replace("mode=seal", "mode=fast"), StandardCharsets.UTF_8);
            expectFail(() -> EvidencePin.verify(root), "is no full receipt");
            Files.writeString(receipt, sealed, StandardCharsets.UTF_8);
            Files.writeString(root.resolve("evidence/1.2.5/vanilla/protocol/suite.tsv"), "resealed\n",
                    StandardCharsets.UTF_8);
            EvidencePin.seal(root, "1.2.5/vanilla/protocol"); // drops the stale receipt, writes a new one
            EvidencePin.verify(root);
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    private static void testCrossGameHashMismatchFailsClosed() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-hash-");
        try {
            seedFixture(root, B173_SRV, M125_CLI, "evidence/1.2.5/vanilla/protocol/PIN");
            expectFail(() -> EvidencePin.verify(root), "another official server JAR");
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    private static void testWrongPinPathFailsClosed() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-path-");
        try {
            seedFixture(root, M125_SRV, M125_CLI, "evidence/1.2.5/vanilla/other/PIN");
            expectFail(() -> EvidencePin.verify(root),
                    "1.2.5/vanilla/protocol.pin must be evidence/1.2.5/vanilla/protocol/PIN");
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    private static void testMissingGameArtifactDescriptorFailsClosed() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-desc-");
        try {
            seedFixture(root, M125_SRV, M125_CLI, "evidence/1.2.5/vanilla/protocol/PIN");
            Files.delete(root.resolve("games/1.2.5/artifacts/minecraft-1.2.5-server.properties"));
            expectFail(() -> EvidencePin.verify(root), "minecraft-1.2.5-server.properties");
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    /**
     * The game JDK: a seal takes the canonical build from a full receipt of the sealed evidence, a receipt of
     * another game JDK fails the gate, and canonical evidence fails a PIN still on the secondary JDK.
     */
    private static void testGameJdk() throws Exception {
        Path root = Files.createTempDirectory("worldline-pin-jdk-");
        String java8 = "1.8.0_514-b01", key = "evidence/1.2.5/vanilla/protocol/";
        try {
            seedFixture(root, M125_SRV, M125_CLI, key + "PIN");
            Files.writeString(root.resolve(key + "suite.tsv"), "java8-suite\n", StandardCharsets.UTF_8);
            String hash = EvidencePin.evidenceHash(root, java.util.List.of(key + "suite.tsv"));
            write(root, key + "receipts/freeze.properties", "schema=2\ngame=1.2.5\nvariant=vanilla\n"
                    + "domain=protocol\nmode=full\njdk=21.0.13+9-LTS\ngame.jdk=" + java8 + "\nevidence.sha256="
                    + hash + "\n");
            write(root, key + "receipts/verify.properties", "schema=2\ngame=1.2.5\nvariant=vanilla\n"
                    + "domain=protocol\nmode=full\njdk=21.0.13+9-LTS\nevidence.sha256=" + hash + "\n");
            EvidencePin.seal(root, "1.2.5/vanilla/protocol");
            String pin = Files.readString(root.resolve(key + "PIN"), StandardCharsets.UTF_8);
            if (!pin.contains("\njdk=temurin-" + java8 + "\n"))
                throw new IllegalStateException("a seal did not adopt the canonical game JDK: " + pin);
            if (Files.exists(root.resolve(key + "receipts/verify.properties")))
                throw new IllegalStateException("a seal kept a receipt of another game JDK");
            EvidencePin.verify(root);
            write(root, key + "receipts/verify.properties", "schema=2\ngame=1.2.5\nvariant=vanilla\n"
                    + "domain=protocol\nmode=full\njdk=21.0.13+9-LTS\nevidence.sha256=" + hash + "\n");
            expectFail(() -> EvidencePin.verify(root), "ran on game JDK 21.0.13+9");
            Files.delete(root.resolve(key + "receipts/verify.properties"));
            Path policy = root.resolve(GameJdk.FILE);
            Files.writeString(policy, Files.readString(policy, StandardCharsets.UTF_8)
                    .replace("evidence=pending", "evidence=canonical"), StandardCharsets.UTF_8);
            expectFail(() -> EvidencePin.verify(root), "reseal it on temurin-" + java8);
        } finally {
            SafeTreeDelete.delete(root);
        }
    }

    private static void seedFixture(Path root, String pin125Srv, String pin125Cli,
            String pin125Path) throws Exception {
        write(root, GameJdk.FILE, Files.readString(Path.of("").toAbsolutePath().resolve(GameJdk.FILE),
                StandardCharsets.UTF_8).replace("evidence=canonical", "evidence=pending"));
        write(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-server.properties", "expected.sha256=" + B173_SRV
                + "\n");
        write(root, "games/b1.7.3/artifacts/minecraft-b1.7.3-client.properties", "expected.sha256=" + B173_CLI
                + "\n");
        write(root, "games/1.2.5/artifacts/minecraft-1.2.5-server.properties", "expected.sha256=" + M125_SRV + "\n");
        write(root, "games/1.2.5/artifacts/minecraft-1.2.5-client.properties", "expected.sha256=" + M125_CLI + "\n");
        write(root, "evidence/b1.7.3/vanilla/protocol/suite.tsv", "b173-suite\n");
        write(root, "evidence/1.2.5/vanilla/protocol/suite.tsv", "125-suite\n");
        String b173Hash = EvidencePin.evidenceHash(root,
                java.util.List.of("evidence/b1.7.3/vanilla/protocol/suite.tsv"));
        String m125Hash = EvidencePin.evidenceHash(root,
                java.util.List.of("evidence/1.2.5/vanilla/protocol/suite.tsv"));
        write(root, "evidence/b1.7.3/vanilla/protocol/PIN",
                pin("b1.7.3", "vanilla", "protocol", B173_SRV, B173_CLI, b173Hash));
        write(root, pin125Path,
                pin("1.2.5", "vanilla", "protocol", pin125Srv, pin125Cli, m125Hash));
        String manifest = String.join("\n",
                "schema=2",
                "games=b1.7.3,1.2.5",
                "game=b1.7.3",
                "entries=vanilla/protocol",
                "vanilla/protocol.title=b1.7.3 protocol",
                "vanilla/protocol.pin=evidence/b1.7.3/vanilla/protocol/PIN",
                "vanilla/protocol.evidence=evidence/b1.7.3/vanilla/protocol/suite.tsv",
                "vanilla/protocol.producers=evidence/b1.7.3/vanilla/protocol/smokes/",
                "vanilla/protocol.qualify=--qualify protocol",
                "1.2.5.entries=vanilla/protocol",
                "1.2.5/vanilla/protocol.title=1.2.5 protocol",
                "1.2.5/vanilla/protocol.pin=" + pin125Path,
                "1.2.5/vanilla/protocol.evidence=evidence/1.2.5/vanilla/protocol/suite.tsv",
                "1.2.5/vanilla/protocol.producers=evidence/b1.7.3/vanilla/protocol/smokes/",
                "1.2.5/vanilla/protocol.qualify=--qualify protocol") + "\n";
        write(root, "evidence/manifest.properties", manifest);
    }

    private static String pin(String game, String variant, String domain, String srv, String cli,
            String hash) {
        return String.join("\n",
                "schema=2",
                "game=" + game,
                "variant=" + variant,
                "domain=" + domain,
                "official.server.sha256=" + srv,
                "official.client.sha256=" + cli,
                "mapped.twin=retromcp",
                "jdk=temurin-21.0.13+9",
                "evidence.sha256=" + hash,
                "inputs=synthetic",
                "twins=official,mapped",
                "divergence=0",
                "qualified.commit=HEAD") + "\n";
    }

    /**
     * Every schema-3 PIN of the manifest passes the shared key rule, and each one-key break of a copy of
     * one of them fails it: a missing {@code loader.hooks}, an unknown launch, claim or config hash.
     */
    private static void testSchema3KeyRule() throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        java.util.Properties manifest = EvidencePin.load(root.resolve(EvidencePin.MANIFEST));
        java.util.Properties sample = null;
        for (String entry : ChangedDomains.entries(manifest)) {
            Path path = root.resolve(manifest.getProperty(entry + ".pin").trim());
            java.util.Properties pin = EvidencePin.load(path);
            if (!"3".equals(pin.getProperty("schema"))) continue;
            EvidencePin.modSetKeys(path, pin);
            sample = pin;
        }
        if (sample == null) throw new IllegalStateException("no committed schema-3 PIN to test the key rule on");
        Path where = Path.of("PIN");
        for (String[] change : new String[][] {{"loader.hooks", null, "lacks loader.hooks"},
                {"loader.launch", null, "lacks loader.launch"}, {"loader.launch", "fabric", "loader.launch must be"},
                {"claim", "neutral", "claim must be"}, {"loader.1", " ", "lacks loader.1"},
                {"mod.config.sha256", "abc", "mod.config.sha256 is malformed"}}) {
            java.util.Properties broken = new java.util.Properties();
            broken.putAll(sample);
            if (change[1] == null) broken.remove(change[0]);
            else broken.setProperty(change[0], change[1]);
            expectFail(() -> EvidencePin.modSetKeys(where, broken), change[2]);
        }
    }

    static void write(Path root, String relative, String text) throws Exception {
        Path target = root.resolve(relative);
        Files.createDirectories(target.getParent());
        Files.writeString(target, text, StandardCharsets.UTF_8);
    }

    static void expectFail(Check action, String expectedFragment) throws Exception {
        try {
            action.run();
        } catch (Exception error) {
            if (error.getMessage() != null && error.getMessage().contains(expectedFragment)) return;
            throw new IllegalStateException("unexpected failure message: " + error.getMessage(), error);
        }
        throw new IllegalStateException("expected failure containing: " + expectedFragment);
    }

    @FunctionalInterface
    interface Check {
        void run() throws Exception;
    }
}
