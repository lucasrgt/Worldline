package worldline.probe.pd.build;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Single-file launcher for building all first-party Pack Doctor probe mods cleanly via
 * {@code java loaders/probes/packdoctor/BuildPackDoctorProbes.java ...}.
 */
public final class BuildPackDoctorProbes {
    private static final String ASM_SHA =
            "ed825d10ab1399c8c0cb669e688cf0c8c82629b4c8399b58352b68e92ca10fcb";

    private BuildPackDoctorProbes() {
    }

    public static void main(String[] args) throws Exception {
        Path root = Paths.get("").toAbsolutePath().normalize();
        Path asmBucket = root.resolve("local/mods").resolve(ASM_SHA);
        Path asmJar;
        try (Stream<Path> stream = Files.list(asmBucket)) {
            asmJar = stream.filter(p -> p.toString().endsWith(".jar")).findFirst()
                    .orElseThrow(() -> new IllegalStateException("missing asm jar in " + asmBucket));
        }

        Path classesDir = root.resolve(".worldline/probes/packdoctor/builder-classes");
        Files.createDirectories(classesDir);
        Path srcDir = root.resolve("loaders/probes/packdoctor");

        List<String> javacCmd = new ArrayList<>();
        javacCmd.add(Paths.get(System.getProperty("java.home"), "bin", "javac").toString());
        javacCmd.add("-J-Xmx1g");
        javacCmd.add("-encoding");
        javacCmd.add("UTF-8");
        javacCmd.add("--release");
        javacCmd.add("21");
        javacCmd.add("-proc:none");
        javacCmd.add("-Xlint:all,-options");
        javacCmd.add("-Werror");
        javacCmd.add("-cp");
        javacCmd.add(asmJar.toString());
        javacCmd.add("-d");
        javacCmd.add(classesDir.toString());
        javacCmd.add(root.resolve("oracles/harness/HexDigest.java").toString());
        for (String file : List.of(
                "ProbeJarBuilder.java",
                "ModLoaderPdSources.java",
                "ModLoaderPdLabSources.java",
                "StationApiPdSources.java",
                "Forge125PdSources.java",
                "BuildPackDoctorRunner.java")) {
            javacCmd.add(srcDir.resolve(file).toString());
        }

        ProcessBuilder compile = new ProcessBuilder(javacCmd).directory(root.toFile()).inheritIO();
        int compileRc = compile.start().waitFor();
        if (compileRc != 0) {
            System.exit(compileRc);
        }

        List<String> runCmd = new ArrayList<>();
        runCmd.add(Paths.get(System.getProperty("java.home"), "bin", "java").toString());
        runCmd.add("-Xmx1g");
        runCmd.add("-cp");
        runCmd.add(classesDir + File.pathSeparator + asmJar);
        runCmd.add("worldline.probe.pd.build.BuildPackDoctorRunner");
        runCmd.addAll(Arrays.asList(args));

        ProcessBuilder run = new ProcessBuilder(runCmd).directory(root.toFile()).inheritIO();
        run.environment().remove("DISPLAY");
        run.environment().remove("WAYLAND_DISPLAY");
        run.environment().remove("XAUTHORITY");
        int rc = run.start().waitFor();
        if (rc != 0) {
            System.exit(rc);
        }
    }
}
