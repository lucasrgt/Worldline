package worldline.probe.pd.build;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import worldline.probe.pd.build.ProbeJarBuilder.BuiltProbe;
import worldline.probe.pd.build.ProbeJarBuilder.ProbeSpec;

/** Executes deterministic builds for the first-party Pack Doctor probe mod family. */
public final class BuildPackDoctorRunner {
    private BuildPackDoctorRunner() {
    }

    public static void main(String[] args) throws Exception {
        String loaderFilter = "all";
        String idFilter = null;
        Path outDir = null;
        boolean install = false;
        boolean writeDescriptors = false;
        boolean verifyReproducible = false;

        for (int i = 0; i < args.length; i++) {
            if ("--loader".equals(args[i]) && i + 1 < args.length) {
                loaderFilter = args[++i];
            } else if ("--id".equals(args[i]) && i + 1 < args.length) {
                idFilter = args[++i];
            } else if ("--out".equals(args[i]) && i + 1 < args.length) {
                outDir = Paths.get(args[++i]).toAbsolutePath().normalize();
            } else if ("--install".equals(args[i])) {
                install = true;
            } else if ("--write-descriptors".equals(args[i])) {
                writeDescriptors = true;
            } else if ("--verify-reproducible".equals(args[i])) {
                verifyReproducible = true;
            } else {
                System.err.println("usage: java loaders/probes/packdoctor/BuildPackDoctorProbes.java "
                        + "[--loader all|modloader|ml-jarmod|modloadermp|stationapi|forge125] "
                        + "[--id PROBE_ID] [--out DIR] [--install] [--write-descriptors] "
                        + "[--verify-reproducible]");
                System.exit(2);
            }
        }

        Path root = Paths.get("").toAbsolutePath().normalize();
        if (outDir == null) {
            outDir = root.resolve(".worldline/probes/packdoctor/out");
        }

        ProbeJarBuilder builder = new ProbeJarBuilder(root);
        List<ProbeSpec> allSpecs = collectSpecs(loaderFilter, idFilter);
        ProbeJarBuilder.require(!allSpecs.isEmpty(),
                "no probe specs matched --loader=" + loaderFilter + " --id=" + idFilter);

        Path staging = root.resolve(".worldline/probes/packdoctor/staging");
        Map<String, List<Path>> classpaths = new LinkedHashMap<>();
        Map<String, Path> officialOverrideJars = new LinkedHashMap<>();
        prepareEnvironments(builder, allSpecs, staging, classpaths, officialOverrideJars);

        int builtCount = 0;
        for (ProbeSpec spec : allSpecs) {
            String cpKey = spec.family() + ":" + spec.side();
            List<Path> cp = classpaths.get(cpKey);
            Path overrideJar = officialOverrideJars.get(cpKey);
            BuiltProbe first = builder.buildSpec(spec, cp, overrideJar, outDir);
            System.out.println("BUILT id=" + first.id() + " family=" + spec.family()
                    + " loader=" + spec.loader() + " side=" + spec.side()
                    + " bytes=" + first.bytes() + " sha256=" + first.sha256());

            if (verifyReproducible) {
                Path checkDir = staging.resolve("repro-check");
                BuiltProbe second = builder.buildSpec(spec, cp, overrideJar, checkDir);
                boolean identical = first.sha256().equals(second.sha256())
                        && first.bytes() == second.bytes()
                        && Arrays.equals(
                                Files.readAllBytes(first.jarPath()),
                                Files.readAllBytes(second.jarPath()));
                Files.deleteIfExists(second.jarPath());
                ProbeJarBuilder.require(identical,
                        "non-reproducible build for " + spec.id()
                                + ": " + first.sha256() + " != " + second.sha256());
                System.out.println("REPRODUCIBLE_OK id=" + first.id()
                        + " bytes=" + second.bytes() + " sha256=" + second.sha256());
            }

            if (install) {
                builder.installToLocalBucket(first);
            }
            if (writeDescriptors) {
                builder.writeDescriptor(spec, first);
            }
            builtCount++;
        }
        System.out.println("PACKDOCTOR_PROBES=OK count=" + builtCount + " out=" + outDir);
    }

