package worldline.cli;

import java.io.InputStream;
import java.io.PrintStream;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import worldline.projectconfig.ConfigLocations;
import worldline.projectconfig.LoaderHosts;
import worldline.projectconfig.ProjectConfig;

/** Modpack glob expansion, download caching, topological ordering, filtering and lock checks. */
final class ModpackSupport {
    record ResolvedMod(String id, Path archive, String source, String url, String sha256, long bytes, String side) {}
    record ResolvedPack(String name, String loader, List<ResolvedMod> mods, List<Path> allBeforeFilter) {}

    private ModpackSupport() {}

    static boolean hasPackConfig(ProjectConfig config) {
        return !config.strings("modpack.mods").isEmpty() || !config.stringMap("modpack.download").isEmpty()
                || !config.strings("mods").isEmpty();
    }

    static ResolvedPack resolve(ProjectConfig config, ConfigLocations locations,
            List<String> only, List<String> without, boolean offlineCacheOnly) throws Exception {
        Path project = config.project(), cache = RuntimeAcquisition.cacheDir(config, locations);
        Map<String, ModpackLock.Entry> lock = ModpackLock.read(project);
        Map<String, ResolvedMod> byId = new LinkedHashMap<>();
        Map<String, String> sides = config.stringMap("modpack.side");
        for (Map.Entry<String, String> dl : config.stringMap("modpack.download").entrySet()) {
            ResolvedMod mod = resolveDownload(dl.getKey(), dl.getValue(), lock.get(dl.getKey()),
                    cache, sides.getOrDefault(dl.getKey(), ""), offlineCacheOnly);
            if (byId.put(mod.id(), mod) != null) throw new IllegalArgumentException("duplicate mod id " + mod.id());
        }
        List<Path> localFiles = expandGlobs(project,
                config.strings("modpack.mods").isEmpty() ? config.strings("mods") : config.strings("modpack.mods"),
                config.strings("modpack.exclude"));
        for (Path file : localFiles) {
            String baseId = modId(stem(file.getFileName().toString()));
            String id = baseId;
            while (byId.containsKey(id)) id = id + "_";
            String sha = PinnedDownload.digest(file);
            String rel = project.relativize(file).toString().replace('\\', '/');
            byId.put(id, new ResolvedMod(id, file, rel, "", sha, Files.size(file), sides.getOrDefault(id, "")));
        }
        List<ResolvedMod> ordered = orderMods(byId, config.orderMap("modpack.order"));
        List<ResolvedMod> filtered = filterMods(ordered, only, without);
        String explicitLoader = config.string("modpack.loader").isEmpty()
                ? config.string("loader") : config.string("modpack.loader");
        List<Path> archives = new ArrayList<>();
        for (ResolvedMod mod : filtered) archives.add(mod.archive());
        String host = archives.isEmpty() ? (explicitLoader.equals("auto") ? "vanilla" : explicitLoader)
                : LoaderHosts.resolveModpack(explicitLoader, archives);
        String name = config.string("modpack.name").isEmpty()
                ? project.getFileName().toString() : config.string("modpack.name");
        List<Path> unfiltered = new ArrayList<>();
        for (ResolvedMod mod : ordered) unfiltered.add(mod.archive());
        return new ResolvedPack(name, host, filtered, unfiltered);
    }

    static List<String> ensureOrCheckLock(ProjectConfig config, List<ResolvedMod> allMods,
            boolean writeIfMissing, PrintStream output) throws Exception {
        Path project = config.project();
        if (allMods.isEmpty()) return List.of();
        if (!Files.isRegularFile(ModpackLock.path(project))) {
            if (!writeIfMissing) return List.of();
            List<ModpackLock.Entry> entries = toEntries(allMods);
            ModpackLock.write(project, entries);
            output.println("wrote playtest.lock (" + entries.size() + " mods)");
            return List.of();
        }
        return ModpackLock.verify(project, allMods);
    }

