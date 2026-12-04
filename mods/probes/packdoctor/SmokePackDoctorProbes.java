package worldline.probe.pd.build;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Verifies Pack Doctor probe artifacts offline (classfile majors, descriptor hashes, base overrides,
 * and Mixin targets) and optionally executes real headless server/JRE-8 failure and boot checks
 * under {@code --mode runtime}.
 */
public final class SmokePackDoctorProbes {
    private static final String B173_SERVER_SHA =
            "033a127e4a25a60b038f15369c89305a3d53752242a1cff11ae964954e79ba4d";
    private static final String M125_SERVER_SHA =
            "19285d7d16aee740f5a0584f0d80a4940f273a97f5a3eaf251fc1c6c3f2982d1";
    private static final String MLMP_SERVER_SHA =
            "238f220f994819d8ea6a6a9bc2f5dae2edf43169c9038aa59b728dade8b966e8";
    private static final String FORGE_125_SERVER_SHA =
            "1642ef6da593daf4da6a9b4f7e63e075f8c07c1bcc9146b4da886b733a975558";
    private static final String STATIONAPI_SHA =
            "2f398b25df588026bc9a53d3fcca7e55a449e5aeda670023f3ccd6acab2a1978";
    private static final String FABRIC_LOADER_SHA =
            "73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958";

    private static final List<String> KNOT_LIBS = List.of(
            "73eed8c34bbad0320a2a3cba5346351e822f74f82b3f3c060574068474132958",
            "c042865157f4c6adb957b7b191b757419542d8cabbf5b1971125cc19d4566d15",
            "ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb",
            "dede75a21306b65974ecd8f87114ff6970f09fb794157a4ca09ab25c888c2bfc",
            "6d0abefb7cbf972ea16edb37ec14835372505063a45f976ab7ea889ed9497895",
            "3dfb0d5b6a106cd40b5b250e39935fbf2f927f4477546a5369a3ac609cf0506b",
            "1bb99d091fba2597dc6d51193e9bbcf0d8447e7ed96bd8f0198b18152f09655c",
            "9e90efec71d2bad5b96c9089f019d14a8603227d3c5f408d12f53fae89d99d41",
            "09351b5a03828f369cdcff76f4ed39e6a6fc20f24f046935d0b28ef5152f8ce4",
            "5adb34ff4197cd16a8d24f63035856a933cb59562a6888dde86e9450fcfef646",
            "1696ef4dd26a6c2b8a11646882e5210ccb9887600f317b153f9963b629f23c06",
            "0818930dc8d7debb403204611691da58e49d42c50b6ffcfdce02dadb7c3c2b6c",
            "452b2d9787b7d366fa8cf5ed9a1c40404542d05effa7a598da03bbbbb76d9f31",
            "8a8f81cf9b359e3f6dfa691a1e776985c061ef2f223c9b2c80753e1b458e8064",
            "4241c14a7727c34feea6507ec801318a3d4a90f070e4525681079fb94ee4c593",
            "d919d904486c037f8d193412da0c92e22a9fa24230b9d67a57855c5c31c7e94e",
            "961b2f6d87dbacc5d54abf45ab7a6e2495f89b75598962d8c723cea9bc210908");

    private final Path root;
    private final Path jre8;

    private SmokePackDoctorProbes(Path root) {
        this.root = root;
        this.jre8 = root.resolve("local/toolchains/jre8/bin/java");
    }

    public static void main(String[] args) throws Exception {
        String mode = "offline";
        for (int i = 0; i < args.length; i++) {
            if ("--mode".equals(args[i]) && i + 1 < args.length) {
                mode = args[++i];
            } else {
                System.err.println("usage: java mods/probes/packdoctor/SmokePackDoctorProbes.java "
                        + "[--mode offline|runtime]");
                System.exit(2);
            }
        }
        SmokePackDoctorProbes smoke = new SmokePackDoctorProbes(Paths.get("").toAbsolutePath().normalize());
        smoke.verifyOffline();
        if ("runtime".equals(mode)) {
            smoke.verifyRuntime();
        } else if (!"offline".equals(mode)) {
            throw new IllegalArgumentException("unsupported --mode: " + mode);
        }
        System.out.println("PACKDOCTOR_SMOKE=PASS mode=" + mode);
    }

