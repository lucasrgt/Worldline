import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The hook-surface IDL of {@code contracts/hooks/surface.idl}: what a mod sees, neutral to Java and Rust. */
final class HookSurface {
    static final Set<String> PRIMITIVES = Set.of("bool", "i32", "i64", "f32", "f64", "string", "bytes", "void");

    record Param(String name, String type) {}
    record Member(String kind, String name, String returns, boolean cancellable, List<String> from, List<Param> params,
            String doc) {}
    record Behavior(String name, String doc, List<String> from, List<Member> methods) {}

    String id;
    String status;
    int version;
    final Map<String, String> census = new LinkedHashMap<>();
    final List<String> seeds = new ArrayList<>();
    final Map<String, String> handles = new LinkedHashMap<>();
    final Map<String, List<Param>> structs = new LinkedHashMap<>();
    final Map<String, List<String>> enums = new LinkedHashMap<>();
    final List<Member> events = new ArrayList<>();
    final List<Member> calls = new ArrayList<>();
    final List<Behavior> behaviors = new ArrayList<>();

    static HookSurface read(Path path) throws IOException {
        HookSurface surface = new HookSurface();
        List<String> text = Files.readAllLines(path, StandardCharsets.UTF_8);
        List<Param> params = null;
        Behavior behavior = null;
        for (int number = 1; number <= text.size(); number++) {
            String raw = text.get(number - 1);
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            int indent = raw.length() - raw.stripLeading().length();
            String[] words = line.split(" +");
            try {
                if (indent == 0) {
                    behavior = null;
                    params = surface.top(words, line);
                    if (words[0].equals("behavior")) behavior = surface.behaviors.get(surface.behaviors.size() - 1);
                } else if (behavior != null && words[0].equals("method")) {
                    Member method = member("method", words, line);
                    behavior.methods.add(method);
                    params = method.params;
                } else if (params != null) {
                    if (words.length != 2) throw new IllegalArgumentException("a parameter is <name> <type>");
                    params.add(new Param(words[0], words[1]));
                } else throw new IllegalArgumentException("indented line outside a block");
            } catch (RuntimeException error) {
                throw new IllegalArgumentException("surface.idl:" + number + ": " + error.getMessage(), error);
            }
        }
        surface.validate();
        return surface;
    }

    private List<Param> top(String[] words, String line) {
        switch (words[0]) {
            case "surface" -> id = words[1];
            case "status" -> status = words[1];
            case "version" -> version = Integer.parseInt(words[1]);
            case "census" -> {
                if (words.length != 3 || !words[2].equals("tools/harness/subsystems/mod-surface-" + words[1] + ".tsv")
                        || census.putIfAbsent(words[1], words[2]) != null)
                    throw new IllegalArgumentException("expected one census path per game");
            }
            case "seed" -> seeds.add(line.substring(5).strip());
            case "handle" -> handles.put(words[1], doc(line));
            case "struct" -> { List<Param> fields = new ArrayList<>(); structs.put(words[1], fields); return fields; }
            case "enum" -> enums.put(words[1], List.copyOf(Arrays.asList(words).subList(2, words.length)));
            case "event" -> { Member event = member("event", words, line); events.add(event); return event.params; }
            case "call" -> { Member call = member("call", words, line); calls.add(call); return call.params; }
            case "behavior" -> behaviors.add(new Behavior(words[1], doc(line), from(words), new ArrayList<>()));
            default -> throw new IllegalArgumentException("unknown statement " + words[0]);
        }
        return null;
    }

    /** {@code event|call|method <name> [-> <type>] [cancellable] [from <source>]... [-- doc]}. */
    private static Member member(String kind, String[] words, String line) {
        String returns = "void";
        boolean cancellable = false;
        for (int i = 2; i < words.length && !words[i].equals("--"); i++) {
            if (words[i].equals("->")) returns = words[++i];
            else if (words[i].equals("cancellable")) cancellable = true;
            else if (words[i].equals("from")) i++;
            else throw new IllegalArgumentException("unknown member word " + words[i]);
        }
        if (kind.equals("event") && !returns.equals("void"))
            throw new IllegalArgumentException("events return nothing");
        return new Member(kind, words[1], returns, cancellable, from(words), new ArrayList<>(), doc(line));
    }

    private static List<String> from(String[] words) {
        List<String> from = new ArrayList<>();
        for (int i = 0; i + 1 < words.length && !words[i].equals("--"); i++)
            if (words[i].equals("from")) from.add(words[i + 1]);
        return from;
    }

    private static String doc(String line) {
        int index = line.indexOf(" -- ");
        return index < 0 ? "" : line.substring(index + 4).strip();
    }

    private void validate() {
        if (id == null || status == null) throw new IllegalArgumentException("surface.idl: surface and status");
        Set<String> ids = new LinkedHashSet<>();
        for (String surfaceId : surfaceIds())
            if (!ids.add(surfaceId)) throw new IllegalArgumentException("surface.idl: duplicate " + surfaceId);
        for (Member member : all()) {
            if (!member.name.matches("[a-z][a-z0-9-]*(\\.[a-z][a-z0-9-]*)*"))
                throw new IllegalArgumentException("surface.idl: bad name " + member.name);
            type(member.returns);
            for (Param param : member.params) type(param.type);
            if (member.from.isEmpty() && !member.kind.equals("method"))
                throw new IllegalArgumentException("surface.idl: " + member.name + " names no seed source");
        }
        for (List<Param> fields : structs.values()) for (Param field : fields) type(field.type);
    }

    /** Validates a type expression: a primitive, a declared name, {@code list<T>} or {@code option<T>}. */
    void type(String type) {
        if (type.startsWith("list<") || type.startsWith("option<")) {
            if (!type.endsWith(">")) throw new IllegalArgumentException("bad type " + type);
            type(type.substring(type.indexOf('<') + 1, type.length() - 1));
            return;
        }
        if (!PRIMITIVES.contains(type) && !handles.containsKey(type) && !structs.containsKey(type)
                && !enums.containsKey(type)) throw new IllegalArgumentException("unknown type " + type);
    }

    /** Every event, call and behaviour method, in declaration order. */
    List<Member> all() {
        List<Member> all = new ArrayList<>(events);
        all.addAll(calls);
        for (Behavior behavior : behaviors) all.addAll(behavior.methods);
        return all;
    }

    /** Stable surface ids for the coverage test both implementations run. */
    List<String> surfaceIds() {
        List<String> ids = new ArrayList<>();
        for (Member event : events) ids.add("event:" + event.name);
        for (Member call : calls) ids.add("call:" + call.name);
        for (Behavior behavior : behaviors)
            for (Member method : behavior.methods) ids.add("behavior:" + behavior.name + "." + method.name);
        return ids;
    }
}