    static Path writeManifest(ProjectConfig config, ResolvedPack pack, Path directory) throws Exception {
        Files.createDirectories(directory);
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("name", pack.name());
        if (!config.string("doctor.base").isEmpty()) manifest.put("base", config.string("doctor.base"));
        List<Map<String, Object>> mods = new ArrayList<>();
        List<String> order = new ArrayList<>();
        for (ResolvedMod mod : pack.mods()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", mod.id());
            row.put("archive", mod.archive().toAbsolutePath().toString());
            row.put("sha256", mod.sha256());
            if (!mod.side().isEmpty()) row.put("side", mod.side());
            mods.add(row);
            order.add(mod.id());
        }
        manifest.put("mods", mods);
        manifest.put("order", order);
        Map<String, Object> cfg = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : config.stringMap("modpack.config").entrySet()) {
            Path src = config.project().resolve(entry.getValue()).toAbsolutePath().normalize();
            cfg.put(entry.getKey(), Map.of("file", src.toString()));
        }
        if (!cfg.isEmpty()) manifest.put("config", cfg);
        Path target = directory.resolve("manifest.json");
        Files.writeString(target, MiniJson.format(manifest));
        return target;
    }

    private static ResolvedMod resolveDownload(String id, String url, ModpackLock.Entry locked, Path cache,
            String side, boolean offlineCacheOnly) throws Exception {
        String ext = url.split("\\?")[0].endsWith(".zip") ? ".zip" : ".jar";
        Path dir = cache.resolve("mods"); Files.createDirectories(dir);
        if (locked != null && !locked.sha256().isEmpty() && url.equals(locked.url())) {
            Path cached = dir.resolve(id + "-" + locked.sha256().substring(0, Math.min(12, locked.sha256().length()))
                    + ext);
            if (Files.isRegularFile(cached)) {
                String sha = PinnedDownload.digest(cached);
                return new ResolvedMod(id, cached, "mods/" + cached.getFileName(), url, sha, Files.size(cached), side);
            }
            if (offlineCacheOnly) throw new IllegalStateException("cached mod missing offline: " + id);
        }
        Path temp = Files.createTempFile(dir, id + "-", ".part");
        try {
            fetchUrl(url, temp);
            String sha = PinnedDownload.digest(temp);
            Path target = dir.resolve(id + "-" + sha.substring(0, 12) + ext);
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            return new ResolvedMod(id, target, "mods/" + target.getFileName(), url, sha, Files.size(target), side);
        } finally { Files.deleteIfExists(temp); }
    }

    private static void fetchUrl(String url, Path target) throws Exception {
        URI uri = URI.create(url);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (scheme.equals("file")) { Files.copy(Paths.get(uri), target, StandardCopyOption.REPLACE_EXISTING); return; }
        boolean localHttp = scheme.equals("http")
                && ("127.0.0.1".equals(uri.getHost()) || "localhost".equals(uri.getHost()));
        if (!scheme.equals("https") && !localHttp)
            throw new IllegalArgumentException("mod download must use HTTPS: " + url);
        try (InputStream input = uri.toURL().openStream()) {
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    static List<Path> expandGlobs(Path root, List<String> includes, List<String> excludes) throws Exception {
        if (includes.isEmpty()) return List.of();
        List<Path> allFiles = new ArrayList<>();
        collectRegularFiles(root, allFiles);
        FileSystem fs = FileSystems.getDefault();
        List<PathMatcher> excMatchers = matchers(fs, excludes);
        Set<Path> matched = new LinkedHashSet<>();
        for (String pattern : includes) {
            if (!pattern.contains("*") && !pattern.contains("?") && !pattern.contains("{")) {
                Path direct = root.resolve(pattern).normalize();
                if (!Files.exists(direct)) throw new IllegalArgumentException("mod archive is absent: " + direct);
                matched.add(direct); continue;
            }
            PathMatcher matcher = fs.getPathMatcher("glob:" + pattern.replace('\\', '/'));
            for (Path file : allFiles)
                if (matcher.matches(Paths.get(root.relativize(file).toString().replace('\\', '/')))) matched.add(file);
        }
        List<Path> result = new ArrayList<>();
        for (Path p : matched) {
            Path rel = Paths.get(root.relativize(p).toString().replace('\\', '/'));
            if (excMatchers.stream().noneMatch(m -> m.matches(rel))) result.add(p);
        }
        result.sort(Comparator.comparing(p -> root.relativize(p).toString()));
        return result;
    }

    private static List<PathMatcher> matchers(FileSystem fs, List<String> patterns) {
        List<PathMatcher> list = new ArrayList<>();
        for (String p : patterns) list.add(fs.getPathMatcher("glob:" + p.replace('\\', '/')));
        return list;
    }

    static void collectRegularFiles(Path dir, List<Path> out) throws Exception {
        if (!Files.isDirectory(dir)) return;
        try (var stream = Files.list(dir)) {
            for (Path child : stream.toList()) {
                String name = child.getFileName().toString();
                if (name.equals(".git") || name.equals("build") || name.equals(".gradle")) continue;
                if (Files.isDirectory(child)) collectRegularFiles(child, out);
                else if (Files.isRegularFile(child)) out.add(child);
            }
        }
    }

    static List<ResolvedMod> orderMods(Map<String, ResolvedMod> mods, Map<String, Map<String, List<String>>> rules) {
        if (rules.isEmpty() || mods.size() <= 1) return new ArrayList<>(mods.values());
        Map<String, Set<String>> adj = new LinkedHashMap<>();
        Map<String, Integer> deg = new LinkedHashMap<>();
        for (String id : mods.keySet()) { adj.put(id, new LinkedHashSet<>()); deg.put(id, 0); }
        for (Map.Entry<String, Map<String, List<String>>> e : rules.entrySet()) {
            String mod = e.getKey();
            if (!mods.containsKey(mod)) continue;
            for (String prev : e.getValue().getOrDefault("after", List.of()))
                if (mods.containsKey(prev) && adj.get(prev).add(mod)) deg.put(mod, deg.get(mod) + 1);
            for (String next : e.getValue().getOrDefault("before", List.of()))
                if (mods.containsKey(next) && adj.get(mod).add(next)) deg.put(next, deg.get(next) + 1);
        }
        Deque<String> q = new ArrayDeque<>();
        for (Map.Entry<String, Integer> e : deg.entrySet()) if (e.getValue() == 0) q.add(e.getKey());
        List<ResolvedMod> out = new ArrayList<>();
        while (!q.isEmpty()) {
            String cur = q.removeFirst(); out.add(mods.get(cur));
            for (String nxt : adj.get(cur)) if (deg.compute(nxt, (k, v) -> v - 1) == 0) q.addLast(nxt);
        }
        if (out.size() != mods.size()) throw new IllegalArgumentException("modpack.order contains a cycle");
        return out;
    }

    private static List<ResolvedMod> filterMods(List<ResolvedMod> mods, List<String> only, List<String> without) {
        List<ResolvedMod> out = new ArrayList<>();
        for (ResolvedMod m : mods) {
            if (!only.isEmpty() && !only.contains(m.id())) continue;
            if (without.contains(m.id())) continue;
            out.add(m);
        }
        return out;
    }

    static List<ModpackLock.Entry> toEntries(List<ResolvedMod> mods) {
        List<ModpackLock.Entry> entries = new ArrayList<>();
        for (ResolvedMod m : mods)
            entries.add(new ModpackLock.Entry(m.id(), m.source(), m.url(), m.sha256(), m.bytes()));
        return entries;
    }

    static String modId(String stem) {
        String clean = stem.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9.+-]+", "-")
                .replaceAll("(^[.-]+|[.-]+$)", "");
        return clean.isEmpty() ? "mod" : clean;
    }
    private static String stem(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(0, dot);
    }
}