    private static List<ProbeSpec> collectSpecs(String loaderFilter, String idFilter) {
        List<ProbeSpec> candidates = new ArrayList<>();
        candidates.addAll(ModLoaderPdSources.specs());
        candidates.addAll(ModLoaderPdLabSources.specs());
        candidates.addAll(StationApiPdSources.specs());
        candidates.addAll(Forge125PdSources.specs());

        List<ProbeSpec> filtered = new ArrayList<>();
        for (ProbeSpec spec : candidates) {
            boolean matchesLoader = "all".equals(loaderFilter) || spec.family().equals(loaderFilter);
            boolean matchesId = idFilter == null || spec.id().equals(idFilter);
            if (matchesLoader && matchesId) {
                filtered.add(spec);
            }
        }
        return filtered;
    }

    private static void prepareEnvironments(
            ProbeJarBuilder builder,
            List<ProbeSpec> specs,
            Path staging,
            Map<String, List<Path>> classpaths,
            Map<String, Path> officialOverrideJars) throws Exception {
        boolean needMlServer = specs.stream().anyMatch(
                s -> ("modloader".equals(s.family()) || "ml-jarmod".equals(s.family()))
                        && "server".equals(s.side()));
        boolean needMlClient = specs.stream().anyMatch(
                s -> ("modloader".equals(s.family()) || "ml-jarmod".equals(s.family()))
                        && "client".equals(s.side()));
        boolean needMlmpServer = specs.stream().anyMatch(
                s -> "modloadermp".equals(s.family()) && "server".equals(s.side()));
        boolean needMlmpClient = specs.stream().anyMatch(
                s -> "modloadermp".equals(s.family()) && "client".equals(s.side()));
        boolean needStapi = specs.stream().anyMatch(s -> "stationapi".equals(s.family()));
        boolean needF125Server = specs.stream().anyMatch(
                s -> "forge125".equals(s.family()) && "server".equals(s.side()));
        boolean needF125Client = specs.stream().anyMatch(
                s -> "forge125".equals(s.family()) && "client".equals(s.side()));

        if (needMlServer || needMlmpServer) {
            Path b173Server = builder.requireOfficialJar(
                    "local/artifacts/minecraft-b1.7.3-server.jar", ProbeJarBuilder.B173_SERVER_SHA);
            Path mlmpServer = builder.requireModArchive(ProbeJarBuilder.MLMP_SERVER_SHA);
            List<Path> cp = List.of(mlmpServer, b173Server);
            classpaths.put("modloader:server", cp);
            classpaths.put("ml-jarmod:server", cp);
            classpaths.put("modloadermp:server", cp);
            officialOverrideJars.put("modloader:server", b173Server);
            officialOverrideJars.put("ml-jarmod:server", b173Server);
            officialOverrideJars.put("modloadermp:server", b173Server);
        }
        if (needMlClient || needMlmpClient) {
            Path b173Client = builder.requireOfficialJar(
                    "local/artifacts/minecraft-b1.7.3-client.jar", ProbeJarBuilder.B173_CLIENT_SHA);
            Path mlClient = builder.requireModArchive(ProbeJarBuilder.MODLOADER_B173_SHA);
            Path mlmpClient = builder.requireModArchive(ProbeJarBuilder.MLMP_CLIENT_SHA);
            classpaths.put("modloader:client", List.of(mlClient, b173Client));
            classpaths.put("ml-jarmod:client", List.of(mlClient, b173Client));
            classpaths.put("modloadermp:client", List.of(mlmpClient, mlClient, b173Client));
            officialOverrideJars.put("modloader:client", b173Client);
            officialOverrideJars.put("ml-jarmod:client", b173Client);
            officialOverrideJars.put("modloadermp:client", b173Client);
        }
        if (needStapi) {
            List<Path> stapiCp = StationApiPdSources.prepareClasspath(builder, staging);
            for (String side : List.of("universal", "server", "client")) {
                classpaths.put("stationapi:" + side, stapiCp);
            }
        }
        if (needF125Server) {
            Path m125Server = builder.requireOfficialJar(
                    "local/artifacts/minecraft-1.2.5-server.jar", ProbeJarBuilder.M125_SERVER_SHA);
            Path forgeServer = builder.requireModArchive(ProbeJarBuilder.FORGE_125_SERVER_SHA);
            classpaths.put("forge125:server", List.of(forgeServer, m125Server));
            officialOverrideJars.put("forge125:server", m125Server);
        }
        if (needF125Client) {
            Path m125Client = builder.requireOfficialJar(
                    "local/artifacts/minecraft-1.2.5-client.jar", ProbeJarBuilder.M125_CLIENT_SHA);
            classpaths.put("forge125:client", List.of(m125Client));
            officialOverrideJars.put("forge125:client", m125Client);
        }
    }
}
