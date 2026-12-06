package worldline.projectconfig;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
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
 * mod archive, with a registration point for extra hosts such as Forge or lazuli.
 */
public final class LoaderHosts {
    /** Contents of a mod archive or class folder examined by {@link Detector}. */
    public static final class ArchiveContents {
        public final List<String> entries;
        public final String fabricModJson;
        ArchiveContents(List<String> entries, String fabricModJson) {
            this.entries = Collections.unmodifiableList(entries); this.fabricModJson = fabricModJson;
        }
        public boolean hasEntry(String name) { return entries.contains(name); }
    }

    /** Matches an archive or class directory to a loader host id. */
    public interface Detector { boolean matches(ArchiveContents contents); }

    /** Definition of a loader host: id, runtime provider id, availability and detection rule. */
    public static final class HostSpec {
        public final String id, providerId, unavailableReason;
        public final boolean available, multiMod;
        public final Detector detector;
        public HostSpec(String id, String providerId, boolean available, boolean multiMod,
                String unavailableReason, Detector detector) {
            this.id = id; this.providerId = providerId; this.available = available;
            this.multiMod = multiMod; this.unavailableReason = unavailableReason; this.detector = detector;
        }
    }

    private static final Map<String, HostSpec> HOSTS = new LinkedHashMap<String, HostSpec>();
    private static final List<HostSpec> DETECTORS = new ArrayList<HostSpec>();
    static {
        registerHost(new HostSpec("vanilla", "b1.7.3", true, false, null, null));
        registerHost(new HostSpec("modloader", "modloader-b1.7.3", true, false, null,
                LoaderHosts::hasModLoaderEntry));
        registerHost(new HostSpec("stationapi", "stationapi-b1.7.3", true, false, null,
                contents -> contents.fabricModJson != null && contents.fabricModJson.contains("stationapi")));
        registerHost(new HostSpec("lazuli", "lazuli-b1.7.3", false, true,
                "the planned host, the lazuli-loader, which hosts ModLoader, ModLoaderMP, jar-mods, "
                + "StationAPI and the 1.2.5 bridge together", null));
    }

    private LoaderHosts() {}

    /** Registers or updates a loader host definition (ordered newest-first during detection). */
    public static synchronized void registerHost(HostSpec spec) {
        HOSTS.put(spec.id, spec);
        DETECTORS.removeIf(existing -> existing.id.equals(spec.id));
        if (spec.detector != null) DETECTORS.add(0, spec);
    }

    /** Every valid value for {@code loader} ({@code auto} plus registered hosts). */
    public static synchronized List<String> knownLoaders() {
        List<String> all = new ArrayList<String>();
        all.add("auto");
        for (String id : HOSTS.keySet()) if (!all.contains(id)) all.add(id);
        return Collections.unmodifiableList(all);
    }

    public static boolean isKnownLoader(String loader) { return knownLoaders().contains(loader); }

    /** Runtime provider id matching a resolved host name. */
    public static synchronized String providerId(String host) {
        HostSpec spec = HOSTS.get(host);
        return spec == null ? ConfigSchema.DEFAULT_PROVIDER : spec.providerId;
    }

    /** The host to run: vanilla, modloader, stationapi or a registered host. */
    public static String resolve(String loader, List<String> matrix, List<Path> mods) throws IOException {
        return matrix.isEmpty() ? resolveHost(loader, mods, false) : resolveMatrix(loader, matrix, mods).get(0);
    }

    /** Resolves each host in {@code [matrix] loader}, failing on unknown, unavailable or incompatible hosts. */
    public static List<String> resolveMatrix(String loader, List<String> matrix, List<Path> mods) throws IOException {
        validateLoader(loader);
        if (matrix.isEmpty()) return Collections.singletonList(resolveHost(loader, mods, false));
        List<String> resolved = new ArrayList<String>();
        for (String host : matrix) {
            if (host.equals("auto") || !isKnownLoader(host))
                throw new IllegalArgumentException("unknown matrix loader " + host);
            resolved.add(resolveHost(host, mods, false));
        }
        return Collections.unmodifiableList(resolved);
    }

