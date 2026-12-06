import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Fail-closed self-test for {@link CrossCheck}: proves that injected disagreements across all six
 * consistency axes, new unregistered findings, stale audited findings, and strict mode all fail.
 */
public final class CrossCheckTest {
    private static final String SMOKES = "evidence/b1.7.3/vanilla/protocol/smokes/";
    private CrossCheckTest() { }

    public static void main(String[] arguments) throws Exception {
        Path root = Path.of("").toAbsolutePath().normalize();
        testEvaluatorRatchet();
        testSpawnDisagreement(root);
        testBlocksAndCombatDisagreement(root);
        testPacketsDisagreement(root);
        testClientWireDisagreement(root);
        CrossCheckWireReplay.test(root);
        testNbtSchemaDisagreement(root);
        testLightTorchBfsAndZeroDetection(root);
        testTileTicksNegativeDelayDetection(root);
        testTraceOverlayInjection(root);
        System.out.println("  cross-oracle self-test: passed (all 6 axes + ratchet fail-closed)");
    }

    /** The connect-mode packet sequence against the wire login: agreement, then a moved packet. */
    private static void testClientWireDisagreement(Path root) throws Exception {
        List<String> net = CrossCheckModel.readLines(root.resolve(CrossCheckClientWire.NET));
        List<String> wire = CrossCheckModel.readLines(root.resolve(CrossCheckClientWire.WIRE));
        require(CrossCheckClientWire.compare(net, wire).status() == CrossCheckModel.Status.AGREE,
                "client connect packets do not agree with the wire login");
        List<String> late = net.stream()
                .map(line -> line.startsWith("4 < 0x02") ? "5" + line.substring(1) : line).toList();
        require(CrossCheckClientWire.compare(late, wire).status() == CrossCheckModel.Status.FINDING,
                "a handshake reply one tick late was not detected");
        List<String> missing = net.stream().filter(line -> !line.contains(" > 0x01 ")).toList();
        require(CrossCheckClientWire.compare(missing, wire).status() == CrossCheckModel.Status.FINDING,
                "a missing login packet was not detected");
    }

    private static void testEvaluatorRatchet() {
        CrossCheckModel.CheckResult ok = new CrossCheckModel.CheckResult(
                "ok-1", "spawn-chunks", "a vs b", "f", CrossCheckModel.Status.AGREE, "match");
        CrossCheckModel.CheckResult finding = new CrossCheckModel.CheckResult(
                "bug-1", "light", "a vs b", "f", CrossCheckModel.Status.FINDING, "mismatch");
        CrossCheckModel.FindingSpec audited = new CrossCheckModel.FindingSpec(
                "bug-1", "CL-01", "audited finding with five words");
        require(CrossCheckModel.evaluate(List.of(ok), List.of(), false).isEmpty(), "clean pass failed");
        require(!CrossCheckModel.evaluate(List.of(ok, finding), List.of(), false).isEmpty(),
                "unregistered finding did not fail closed");
        require(CrossCheckModel.evaluate(List.of(ok, finding), List.of(audited), false).isEmpty(),
                "audited finding failed in non-strict mode");
        require(!CrossCheckModel.evaluate(List.of(ok, finding), List.of(audited), true).isEmpty(),
                "strict mode did not fail on audited finding");
        require(!CrossCheckModel.evaluate(List.of(ok), List.of(audited), false).isEmpty(),
                "stale audited finding did not fail closed");
    }