    private void verifyOffline() throws Exception {
        List<Path> descs;
        try (Stream<Path> s = Files.list(root.resolve("artifacts/mods"))) {
            descs = s.filter(p -> p.getFileName().toString().startsWith("worldline-probe-pd-")
                    && p.toString().endsWith(".properties")).sorted().toList();
        }
        require(descs.size() == 107, "expected 107 Pack Doctor descriptors, found " + descs.size());
        for (Path d : descs) {
            Properties props = new Properties();
            try (var r = Files.newBufferedReader(d, StandardCharsets.UTF_8)) {
                props.load(r);
            }
            String id = props.getProperty("id");
            String sha = props.getProperty("expected.sha256");
            Path jar = singleArchive(sha);
            int maxMajor = maxClassMajor(jar);
            if (id.contains("-java17") || "stationapi".equals(props.getProperty("loader"))) {
                require(maxMajor == 61, id + " expected classfile major 61, got " + maxMajor);
            } else {
                require(maxMajor <= 52, id + " expected classfile major <= 52, got " + maxMajor);
            }
        }
        verifyOverrideDiffers("worldline-probe-pd-ml-jarmod-base-a-server",
                "worldline-probe-pd-ml-jarmod-base-b-server", "cx.class");
        verifyOverrideDiffers("worldline-probe-pd-ml-jarmod-base-a-client",
                "worldline-probe-pd-ml-jarmod-base-b-client", "eo.class");
        verifyOverrideDiffers("worldline-probe-pd-mlmp-jarmod-base-a-server",
                "worldline-probe-pd-mlmp-jarmod-base-b-server", "dd.class");
        verifyOverrideDiffers("worldline-probe-pd-forge125-jarmod-base-a-server",
                "worldline-probe-pd-forge125-jarmod-base-b-server", "fn.class");
        System.out.println("OFFLINE_SMOKE=OK descriptors=" + descs.size());
    }

