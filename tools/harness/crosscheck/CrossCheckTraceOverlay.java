import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Optional local trace-body cross-checks when {@code --traces-dir DIR} is passed. Never starts any
 * game process; reads locally generated trace bodies if present and verifies block-state domains,
 * post-logout packet sinks (SL-05), tile-entity schema coverage, and terrain/lockstep overlap.
 */
final class CrossCheckTraceOverlay {
    private CrossCheckTraceOverlay() {
    }

    static List<CrossCheckModel.CheckResult> run(Path root, Path tracesDir) throws IOException {
        List<CrossCheckModel.CheckResult> results = new ArrayList<>();
        if (!Files.isDirectory(tracesDir)) {
            throw new IllegalStateException("--traces-dir is not a directory: " + tracesDir);
        }
        checkLocalLockstepBlockDomains(tracesDir, results);
        checkLocalLockstepPostLogoutPackets(tracesDir, results);
        checkLocalLockstepTileEntitiesVsSaves(root, tracesDir, results);
        checkLocalTerrainVsLockstepSpawn(tracesDir, results);
        return results;
    }

    private static void checkLocalLockstepBlockDomains(Path tracesDir,
            List<CrossCheckModel.CheckResult> results) throws IOException {
        Path lockDir = tracesDir.resolve("lockstep");
        if (!Files.isDirectory(lockDir)) {
            return;
        }
        List<String> issues = new ArrayList<>();
        int checkedFiles = 0;
        for (String name : List.of("block-physics.trace", "mp-redstone-pistons.trace")) {
            Path file = lockDir.resolve(name);
            if (!Files.isRegularFile(file)) {
                continue;
            }
            checkedFiles++;
            for (String line : CrossCheckModel.readLines(file)) {
                if (!line.startsWith("b ")) {
                    continue;
                }
                String[] p = line.split(" ");
                if (p.length < 6) {
                    continue;
                }
                int id = Integer.parseInt(p[4]);
                int meta = Integer.parseInt(p[5]);
                if (id == 60 && (meta < 0 || meta > 7)) {
                    issues.add(name + " farmland meta out of 0..7: " + line);
                } else if (id == 51 && (meta < 0 || meta > 15)) {
                    issues.add(name + " fire meta out of 0..15: " + line);
                } else if ((id == 75 || id == 76) && (meta < 1 || meta > 5)) {
                    issues.add(name + " redstone torch meta out of 1..5: " + line);
                } else if (id == 26 && !((meta >= 0 && meta <= 3) || (meta >= 8 && meta <= 15))) {
                    issues.add(name + " bed meta out of foot 0..3 / head 8..15: " + line);
                }
            }
        }
        if (checkedFiles > 0) {
            results.add(new CrossCheckModel.CheckResult("overlay.blocks.lockstep-domains", "block-states",
                    "local lockstep traces vs protocol/suite.tsv block domains",
                    lockDir + "/{block-physics,mp-redstone-pistons}.trace",
                    issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                    issues.isEmpty() ? checkedFiles + " local lockstep traces satisfy protocol block-state domains"
                            : String.join("; ", issues)));
        }
    }

    private static void checkLocalLockstepPostLogoutPackets(Path tracesDir,
            List<CrossCheckModel.CheckResult> results) throws IOException {
        Path lockDir = tracesDir.resolve("lockstep");
        if (!Files.isDirectory(lockDir)) {
            return;
        }
        List<String> hits = new ArrayList<>();
        int scanned = 0;
        for (String name : CrossCheckModel.listSortedNames(lockDir, ".trace")) {
            scanned++;
            Set<String> loggedOut = new LinkedHashSet<>();
            for (String line : CrossCheckModel.readLines(lockDir.resolve(name))) {
                if (line.startsWith("i logout ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 3) {
                        loggedOut.add(p[2]);
                    }
                } else if (line.startsWith("p ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 3 && loggedOut.contains(p[1]) && line.contains("pk=")
                            && !line.contains("pk=0:")) {
                        hits.add(name + " slot=" + p[1] + " hashed packets after logout");
                    }
                }
            }
        }
        if (scanned > 0) {
            results.add(new CrossCheckModel.CheckResult("overlay.packets.sl05-post-logout-pk", "packets",
                    "local lockstep traces (SL-05 packet sink check)",
                    lockDir + "/*.trace",
                    hits.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                    hits.isEmpty() ? scanned + " local lockstep traces have zero packets hashed after logout"
                            : "SL-05: " + String.join("; ", hits)));
        }
    }