    private static void testSpawnDisagreement(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-spawn-");
        try {
            copyFile(root, tmp, "evidence/b1.7.3/vanilla/server-simulation/m1-world.trace");
            copyFile(root, tmp, "evidence/b1.7.3/vanilla/server-simulation/m1-world.sha256");
            copyFile(root, tmp, "evidence/b1.7.3/vanilla/saves/fresh-world.digest");
            copyFile(root, tmp, "evidence/b1.7.3/vanilla/saves/fresh-world-stop.digest");
            require(CrossCheckSpawn.checkB173LockstepVsSavesFresh(tmp).status()
                    == CrossCheckModel.Status.AGREE, "baseline spawn fresh check failed");
            Path digest = tmp.resolve("evidence/b1.7.3/vanilla/saves/fresh-world.digest");
            String broken = Files.readString(digest, StandardCharsets.UTF_8)
                    .replace("chunk 2 0 sector=3", "chunk 99 99 sector=3");
            Files.writeString(digest, broken, StandardCharsets.UTF_8);
            require(CrossCheckSpawn.checkB173LockstepVsSavesFresh(tmp).status()
                    == CrossCheckModel.Status.FINDING, "injected spawn chunk drift was not caught");
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static void testBlocksAndCombatDisagreement(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-blocks-");
        try {
            copyFile(root, tmp, "evidence/b1.7.3/vanilla/protocol/suite.tsv");
            copyFile(root, tmp, "behavior/functional-census/entities/drops.tsv");
            copyFile(root, tmp, "behavior/functional-census/entities/combat.tsv");
            copyFile(root, tmp, SMOKES + "m585-armor-durability-hit-set/smoke.properties");
            require(CrossCheckBlocks.checkProtocolVsCensusMobDrops(tmp).status()
                    == CrossCheckModel.Status.AGREE, "baseline mob drops failed");
            Path drops = tmp.resolve("behavior/functional-census/entities/drops.tsv");
            String brokenDrops = Files.readString(drops, StandardCharsets.UTF_8)
                    .replace("\t289\t0\titem.sulphur\t43", "\t289\t0\titem.sulphur\t0");
            Files.writeString(drops, brokenDrops, StandardCharsets.UTF_8);
            require(CrossCheckBlocks.checkProtocolVsCensusMobDrops(tmp).status()
                    == CrossCheckModel.Status.FINDING, "injected mob drop mismatch was not caught");
            require(CrossCheckBlocks.checkProtocolDifficultyVsCensusCombat(tmp).status()
                    == CrossCheckModel.Status.FINDING, "PR-03 difficulty finding not detected");
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static void testPacketsDisagreement(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-packets-");
        try {
            for (String rel : List.of(
                    "evidence/b1.7.3/vanilla/wire/session.trace",
                    "evidence/b1.7.3/vanilla/wire/session.sha256",
                    "evidence/b1.7.3/vanilla/wire/client-state.txt",
                    "evidence/b1.7.3/vanilla/wire/client-state.sha256",
                    "evidence/b1.7.3/vanilla/wire/multi/session.trace",
                    "evidence/b1.7.3/vanilla/wire/multi/session.sha256",
                    "evidence/b1.7.3/vanilla/wire/multi/client-state.txt",
                    "evidence/b1.7.3/vanilla/wire/multi/client-state.sha256",
                    "evidence/1.2.5/vanilla/wire/session.trace",
                    "evidence/1.2.5/vanilla/wire/session.sha256",
                    "evidence/1.2.5/vanilla/wire/client-state.txt",
                    "evidence/1.2.5/vanilla/wire/client-state.sha256",
                    "evidence/1.2.5/vanilla/wire/multi/session.trace",
                    "evidence/1.2.5/vanilla/wire/multi/session.sha256",
                    "evidence/1.2.5/vanilla/wire/multi/client-state.txt",
                    "evidence/1.2.5/vanilla/wire/multi/client-state.sha256",
                    "evidence/b1.7.3/vanilla/protocol/suite.tsv")) {
                copyFile(root, tmp, rel);
            }
            require(CrossCheckPackets.checkWireProtocolIdsAndInflatedSizes(tmp).status()
                    == CrossCheckModel.Status.AGREE, "baseline packets check failed");
            Path trace = tmp.resolve("evidence/b1.7.3/vanilla/wire/session.trace");
            String mutated = Files.readString(trace, StandardCharsets.UTF_8)
                    .replaceFirst("decomp_len=81920", "decomp_len=81921");
            Files.writeString(trace, mutated, StandardCharsets.UTF_8);
            Files.writeString(tmp.resolve("evidence/b1.7.3/vanilla/wire/session.sha256"),
                    CrossCheckModel.sha256File(trace) + "\n", StandardCharsets.UTF_8);
            require(CrossCheckPackets.checkWireProtocolIdsAndInflatedSizes(tmp).status()
                    == CrossCheckModel.Status.FINDING, "injected MapChunk size drift was not caught");
            testWireStreamDefects();
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    /** WR-14, WR-15 and WR-22/23/24 on synthetic wire traces: agreeing first, then each defect. */
    private static void testWireStreamDefects() throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-wire-");
        try {
            String place = "C2S 1 0x0F Place pos=(%s) dir=1 item=%s t=%d raw_sha256=x\n"
                    + "C2S 2 0x12 Animation entity=E1 anim=1 t=%3$d raw_sha256=x\n"
                    + "C2S 3 0x0A Flying onGround=true t=%3$d raw_sha256=x\n";
            String single = place.formatted("12,69,8", "4:7:0", 5) + place.formatted("4,69,8", "259:1:1", 6);
            String multi = place.formatted("8,69,6", "4:7:0", 5);
            String heart = "S2C 1 0x00 KeepAlive id=1 t=10 raw_sha256=x\n"
                    + "S2C 2 0x04 UpdateTime time=100 t=20 raw_sha256=x\n"
                    + "S2C 3 0x00 KeepAlive id=2 t=31 raw_sha256=x\n"
                    + "S2C 4 0x04 UpdateTime time=120 t=40 raw_sha256=x\n";
            writeWire(tmp, "evidence/b1.7.3/vanilla/wire/session.trace", single + heart);
            writeWire(tmp, "evidence/b1.7.3/vanilla/wire/multi/session.trace", multi.replace("C2S", "C1:C2S"));
            writeWire(tmp, "evidence/1.2.5/vanilla/wire/session.trace", single + heart);
            writeWire(tmp, "evidence/1.2.5/vanilla/wire/multi/session.trace",
                    multi.replace("C2S", "C1:C2S") + heart.replace("S2C", "C1:S2C"));
            require(CrossCheckPackets.checkWirePlaceStackCopy(tmp).status()
                    == CrossCheckModel.Status.AGREE, "synthetic WR-14 baseline failed");
            require(CrossCheckPackets.checkWireSwingBeforePlace(tmp).status()
                    == CrossCheckModel.Status.AGREE, "synthetic WR-15 baseline failed");
            require(CrossCheckPackets.checkWireNormalizationArtifacts(tmp).status()
                    == CrossCheckModel.Status.AGREE, "synthetic WR-22/23/24 baseline failed");
            writeWire(tmp, "evidence/1.2.5/vanilla/wire/session.trace", single.replace("item=4:7:0", "item=4:8:0")
                    + heart
                    + "S2C 5 0x67 SetSlot win=0 slot=37 item=4:7:0 t=41 raw_sha256=x\n");
            require(CrossCheckPackets.checkWirePlaceStackCopy(tmp).status()
                    == CrossCheckModel.Status.FINDING, "injected WR-14 place stack copy not caught");
            writeWire(tmp, "evidence/1.2.5/vanilla/wire/session.trace",
                    "C2S 0 0x12 Animation entity=E1 anim=1 t=5 raw_sha256=x\n" + single + heart);
            require(CrossCheckPackets.checkWireSwingBeforePlace(tmp).status()
                    == CrossCheckModel.Status.FINDING, "injected WR-15 swing-before-place not caught");
            for (String defect : List.of(single, single + heart.replace("time=120", "time=NORM"),
                    single + heart.replace("t=40", "t=4"))) {
                writeWire(tmp, "evidence/1.2.5/vanilla/wire/session.trace", defect);
                require(CrossCheckPackets.checkWireNormalizationArtifacts(tmp).status()
                        == CrossCheckModel.Status.FINDING, "injected WR-22/23/24 defect not caught");
            }
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static void writeWire(Path dir, String rel, String body) throws Exception {
        Files.createDirectories(dir.resolve(rel).getParent());
        Files.writeString(dir.resolve(rel), body, StandardCharsets.UTF_8);
    }

    private static void testNbtSchemaDisagreement(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-nbt-");
        try {
            copyDirFiles(root, tmp, "evidence/b1.7.3/vanilla/saves/schemas", ".schema");
            copyFile(root, tmp, "behavior/functional-census/entities/attributes.tsv");
            copyFile(root, tmp, SMOKES + "b173-entity-persistence-envelope-cycle/smoke.properties");
            require(CrossCheckNbt.checkB173EntitySchemasVsCensusAndProtocol(tmp).status()
                    == CrossCheckModel.Status.AGREE, "baseline entity schema check failed");
            Path pig = tmp.resolve("evidence/b1.7.3/vanilla/saves/schemas/entity-Pig.schema");
            String broken = Files.readString(pig, StandardCharsets.UTF_8)
                    .replace("Health TAG_Short", "Health TAG_Int");
            Files.writeString(pig, broken, StandardCharsets.UTF_8);
            require(CrossCheckNbt.checkB173EntitySchemasVsCensusAndProtocol(tmp).status()
                    == CrossCheckModel.Status.FINDING, "injected NBT tag type drift was not caught");
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static void testLightTorchBfsAndZeroDetection(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-light-");
        try {
            Map<Long, byte[][]> chunks = new TreeMap<>();
            chunks.put(CrossCheckLight.chunkKey(0, 0), CrossCheckLight.flatChunk(0, 0));
            CrossCheckLight.applyBlockEdit(chunks, 0, 63, 4, 50, 1);
            String[] zero = CrossCheckLight.computeDigests(chunks, false);
            String[] bfs = CrossCheckLight.computeDigests(chunks, true);
            require(!zero[2].equals(bfs[2]), "BFS torch light did not differ from zero blocklight");
            String c00Hash = HexDigest.sha256Hex(concat(chunks.get(CrossCheckLight.chunkKey(0, 0)))).substring(0, 16);
            byte[][] fresh00 = CrossCheckLight.flatChunk(0, 0);
            String freshHash = HexDigest.sha256Hex(concat(fresh00)).substring(0, 16);
            require(!freshHash.equals(c00Hash), "torch edit hash invariant failed");
            String fixedTrace = "client-trace 1\nc+ 0 0 " + freshHash + "\n" + CrossCheckFixtures.clientTick(96)
                    + "b 0 63 4 50 1\n" + CrossCheckFixtures.clientTick(100) + "d 100 blocks=" + bfs[0]
                    + " meta=" + bfs[1] + " light=" + bfs[2] + "\nend 7\n";
            Path tr = tmp.resolve("evidence/b1.7.3/vanilla/client-simulation/basics.trace");
            Files.createDirectories(tr.getParent());
            Files.writeString(tr, fixedTrace, StandardCharsets.UTF_8);
            Files.writeString(tmp.resolve("evidence/b1.7.3/vanilla/client-simulation/basics.sha256"),
                    CrossCheckModel.sha256File(tr) + "\n", StandardCharsets.UTF_8);
            require(CrossCheckLight.checkClientstepBasicsTorchLight(tmp).status()
                    == CrossCheckModel.Status.AGREE, "BFS-propagated torch trace should AGREE");
            require(CrossCheckLight.checkClientstepBasicsTorchLight(root).status()
                    == CrossCheckModel.Status.AGREE, "basics.trace torch light must match vanilla BFS light");
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static void testTileTicksNegativeDelayDetection(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-ticks-");
        try {
            require(CrossCheckTileTicks.check125SavesRoundtripTileTicks(root).status()
                    != CrossCheckModel.Status.FINDING, "1.2.5 saves must keep pending ticks non-negative");
            Path neg = tmp.resolve("evidence/1.2.5/vanilla/saves/roundtrip-diff.txt");
            Files.createDirectories(neg.getParent());
            Files.writeString(neg, CrossCheckFixtures.roundTripDiff(-17997), StandardCharsets.UTF_8);
            Files.writeString(tmp.resolve("evidence/1.2.5/vanilla/saves/roundtrip-diff-stop.txt"),
                    "saves-roundtrip-diff 1\nsummary unchanged_files=0 changed_files=0\n", StandardCharsets.UTF_8);
            require(CrossCheckTileTicks.check125SavesRoundtripTileTicks(tmp).status()
                    == CrossCheckModel.Status.FINDING, "SV-05 negative TileTicks.t not detected");
            for (String f : List.of("roundtrip-diff.txt", "roundtrip-diff-stop.txt")) {
                Path p = tmp.resolve("evidence/1.2.5/vanilla/saves/" + f);
                Files.createDirectories(p.getParent());
                Files.writeString(p, CrossCheckFixtures.roundTripDiff(3), StandardCharsets.UTF_8);
            }
            require(CrossCheckTileTicks.check125SavesRoundtripTileTicks(tmp).status()
                    == CrossCheckModel.Status.AGREE, "clean non-negative TileTicks diff should AGREE");
            String summary = CrossCheckFixtures.ROUND_TRIP_SUMMARY;
            for (String f : List.of("roundtrip-diff.txt", "roundtrip-diff-stop.txt"))
                Files.writeString(tmp.resolve("evidence/1.2.5/vanilla/saves/" + f), summary, StandardCharsets.UTF_8);
            require(CrossCheckTileTicks.check125SavesRoundtripTileTicks(tmp).status()
                    == CrossCheckModel.Status.HASH_ONLY_GAP, "summaries without the whole diffs are a gap");
            for (String f : List.of("roundtrip-diff.txt", "roundtrip-diff-stop.txt")) {
                Path p = tmp.resolve("local/evidence/1.2.5/vanilla/saves/" + f);
                Files.createDirectories(p.getParent());
                Files.writeString(p, CrossCheckFixtures.roundTripDiff(-3), StandardCharsets.UTF_8);
            }
            require(CrossCheckTileTicks.check125SavesRoundtripTileTicks(tmp).status()
                    == CrossCheckModel.Status.FINDING, "a negative t in the whole local diff is a finding");
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static void testTraceOverlayInjection(Path root) throws Exception {
        Path tmp = Files.createTempDirectory("worldline-xc-overlay-");
        try {
            Path lock = Files.createDirectories(tmp.resolve("lockstep"));
            Files.writeString(lock.resolve("block-physics.trace"),
                    "lockstep-trace 1\nb 0 90 0 60 9\nend 3\n", StandardCharsets.UTF_8);
            Files.writeString(lock.resolve("players-actions.trace"), "lockstep-trace 2\ni logout 0 1\n"
                    + "p 0 WirePlayer closed cdim=0 cwin=0 chp=20 - pk=1:deadbeefdeadbeef\nend 4\n",
                    StandardCharsets.UTF_8);
            List<CrossCheckModel.CheckResult> res = CrossCheckTraceOverlay.run(root, tmp);
            long findings = res.stream().filter(r -> r.status() == CrossCheckModel.Status.FINDING).count();
            require(findings == 2, "trace overlay failed to catch injected block domain + SL-05 findings");
        } finally {
            SafeTreeDelete.delete(tmp);
        }
    }

    private static byte[] concat(byte[][] chunk) {
        byte[] out = new byte[chunk[0].length + chunk[1].length];
        System.arraycopy(chunk[0], 0, out, 0, chunk[0].length);
        System.arraycopy(chunk[1], 0, out, chunk[0].length, chunk[1].length);
        return out;
    }

    private static void copyFile(Path srcRoot, Path dstRoot, String rel) throws Exception {
        Path target = dstRoot.resolve(rel);
        Files.createDirectories(target.getParent());
        Files.copy(srcRoot.resolve(rel), target);
    }

    private static void copyDirFiles(Path srcRoot, Path dstRoot, String relDir, String suffix) throws Exception {
        Path src = srcRoot.resolve(relDir);
        Path dst = dstRoot.resolve(relDir);
        Files.createDirectories(dst);
        for (String name : CrossCheckModel.listSortedNames(src, suffix)) {
            Files.copy(src.resolve(name), dst.resolve(name));
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("CrossCheckTest failed: " + message);
        }
    }
}