    private void verifyRuntime() throws Exception {
        require(Files.isExecutable(jre8), "missing Java 8 runtime: " + jre8);

        // 1. UnsupportedClassVersionError on Java 8 across all 4 loaders
        for (String id : List.of(
                "worldline-probe-pd-ml-java17-server",
                "worldline-probe-pd-ml-jarmod-java17-server",
                "worldline-probe-pd-mlmp-java17-server",
                "worldline-probe-pd-stationapi-java17",
                "worldline-probe-pd-forge125-java17-server")) {
            assertJava8Unsupported(id);
        }

        // 2. ModLoader / ModLoaderMP runtime checks on b1.7.3 server
        assertB173Crash("ml-collision",
                List.of("worldline-probe-pd-ml-collision-a-server",
                        "worldline-probe-pd-ml-collision-b-server"),
                List.of(), "Slot 211 is already occupied");
        assertB173Crash("ml-jarmod-collision",
                List.of(),
                List.of("worldline-probe-pd-ml-jarmod-collision-a-server",
                        "worldline-probe-pd-ml-jarmod-collision-b-server"),
                "Slot 211 is already occupied");
        assertB173Crash("mlmp-collision",
                List.of("worldline-probe-pd-mlmp-collision-a-server",
                        "worldline-probe-pd-mlmp-collision-b-server"),
                List.of(), "Slot 211 is already occupied");
        assertB173Crash("ml-missing-dep",
                List.of("worldline-probe-pd-ml-missing-dep-server"), List.of(), "Missing required dependency");
        assertB173Crash("mlmp-missing-dep",
                List.of("worldline-probe-pd-mlmp-missing-dep-server"), List.of(), "Missing required dependency");
        assertB173Crash("mlmp-order-wrong",
                List.of("worldline-probe-pd-mlmp-order-dep-server"),
                List.of("worldline-probe-pd-mlmp-order-core-server"),
                List.of("NullPointerException", "NoClassDefFoundError"));
        assertB173Boot("mlmp-valid-pack",
                List.of("worldline-probe-pd-mlmp-order-core-server",
                        "worldline-probe-pd-mlmp-bad-tile-server",
                        "worldline-probe-pd-mlmp-slow-tick-server",
                        "worldline-probe-pd-mlmp-worldgen-server",
                        "worldline-probe-pd-mlmp-recipe-a-server",
                        "worldline-probe-pd-mlmp-recipe-b-server",
                        "worldline-probe-pd-mlmp-mismatch-server",
                        "worldline-probe-pd-mlmp-shift-v1-server"),
                List.of("worldline-probe-pd-mlmp-order-dep-server"));

        // 3. StationAPI runtime checks via Fabric Knot
        assertStationApiCrash("stapi-collision",
                List.of("worldline-probe-pd-stationapi-collision-a",
                        "worldline-probe-pd-stationapi-collision-b"),
                "shared_block");
        assertStationApiMixinOverwriteShadow();
        assertStationApiCrash("stapi-missing-dep",
                List.of("worldline-probe-pd-stationapi-missing-dep"),
                "worldline-pd-stapi-missing-core");
        assertStationApiBoot("stapi-valid-pack",
                List.of("worldline-probe-pd-stationapi-order-core",
                        "worldline-probe-pd-stationapi-order-dep",
                        "worldline-probe-pd-stationapi-bad-tile",
                        "worldline-probe-pd-stationapi-slow-tick",
                        "worldline-probe-pd-stationapi-worldgen",
                        "worldline-probe-pd-stationapi-recipe-a",
                        "worldline-probe-pd-stationapi-recipe-b",
                        "worldline-probe-pd-stationapi-mismatch-server",
                        "worldline-probe-pd-stationapi-shift-v1"));

        // 4. Forge 1.2.5 runtime checks
        assertForge125Crash("f125-collision",
                List.of("worldline-probe-pd-forge125-collision-a-server",
                        "worldline-probe-pd-forge125-collision-b-server"),
                "Slot 211 is already occupied");
        assertForge125Crash("f125-missing-dep",
                List.of("worldline-probe-pd-forge125-missing-dep-server"),
                "WorldlinePdF125MissingCore");
        assertForge125Crash("f125-order-wrong",
                List.of("worldline-probe-pd-forge125-order-dep-server",
                        "worldline-probe-pd-forge125-order-core-server"),
                "NullPointerException");
        assertForge125Boot("f125-valid-pack",
                List.of("worldline-probe-pd-forge125-dupclass-a-server",
                        "worldline-probe-pd-forge125-dupclass-b-server",
                        "worldline-probe-pd-forge125-bad-tile-server",
                        "worldline-probe-pd-forge125-slow-tick-server",
                        "worldline-probe-pd-forge125-worldgen-server",
                        "worldline-probe-pd-forge125-recipe-a-server",
                        "worldline-probe-pd-forge125-recipe-b-server",
                        "worldline-probe-pd-forge125-mismatch-server",
                        "worldline-probe-pd-forge125-shift-v1-server"));
    }

    private void assertJava8Unsupported(String id) throws Exception {
        Path jar = probeArchive(id);
        String entryClass = findProbeMainClass(jar);
        String out = runProcessFail(List.of(jre8.toString(), "-cp", jar.toString(), entryClass),
                root, "UnsupportedClassVersionError");
        require(out.contains("UnsupportedClassVersionError"),
                id + " did not throw UnsupportedClassVersionError on Java 8:\n" + out);
        System.out.println("JAVA8_FAIL_OK id=" + id + " class=" + entryClass);
    }

    private void assertB173Crash(
            String label, List<String> modIds, List<String> overlayIds, String needle) throws Exception {
        assertB173Crash(label, modIds, overlayIds, List.of(needle));
    }

    private void assertB173Crash(
            String label, List<String> modIds, List<String> overlayIds, List<String> needles) throws Exception {
        String out = launchB173Server(label, modIds, overlayIds, false, needles.get(0));
        boolean matched = needles.stream().anyMatch(out::contains);
        require(matched, label + " missing any expected error " + needles + ":\n" + out);
        System.out.println("RUNTIME_CRASH_OK label=" + label + " needles=" + needles);
    }

    private void assertB173Boot(
            String label, List<String> modIds, List<String> overlayIds) throws Exception {
        String out = launchB173Server(label, modIds, overlayIds, true, null);
        require(out.contains("Done ("), label + " failed to reach Done:\n" + out);
        System.out.println("RUNTIME_BOOT_OK label=" + label);
    }

