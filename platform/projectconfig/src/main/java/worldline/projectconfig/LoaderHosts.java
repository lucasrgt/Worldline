package worldline.projectconfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Picks the host that runs the game from {@code loader}, {@code [matrix] loader} and the detected type of each
 * mod archive. Fails closed on mixed types without lazuli and on hosts the runtime does not have yet.
 */
public final class LoaderHosts {
    private static final String LAZULI = "the lazuli-loader, which hosts ModLoader, ModLoaderMP, jar-mods,"
            + " StationAPI and the 1.2.5 bridge together";

    private LoaderHosts() {}

    /** The host to run: vanilla, modloader or stationapi. */
    public static String resolve(String loader, List<String> matrix, List<Path> mods) throws IOException {
        if (!ConfigSchema.LOADERS.contains(loader)) throw new IllegalArgumentException("unknown loader " + loader
                + "; use " + String.join(", ", ConfigSchema.LOADERS));
        for (String host : matrix) if (host.equals("auto") || !ConfigSchema.LOADERS.contains(host))
            throw new IllegalArgumentException("unknown matrix loader " + host);
        if (!matrix.isEmpty()) throw new IllegalArgumentException("[matrix] loader is not available yet: running "
                + "the same tests once per host (" + String.join(", ", matrix) + ") is planned");
        Map<Path, String> kinds = new LinkedHashMap<Path, String>();
        for (Path mod : mods) kinds.put(mod, detect(mod));
        Set<String> found = new LinkedHashSet<String>(kinds.values());
        if (found.size() > 1 && !loader.equals("lazuli")) throw new IllegalArgumentException(
                "mods mix archive types (" + describe(kinds) + "); mixing types needs loader = \"lazuli\"");
        if (loader.equals("lazuli")) throw new IllegalArgumentException("loader lazuli is not available yet: it is "
                + "the planned host, " + LAZULI);
        String host = loader.equals("auto") ? (found.isEmpty() ? "vanilla" : found.iterator().next()) : loader;
        if (!found.isEmpty() && !found.contains(host)) throw new IllegalArgumentException("loader " + host
                + " cannot load " + describe(kinds) + "; use loader = \"" + found.iterator().next() + "\"");
        if (mods.size() > 1) throw new IllegalArgumentException("running more than one mod archive is not "
                + "available yet (" + describe(kinds) + "); it is planned with loader = \"lazuli\"");
        return host;
    }

    /** {@code modloader} for a ModLoader or ModLoaderMP mod, {@code stationapi} for a StationAPI mod, else vanilla. */
    public static String detect(Path archive) throws IOException {
        if (Files.isDirectory(archive)) {
            Path fabric = archive.resolve("fabric.mod.json");
            if (Files.isRegularFile(fabric) && stationApi(new String(Files.readAllBytes(fabric),
                    StandardCharsets.UTF_8))) return "stationapi";
            List<String> names = new ArrayList<String>();
            try (java.util.stream.Stream<Path> files = Files.list(archive)) {
                files.forEach(path -> names.add(path.getFileName().toString()));
            }
            return modLoader(names) ? "modloader" : "vanilla";
        }
        if (!Files.isRegularFile(archive)) throw new IllegalArgumentException("mod archive is absent: " + archive);
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            if (fabric != null && stationApi(text(zip, fabric))) return "stationapi";
            List<String> names = new ArrayList<String>();
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();)
                names.add(entries.nextElement().getName());
            return modLoader(names) ? "modloader" : "vanilla";
        }
    }

    private static boolean modLoader(List<String> names) {
        for (String name : names) if (name.startsWith("mod_") && name.endsWith(".class")) return true;
        return false;
    }
    private static boolean stationApi(String fabricModJson) { return fabricModJson.contains("stationapi"); }
    private static String text(ZipFile zip, ZipEntry entry) throws IOException {
        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
        try (java.io.InputStream input = zip.getInputStream(entry)) {
            byte[] buffer = new byte[8192];
            for (int read; (read = input.read(buffer)) > 0;) bytes.write(buffer, 0, read);
        }
        return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
    }
    private static String describe(Map<Path, String> kinds) {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<Path, String> entry : kinds.entrySet())
            text.append(text.length() == 0 ? "" : ", ").append(entry.getKey().getFileName()).append(": ")
                    .append(entry.getValue());
        return text.toString();
    }
}