    private static void checkLocalLockstepTileEntitiesVsSaves(Path root, Path tracesDir,
            List<CrossCheckModel.CheckResult> results) throws IOException {
        Path lockDir = tracesDir.resolve("lockstep");
        if (!Files.isDirectory(lockDir)) {
            return;
        }
        Set<String> knownTiles = new LinkedHashSet<>();
        for (Path dir : List.of(root.resolve("evidence/b1.7.3/vanilla/saves/schemas"),
                root.resolve("evidence/1.2.5/vanilla/saves/schemas"))) {
            for (String f : CrossCheckModel.listSortedNames(dir, ".schema")) {
                if (f.startsWith("tile-")) {
                    knownTiles.add(f.substring("tile-".length(), f.length() - ".schema".length()));
                }
            }
        }
        List<String> missing = new ArrayList<>();
        int teCount = 0;
        for (String name : CrossCheckModel.listSortedNames(lockDir, ".trace")) {
            for (String line : CrossCheckModel.readLines(lockDir.resolve(name))) {
                if (line.startsWith("te ")) {
                    String[] p = line.split(" ");
                    if (p.length >= 5) {
                        teCount++;
                        String tileId = p[4];
                        if (!tileId.contains(":") && !knownTiles.contains(tileId)) {
                            missing.add(name + " te=" + tileId);
                        }
                    }
                }
            }
        }
        if (teCount > 0) {
            results.add(new CrossCheckModel.CheckResult("overlay.nbt.lockstep-te-vs-saves-schemas", "nbt",
                    "local lockstep te lines vs saves tile-*.schema",
                    lockDir + "/*.trace; saves/schemas/tile-*.schema",
                    missing.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                    missing.isEmpty() ? teCount + " local lockstep te lines match saves tile schemas"
                            : "unschematized tile entity: " + String.join(", ", missing)));
        }
    }

    private static void checkLocalTerrainVsLockstepSpawn(Path tracesDir,
            List<CrossCheckModel.CheckResult> results) throws IOException {
        Path terrainFile = tracesDir.resolve("terrain/real-start-m111.trace");
        Path lockFile = tracesDir.resolve("lockstep/m1-world.trace");
        if (!Files.isRegularFile(terrainFile) || !Files.isRegularFile(lockFile)) {
            return;
        }
        String tSeed = null;
        String tAux = null;
        String tSpawn = null;
        for (String line : CrossCheckModel.readLines(terrainFile)) {
            if (line.startsWith("seed ")) {
                tSeed = line;
            } else if (line.startsWith("aux_seeds ")) {
                tAux = line.substring("aux_seeds ".length());
            } else if (line.startsWith("spawn ")) {
                tSpawn = line;
            }
        }
        String lSeeds = null;
        String lSpawn = null;
        for (String line : CrossCheckModel.readLines(lockFile)) {
            if (line.startsWith("seeds ")) {
                lSeeds = line;
            } else if (line.startsWith("spawn ")) {
                lSpawn = line;
            }
        }
        boolean sameAux = tAux != null && lSeeds != null && lSeeds.contains(tAux);
        List<String> issues = new ArrayList<>();
        if (sameAux && (tSpawn == null || !tSpawn.equals(lSpawn))) {
            issues.add("matching seeds/aux_seeds disagree on spawn: terrain=" + tSpawn + " lockstep=" + lSpawn);
        }
        results.add(new CrossCheckModel.CheckResult("overlay.spawn.terrain-vs-lockstep-local", "spawn-chunks",
                "local terrain real-start vs local lockstep m1-world",
                terrainFile + "; " + lockFile,
                issues.isEmpty() ? CrossCheckModel.Status.AGREE : CrossCheckModel.Status.FINDING,
                issues.isEmpty() ? (sameAux ? "spawn agrees: " + tSpawn
                        : "seed=" + tSeed + " aux_seeds differ (terrain=" + tAux + "), spawns terrain="
                                + tSpawn + " lockstep=" + lSpawn)
                        : String.join("; ", issues)));
    }
}