    private String launchB173Server(
            String label, List<String> modIds, List<String> overlayIds,
            boolean expectBoot, String stopNeedle) throws Exception {
        Path dir = root.resolve(".worldline/probes/packdoctor/smoke-" + label);
        deleteTree(dir);
        Files.createDirectories(dir.resolve("mods"));
        List<Path> overlays = new ArrayList<>();
        for (String id : overlayIds) {
            overlays.add(probeArchive(id));
        }
        overlays.add(singleArchive(MLMP_SERVER_SHA));
        overlays.add(root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"));
        Path patched = dir.resolve("server.jar");
        mergeZips(patched, overlays);
        for (int i = 0; i < modIds.size(); i++) {
            Path src = probeArchive(modIds.get(i));
            Files.copy(src, dir.resolve("mods").resolve(String.format("%02d-%s.jar", i, modIds.get(i))),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        writeServerProps(dir);
        return runServerProcess(
                List.of(jre8.toString(), "-Xmx512m", "-cp", patched.toString(),
                        "net.minecraft.server.MinecraftServer", "nogui"),
                dir, expectBoot, stopNeedle, 60);
    }

    private void assertForge125Crash(String label, List<String> modIds, String needle) throws Exception {
        String out = launchForge125Server(label, modIds, false, needle);
        require(out.contains(needle), label + " missing expected error '" + needle + "':\n" + out);
        System.out.println("RUNTIME_CRASH_OK label=" + label + " needle=" + needle);
    }

    private void assertForge125Boot(String label, List<String> modIds) throws Exception {
        String out = launchForge125Server(label, modIds, true, null);
        require(out.contains("Done ("), label + " failed to reach Done:\n" + out);
        System.out.println("RUNTIME_BOOT_OK label=" + label);
    }

    private String launchForge125Server(
            String label, List<String> modIds, boolean expectBoot, String stopNeedle) throws Exception {
        Path dir = root.resolve(".worldline/probes/packdoctor/smoke-" + label);
        deleteTree(dir);
        Files.createDirectories(dir.resolve("mods"));
        Path patched = dir.resolve("server.jar");
        mergeZips(patched, List.of(
                singleArchive(FORGE_125_SERVER_SHA),
                root.resolve("local/artifacts/minecraft-1.2.5-server.jar")));
        for (int i = 0; i < modIds.size(); i++) {
            Path src = probeArchive(modIds.get(i));
            Files.copy(src, dir.resolve("mods").resolve(String.format("%02d-%s.jar", i, modIds.get(i))),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        writeServerProps(dir);
        return runServerProcess(
                List.of(jre8.toString(), "-Xmx512m", "-cp", patched.toString(),
                        "net.minecraft.server.MinecraftServer", "nogui"),
                dir, expectBoot, stopNeedle, 60);
    }

    private void assertStationApiCrash(String label, List<String> modIds, String needle) throws Exception {
        String out = launchStationApiServer(label, modIds, false, needle, List.of());
        require(out.contains(needle), label + " missing expected error '" + needle + "':\n" + out);
        System.out.println("RUNTIME_CRASH_OK label=" + label + " needle=" + needle);
    }

    private void assertStationApiBoot(String label, List<String> modIds) throws Exception {
        String out = launchStationApiServer(label, modIds, true, null, List.of());
        require(out.contains("Done ("), label + " failed to reach Done:\n" + out);
        System.out.println("RUNTIME_BOOT_OK label=" + label);
    }

    private void assertStationApiMixinOverwriteShadow() throws Exception {
        String label = "stapi-mixin-overwrite";
        String out = launchStationApiServer(label,
                List.of("worldline-probe-pd-stationapi-mixin-a",
                        "worldline-probe-pd-stationapi-mixin-b"),
                true, null, List.of("-Dmixin.debug.export=true"));
        require(out.contains("Done ("), label + " failed to boot:\n" + out);
        Path exported = root.resolve(".worldline/probes/packdoctor/smoke-" + label
                + "/.mixin.out/class/net/minecraft/class_21.class");
        require(Files.isRegularFile(exported), "missing exported Mixin class: " + exported);
        Process jp = new ProcessBuilder(
                Paths.get(System.getProperty("java.home"), "bin", "javap").toString(),
                "-v", exported.toString()).redirectErrorStream(true).start();
        String dump = new String(jp.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        jp.waitFor(30, TimeUnit.SECONDS);
        boolean mergedA = dump.contains("mixin=\"worldline.probe.pd.stationapi.StapiStoneOverwriteAMixin\"");
        boolean mergedB = dump.contains("mixin=\"worldline.probe.pd.stationapi.StapiStoneOverwriteBMixin\"");
        require(mergedA != mergedB && dump.contains("bipush        10"),
                label + " expected single surviving @Overwrite (A), mergedA=" + mergedA
                        + " mergedB=" + mergedB + "\n" + dump);
        System.out.println("RUNTIME_MIXIN_SHADOW_OK label=" + label
                + " mergedA=" + mergedA + " mergedB=" + mergedB);
    }

    private String launchStationApiServer(
            String label, List<String> modIds, boolean expectBoot,
            String stopNeedle, List<String> extraJvmArgs) throws Exception {
        Path dir = root.resolve(".worldline/probes/packdoctor/smoke-" + label);
        deleteTree(dir);
        Files.createDirectories(dir.resolve("mods"));
        Path stapiJar = singleArchive(STATIONAPI_SHA);
        Files.copy(stapiJar, dir.resolve("mods").resolve(stapiJar.getFileName()),
                StandardCopyOption.REPLACE_EXISTING);
        for (int i = 0; i < modIds.size(); i++) {
            Path src = probeArchive(modIds.get(i));
            Files.copy(src, dir.resolve("mods").resolve(String.format("%02d-%s.jar", i, modIds.get(i))),
                    StandardCopyOption.REPLACE_EXISTING);
        }
        writeServerProps(dir);
        List<Path> cp = new ArrayList<>();
        for (String sha : KNOT_LIBS) {
            cp.add(singleArchive(sha));
        }
        cp.add(root.resolve("local/artifacts/minecraft-b1.7.3-server.jar"));
        String cpStr = String.join(File.pathSeparator, cp.stream().map(Path::toString).toList());
        String java21 = Paths.get(System.getProperty("java.home"), "bin", "java").toString();
        List<String> cmd = new ArrayList<>(List.of(
                java21, "-Xmx1g", "-Djava.awt.headless=true", "-Dfabric.side=server",
                "--add-opens", "java.base/java.util=ALL-UNNAMED",
                "--add-opens", "java.base/java.lang=ALL-UNNAMED",
                "-Dfabric.gameJarPath=" + root.resolve("local/artifacts/minecraft-b1.7.3-server.jar")));
        cmd.addAll(extraJvmArgs);
        cmd.addAll(List.of("-cp", cpStr, "net.fabricmc.loader.impl.launch.knot.KnotServer", "nogui"));
        return runServerProcess(cmd, dir, expectBoot, stopNeedle, 120);
    }

    private String runProcessFail(List<String> cmd, Path cwd, String needle) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(cwd.toFile()).redirectErrorStream(true);
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        pb.environment().remove("XAUTHORITY");
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        require(p.waitFor(30, TimeUnit.SECONDS), "process timed out");
        require(p.exitValue() != 0, "expected non-zero exit for " + needle + ":\n" + out);
        return out;
    }

    private String runServerProcess(
            List<String> cmd, Path dir, boolean expectBoot, String stopNeedle, int timeoutSec) throws Exception {
        ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir.toFile()).redirectErrorStream(true);
        pb.environment().remove("DISPLAY");
        pb.environment().remove("WAYLAND_DISPLAY");
        pb.environment().remove("XAUTHORITY");
        Process p = pb.start();
        Thread watchdog = new Thread(() -> {
            try {
                if (!p.waitFor(timeoutSec, TimeUnit.SECONDS)) {
                    p.destroyForcibly();
                }
            } catch (InterruptedException ignored) {
                p.destroyForcibly();
            }
        });
        watchdog.setDaemon(true);
        watchdog.start();
        StringBuilder log = new StringBuilder();
        boolean stopped = false;
        int extraLinesAfterNeedle = -1;
        try (BufferedReader br = new BufferedReader(
                new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                log.append(line).append('\n');
                if (!stopped && line.contains("Done (")) {
                    stopped = true;
                    OutputStream os = p.getOutputStream();
                    os.write("stop\n".getBytes(StandardCharsets.UTF_8));
                    os.flush();
                } else if (!expectBoot && stopNeedle != null && extraLinesAfterNeedle < 0
                        && (line.contains(stopNeedle) || line.contains("Unexpected exception"))) {
                    extraLinesAfterNeedle = 25;
                } else if (extraLinesAfterNeedle > 0) {
                    extraLinesAfterNeedle--;
                    if (extraLinesAfterNeedle == 0) {
                        p.destroyForcibly();
                        break;
                    }
                }
            }
        }
        p.waitFor(30, TimeUnit.SECONDS);
        watchdog.interrupt();
        if (p.isAlive()) {
            p.destroyForcibly();
            p.waitFor(5, TimeUnit.SECONDS);
        }
        if (expectBoot) {
            int rc = p.exitValue();
            require(rc == 0, "expected clean exit, got " + rc + ":\n" + log);
        }
        return log.toString();
    }

    private void verifyOverrideDiffers(String idA, String idB, String entryName) throws Exception {
        byte[] a = readZipEntry(probeArchive(idA), entryName);
        byte[] b = readZipEntry(probeArchive(idB), entryName);
        require(!java.util.Arrays.equals(a, b),
                "expected distinct override bytes for " + entryName + " in " + idA + " vs " + idB);
    }

    private Path probeArchive(String id) throws Exception {
        Properties props = new Properties();
        Path desc = root.resolve("artifacts/mods").resolve(id + ".properties");
        require(Files.isRegularFile(desc), "missing descriptor: " + desc);
        try (var r = Files.newBufferedReader(desc, StandardCharsets.UTF_8)) {
            props.load(r);
        }
        return singleArchive(props.getProperty("expected.sha256"));
    }

    private Path singleArchive(String sha256) throws Exception {
        Path dir = root.resolve("local/mods").resolve(sha256);
        try (Stream<Path> s = Files.list(dir)) {
            return s.filter(Files::isRegularFile).sorted().findFirst()
                    .orElseThrow(() -> new IllegalStateException("missing archive in " + dir));
        }
    }

    private static int maxClassMajor(Path jar) throws Exception {
        int max = 0;
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry e : zip.stream().toList()) {
                if (!e.isDirectory() && e.getName().endsWith(".class")) {
                    byte[] raw = zip.getInputStream(e).readAllBytes();
                    if (raw.length >= 8) {
                        int major = ((raw[6] & 0xff) << 8) | (raw[7] & 0xff);
                        max = Math.max(max, major);
                    }
                }
            }
        }
        return max;
    }

    private static String findProbeMainClass(Path jar) throws Exception {
        try (ZipFile zip = new ZipFile(jar.toFile())) {
            for (ZipEntry e : zip.stream().sorted(Comparator.comparing(ZipEntry::getName)).toList()) {
                String n = e.getName();
                if (!e.isDirectory() && n.endsWith(".class") && !n.contains("$")) {
                    return n.substring(0, n.length() - 6).replace('/', '.');
                }
            }
        }
        throw new IllegalStateException("no classes in " + jar);
    }

    private static byte[] readZipEntry(Path archive, String name) throws Exception {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry entry = zip.getEntry(name);
            require(entry != null, "missing " + name + " in " + archive);
            return zip.getInputStream(entry).readAllBytes();
        }
    }

    private static void mergeZips(Path out, List<Path> zipsInPriorityOrder) throws Exception {
        Map<String, byte[]> entries = new TreeMap<>();
        for (int i = zipsInPriorityOrder.size() - 1; i >= 0; i--) {
            try (ZipInputStream zis = new ZipInputStream(Files.newInputStream(zipsInPriorityOrder.get(i)))) {
                for (ZipEntry e; (e = zis.getNextEntry()) != null;) {
                    if (!e.isDirectory() && !e.getName().startsWith("META-INF/")) {
                        entries.put(e.getName(), zis.readAllBytes());
                    }
                }
            }
        }
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(out))) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
    }

    private static void writeServerProps(Path dir) throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0)) {
            port = s.getLocalPort();
        }
        String props = "server-ip=127.0.0.1\nserver-port=" + port + "\nonline-mode=false\n"
                + "level-name=world\nlevel-seed=42\nallow-nether=false\nspawn-monsters=false\n"
                + "spawn-animals=false\npvp=false\nview-distance=3\n";
        Files.writeString(dir.resolve("server.properties"), props, StandardCharsets.ISO_8859_1);
    }

    private static void deleteTree(Path dir) throws Exception {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static void require(boolean cond, String msg) {
        if (!cond) {
            throw new IllegalStateException(msg);
        }
    }
}
