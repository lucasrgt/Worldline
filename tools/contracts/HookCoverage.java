import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Checks declarations themselves rather than the advertised SURFACE constants. */
final class HookCoverage {
    private HookCoverage() {}

    static void check(Path root, Path output) throws IOException {
        HookSurface surface = HookSurface.read(root.resolve("contracts/hooks/surface.idl"));
        HookCensus census = HookCensus.read(root, surface.census);
        Set<String> java = new HashSet<>(), rust = new HashSet<>();
        for (var b : census.bindings.values()) {
            String key = b.owner() + "." + b.name();
            java.add(key); rust.add(key);
        }
        try (URLClassLoader classes = new URLClassLoader(new java.net.URL[]{output.resolve("classes").toUri().toURL()})) {
            Path sources = output.resolve("rust/lazuli-hooks/src");
            compare("Java census", java, javaMethods(classes, "CensusHooks", Set.of("Ref")));
            compare("Rust census", rust, rustMethods(sources.resolve("census.rs")));
            java.clear(); rust.clear();
            for (var e : surface.events) names(java, rust, "Events", "on " + e.name());
            for (var c : surface.calls) names(java, rust, "Host", c.name());
            for (var behavior : surface.behaviors)
                for (var cb : behavior.methods()) names(java, rust, behavior.name(), cb.name());
            compare("Java hook IDL", java, javaMethods(classes, "HookSurface", surface.handles.keySet()));
            compare("Rust hook IDL", rust, rustMethods(sources.resolve("lib.rs")));
        } catch (ReflectiveOperationException error) {
            throw new IOException("cannot read compiled hook interfaces", error);
        }
        System.out.println("  hook coverage: " + census.bindings.size() + " census bindings and " + java.size()
                + " neutral hooks in both languages");
    }

    private static void names(Set<String> java, Set<String> rust, String group, String name) {
        java.add(group + "." + ContractNames.camel(name, false));
        String snake = ContractNames.snake(name);
        rust.add(group + "." + (ContractRust.RESERVED.contains(snake) ? snake + "_value" : snake));
    }

    private static Set<String> javaMethods(ClassLoader loader, String surface, Set<String> handles)
            throws ReflectiveOperationException {
        Set<String> out = new HashSet<>();
        Class<?> type = loader.loadClass("lazuli.loader.hooks." + surface);
        for (Class<?> group : type.getDeclaredClasses()) {
            if (!group.isInterface() || handles.contains(group.getSimpleName())) continue;
            for (Method member : group.getDeclaredMethods())
                out.add(group.getSimpleName() + "." + member.getName());
        }
        return out;
    }

    private static Set<String> rustMethods(Path source) throws IOException {
        Set<String> out = new HashSet<>();
        String group = null;
        for (String raw : Files.readAllLines(source)) {
            if (raw.startsWith("pub trait ")) group = raw.split(" ")[2];
            else if (raw.equals("}")) group = null;
            else if (group != null && raw.stripLeading().startsWith("fn ")) {
                String name = raw.stripLeading();
                out.add(group + "." + name.substring(3, name.indexOf('(')));
            }
        }
        return out;
    }

    private static void compare(String target, Set<String> expected, Set<String> found) {
        if (expected.equals(found)) return;
        var missing = new TreeSet<>(expected);
        missing.removeAll(found);
        var extra = new TreeSet<>(found);
        extra.removeAll(expected);
        throw new IllegalStateException(target + " missing " + missing.stream().limit(5).toList()
                + ", unexpected " + extra.stream().limit(5).toList());
    }

    public static void main(String[] args) throws IOException {
        Path root = Path.of("").toAbsolutePath().normalize();
        check(root, args.length == 0 ? root.resolve(ContractGenerate.OUTPUT) : Path.of(args[0]));
    }
}
