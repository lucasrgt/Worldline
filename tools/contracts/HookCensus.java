import java.io.IOException;
import java.lang.constant.ClassDesc;
import java.lang.constant.MethodTypeDesc;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/** Imports descriptor-level host calls, callbacks and field accesses alongside the neutral hook vocabulary. */
final class HookCensus {
    record Binding(String id, String owner, String name, String result, List<String> params, Set<String> games) {}
    final Map<String, Binding> bindings = new TreeMap<>();
    private final Set<String> names = new TreeSet<>();

    static HookCensus read(Path root, Map<String, String> imports) throws IOException {
        HookCensus out = new HookCensus();
        for (var source : imports.entrySet()) {
            List<String> lines = Files.readAllLines(root.resolve(source.getValue()), StandardCharsets.UTF_8);
            if (lines.isEmpty() || !lines.get(0).equals("surface\tkind\tcalling_mods\tevidence_status"))
                throw new IOException("invalid hook census " + source.getValue());
            Set<String> seen = new TreeSet<>();
            for (String line : lines.subList(1, lines.size())) {
                String[] row = line.split("\t", -1);
                if (row.length != 4 || Integer.parseInt(row[2]) < 1 || !seen.add(row[1] + ":" + row[0]))
                    throw new IOException("invalid or duplicate hook census row in " + source.getValue() + ": " + line);
                out.add(source.getKey(), row[1], row[0]);
            }
        }
        return out;
    }

    private void add(String game, String kind, String symbol) {
        String[] parts = symbol.split("#", 2);
        String owner = parts[0];
        if (kind.equals("class")) {
            put(game, "class:" + symbol, owner, "type", "ref", List.of());
            return;
        }
        int sep = parts[1].indexOf(':');
        String name = parts[1].substring(0, sep), desc = parts[1].substring(sep + 1);
        if (desc.startsWith("(")) {
            if (!Set.of("method", "override", "reflect").contains(kind)) throw new IllegalArgumentException(symbol);
            var type = MethodTypeDesc.ofDescriptor(desc);
            List<String> params = new ArrayList<>(List.of("ref"));
            for (var param : type.parameterList()) params.add(type(param));
            put(game, kind + ":" + symbol, owner, name, name.equals("<init>") ? "ref" : type(type.returnType()), params);
        } else {
            if (!Set.of("field", "reflect").contains(kind)) throw new IllegalArgumentException(symbol);
            String value = type(ClassDesc.ofDescriptor(desc));
            put(game, kind + "-get:" + symbol, owner, "get_" + name, value, List.of("ref"));
            put(game, kind + "-set:" + symbol, owner, "set_" + name, "void", List.of("ref", value));
        }
    }

    private static String type(ClassDesc type) {
        return type.isPrimitive() ? type.displayName() : "ref";
    }

    private void put(String game, String id, String owner, String name, String result, List<String> params) {
        Binding binding = bindings.get(id);
        if (binding == null) {
            String alias = "hook_" + safe(name).toLowerCase(java.util.Locale.ROOT) + "_" + hash(id);
            if (!names.add(alias)) throw new IllegalArgumentException("hook symbol collision " + id);
            binding = new Binding(id, "Owner" + ContractNames.camel(owner.substring(owner.lastIndexOf('/') + 1), true) + "H" + hash(owner),
                    alias, result, List.copyOf(params), new TreeSet<>());
            bindings.put(id, binding);
        }
        binding.games().add(game);
    }

    private static String safe(String symbol) {
        return symbol.replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_+|_+$", "");
    }

    private static String hash(String value) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 6);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }

    Map<String, List<Binding>> groups() {
        Map<String,List<Binding>> groups = new LinkedHashMap<>();
        for (Binding binding : bindings.values())
            groups.computeIfAbsent(binding.owner(), key -> new ArrayList<>()).add(binding);
        return groups;
    }

    String manifest() {
        StringBuilder out = new StringBuilder("id\towner\tmethod\tresult\tparams\tgames\n");
        for (Binding b : bindings.values()) out.append(b.id()).append('\t').append(b.owner()).append('\t')
                .append(b.name()).append('\t').append(b.result()).append('\t').append(String.join(",", b.params()))
                .append('\t').append(String.join(",", b.games())).append('\n');
        return out.toString();
    }
}