    /** Resolves the host for a modpack where multiple compatible mod archives may be loaded together. */
    public static String resolveModpack(String loader, List<Path> mods) throws IOException {
        return resolveHost(loader, mods, true);
    }

    private static String resolveHost(String loader, List<Path> mods, boolean allowMultiple) throws IOException {
        validateLoader(loader);
        Map<Path, String> kinds = new LinkedHashMap<Path, String>();
        for (Path mod : mods) kinds.put(mod, detect(mod));
        Set<String> found = new LinkedHashSet<String>(kinds.values());
        HostSpec chosen = loader.equals("auto") ? null : host(loader);
        if (found.size() > 1 && (chosen == null || !chosen.multiMod))
            throw new IllegalArgumentException(
                    "mods mix archive types (" + describe(kinds) + "); mixing types needs loader = \"lazuli\"");
        if (chosen != null && !chosen.available)
            throw new IllegalArgumentException("loader " + loader + " is not available yet: it is "
                    + chosen.unavailableReason);
        String host = loader.equals("auto") ? (found.isEmpty() ? "vanilla" : found.iterator().next()) : loader;
        if (!found.isEmpty() && !(chosen != null && chosen.multiMod) && !found.contains(host))
            throw new IllegalArgumentException("loader " + host + " cannot load " + describe(kinds)
                    + "; use loader = \"" + found.iterator().next() + "\"");
        if (!allowMultiple && mods.size() > 1) throw new IllegalArgumentException(
                "running more than one mod archive is not available yet (" + describe(kinds)
                + "); it is planned with loader = \"lazuli\"");
        return host;
    }

    private static void validateLoader(String loader) {
        if (!isKnownLoader(loader)) throw new IllegalArgumentException("unknown loader " + loader
                + "; use " + String.join(", ", knownLoaders()));
    }

    private static synchronized HostSpec host(String id) { return HOSTS.get(id); }

    /** Returns {@code modloader}, {@code stationapi}, a registered host, or {@code vanilla}. */
    public static String detect(Path archive) throws IOException {
        ArchiveContents contents = readArchive(archive);
        List<HostSpec> detectors;
        synchronized (LoaderHosts.class) { detectors = new ArrayList<HostSpec>(DETECTORS); }
        for (HostSpec spec : detectors) if (spec.detector.matches(contents)) return spec.id;
        return "vanilla";
    }

    private static ArchiveContents readArchive(Path archive) throws IOException {
        if (Files.isDirectory(archive)) {
            Path fabric = archive.resolve("fabric.mod.json");
            String fabricText = Files.isRegularFile(fabric)
                    ? new String(Files.readAllBytes(fabric), StandardCharsets.UTF_8) : null;
            List<String> names = new ArrayList<String>();
            collectDir(archive, "", names);
            return new ArchiveContents(names, fabricText);
        }
        if (!Files.isRegularFile(archive)) throw new IllegalArgumentException("mod archive is absent: " + archive);
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            ZipEntry fabric = zip.getEntry("fabric.mod.json");
            String fabricText = fabric != null ? text(zip, fabric) : null;
            List<String> names = new ArrayList<String>();
            for (Enumeration<? extends ZipEntry> entries = zip.entries(); entries.hasMoreElements();)
                names.add(entries.nextElement().getName().replace('\\', '/'));
            return new ArchiveContents(names, fabricText);
        }
    }

    private static void collectDir(Path folder, String prefix, List<String> names) throws IOException {
        try (java.util.stream.Stream<Path> files = Files.list(folder)) {
            for (Path child : files.toArray(Path[]::new)) {
                String rel = prefix.isEmpty() ? child.getFileName().toString() : prefix + "/" + child.getFileName();
                if (Files.isDirectory(child)) collectDir(child, rel, names);
                else names.add(rel);
            }
        }
    }

    private static boolean hasModLoaderEntry(ArchiveContents contents) {
        for (String name : contents.entries) {
            int slash = name.lastIndexOf('/');
            String base = slash < 0 ? name : name.substring(slash + 1);
            if (base.startsWith("mod_") && base.endsWith(".class")) return true;
        }
        return false;
    }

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
