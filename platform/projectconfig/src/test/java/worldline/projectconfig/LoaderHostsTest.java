package worldline.projectconfig;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Archive types, the auto host, mixed types and the hosts that are not available yet. */
public final class LoaderHostsTest {
    private static final List<String> NONE = Collections.emptyList();
    private LoaderHostsTest() {}

    public static void main(String[] arguments) throws Exception {
        Path root = Files.createTempDirectory("loader-hosts-");
        try {
            Path modLoader = zip(root.resolve("ml.jar"), "mod_Chest.class", "");
            Path nestedMl = zip(root.resolve("nested.jar"), "net/minecraft/src/mod_Nested.class", "");
            Path station = zip(root.resolve("sa.jar"), "fabric.mod.json", "{\"depends\":{\"stationapi\":\"*\"}}");
            Path jarMod = zip(root.resolve("jm.jar"), "aaa.class", "");
            Path folder = Files.createDirectories(root.resolve("classes"));
            Files.write(folder.resolve("mod_Folder.class"), new byte[0]);
            require(LoaderHosts.detect(modLoader).equals("modloader"), "ModLoader archive");
            require(LoaderHosts.detect(nestedMl).equals("modloader"), "nested ModLoader archive");
            require(LoaderHosts.detect(station).equals("stationapi"), "StationAPI archive");
            require(LoaderHosts.detect(jarMod).equals("vanilla"), "jar-mod archive");
            require(LoaderHosts.detect(folder).equals("modloader"), "class folder");
            require(LoaderHosts.resolve("auto", NONE, Collections.<Path>emptyList()).equals("vanilla"), "no mods");
            require(LoaderHosts.resolve("auto", NONE, Arrays.asList(station)).equals("stationapi"), "auto host");
            require(LoaderHosts.resolve("modloader", NONE, Arrays.asList(modLoader)).equals("modloader"), "explicit");
            require(LoaderHosts.resolveMatrix("auto", Arrays.asList("vanilla", "modloader"),
                    Collections.<Path>emptyList()).equals(Arrays.asList("vanilla", "modloader")), "runnable matrix");
            require(LoaderHosts.resolveModpack("auto", Arrays.asList(modLoader, nestedMl)).equals("modloader"),
                    "modpack multiple mods");
            require(LoaderHosts.providerId("stationapi").equals("stationapi-b1.7.3"), "providerId");
            refuses("auto", NONE, Arrays.asList(modLoader, station), "mixing types needs loader = \"lazuli\"");
            refuses("lazuli", NONE, Arrays.asList(modLoader, station), "loader lazuli is not available yet");
            refuses("auto", Arrays.asList("modloader", "lazuli"), Collections.<Path>emptyList(),
                    "loader lazuli is not available yet");
            refuses("stationapi", NONE, Arrays.asList(modLoader), "loader stationapi cannot load ml.jar: modloader");
            refuses("auto", NONE, Arrays.asList(modLoader, folder), "more than one mod archive is not available yet");
            refuses("auto", NONE, Arrays.asList(root.resolve("missing.jar")), "mod archive is absent");
        } finally {
            for (Path path : Files.walk(root).sorted(Collections.reverseOrder()).toArray(Path[]::new))
                Files.delete(path);
        }
        System.out.println("LoaderHostsTest passed");
    }

    private static Path zip(Path target, String entry, String text) throws Exception {
        try (OutputStream file = Files.newOutputStream(target); ZipOutputStream zip = new ZipOutputStream(file)) {
            zip.putNextEntry(new ZipEntry(entry)); zip.write(text.getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
        }
        return target;
    }
    private static void refuses(String loader, List<String> matrix, List<Path> mods, String message) throws Exception {
        try { LoaderHosts.resolve(loader, matrix, mods); }
        catch (IllegalArgumentException expected) {
            require(expected.getMessage().contains(message), "expected '" + message + "': " + expected.getMessage());
            return;
        }
        throw new AssertionError("accepted, expected: " + message);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
