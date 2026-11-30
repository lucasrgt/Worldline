import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Resolves obfuscated Beta 1.7.3 client and server JAR symbols to readable RetroMCP names using
 * {@code mappings.tiny}, walking superclasses and interfaces for inherited fields and methods.
 */
final class SubsystemMappings {
    static final String TINY_PATH = "local/workspaces/b1.7.3/conf/mappings.tiny";
    private final Map<String, String> obfToNamed;
    private final Map<String, String> namedToObf;
    private final Map<String, Map<String, String>> obfFields;
    private final Map<String, Map<String, String>> obfMethods;

    private SubsystemMappings(Map<String, String> obfToNamed, Map<String, String> namedToObf,
            Map<String, Map<String, String>> obfFields, Map<String, Map<String, String>> obfMethods) {
        this.obfToNamed = obfToNamed;
        this.namedToObf = namedToObf;
        this.obfFields = obfFields;
        this.obfMethods = obfMethods;
    }

    static SubsystemMappings loadClient(Path tinyPath) throws IOException {
        return parse(Files.readAllLines(tinyPath, StandardCharsets.UTF_8), 2, 4);
    }

    static SubsystemMappings loadServer(Path tinyPath) throws IOException {
        return parse(Files.readAllLines(tinyPath, StandardCharsets.UTF_8), 3, 5);
    }

    static SubsystemMappings empty() {
        return new SubsystemMappings(Map.of(), Map.of(), Map.of(), Map.of());
    }

    static SubsystemMappings parse(List<String> lines, int classCol, int memberCol) {
        Map<String, String> obfToNamed = new HashMap<>(), namedToObf = new HashMap<>();
        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if ("c".equals(parts[0]) && parts.length > classCol && !parts[classCol].isEmpty()) {
                obfToNamed.put(parts[classCol], parts[1]);
                namedToObf.put(parts[1], parts[classCol]);
            }
        }
        Map<String, Map<String, String>> fields = new HashMap<>();
        Map<String, Map<String, String>> methods = new HashMap<>();
        String curObf = "";
        for (String line : lines) {
            String[] parts = line.split("\t", -1);
            if ("c".equals(parts[0])) {
                curObf = parts.length > classCol ? parts[classCol] : "";
                continue;
            }
            if (curObf.isEmpty() || parts.length <= memberCol || parts[memberCol].isEmpty()) continue;
            if ("f".equals(parts[1])) {
                String obfKey = parts[memberCol] + ":" + remapDesc(parts[2], namedToObf);
                fields.computeIfAbsent(curObf, k -> new HashMap<>()).put(obfKey, parts[3]);
            } else if ("m".equals(parts[1])) {
                String obfKey = parts[memberCol] + remapDesc(parts[2], namedToObf);
                methods.computeIfAbsent(curObf, k -> new HashMap<>()).put(obfKey, parts[3]);
            }
        }
        return new SubsystemMappings(obfToNamed, namedToObf, fields, methods);
    }

    String className(String obf) { return obf == null ? null : obfToNamed.getOrDefault(obf, obf); }

    String obfClass(String named) { return namedToObf.getOrDefault(named, named); }

    String descToNamed(String obfDesc) { return remapDesc(obfDesc, obfToNamed); }

    String simpleName(String obf) {
        String named = className(obf);
        int slash = named.lastIndexOf('/');
        return slash >= 0 ? named.substring(slash + 1) : named;
    }

    String fieldName(String obfOwner, String obfName, String obfDesc,
            Map<String, SubsystemClassFile.ClassInfo> classes) {
        String key = obfName + ":" + obfDesc;
        String resolved = walkHierarchy(obfOwner, key, obfFields, classes);
        return resolved != null ? resolved : obfName;
    }

    String methodName(String obfOwner, String obfName, String obfDesc,
            Map<String, SubsystemClassFile.ClassInfo> classes) {
        if ("<init>".equals(obfName) || "<clinit>".equals(obfName)) return obfName;
        String key = obfName + obfDesc;
        String resolved = walkHierarchy(obfOwner, key, obfMethods, classes);
        return resolved != null ? resolved : obfName;
    }

    boolean isSubclassOf(String obfClass, String namedTarget,
            Map<String, SubsystemClassFile.ClassInfo> classes) {
        if (obfClass == null || className(obfClass).equals(namedTarget)) return false;
        Set<String> seen = new HashSet<>();
        String cur = obfClass;
        while (cur != null && seen.add(cur)) {
            SubsystemClassFile.ClassInfo info = classes.get(cur);
            if (info == null || info.superName() == null) return false;
            if (className(info.superName()).equals(namedTarget)) return true;
            cur = info.superName();
        }
        return false;
    }

    private static String walkHierarchy(String start, String key,
            Map<String, Map<String, String>> table,
            Map<String, SubsystemClassFile.ClassInfo> classes) {
        Deque<String> queue = new ArrayDeque<>();
        Set<String> seen = new HashSet<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            String owner = queue.poll();
            if (!seen.add(owner)) continue;
            Map<String, String> members = table.get(owner);
            if (members != null && members.containsKey(key)) return members.get(key);
            SubsystemClassFile.ClassInfo info = classes.get(owner);
            if (info != null) {
                if (info.superName() != null) queue.add(info.superName());
                queue.addAll(info.interfaces());
            }
        }
        return null;
    }

    static String remapDesc(String desc, Map<String, String> classMap) {
        StringBuilder out = new StringBuilder(desc.length());
        for (int i = 0; i < desc.length(); i++) {
            char ch = desc.charAt(i);
            if (ch == 'L') {
                int semi = desc.indexOf(';', i);
                String name = desc.substring(i + 1, semi);
                out.append('L').append(classMap.getOrDefault(name, name)).append(';');
                i = semi;
            } else out.append(ch);
        }
        return out.toString();
    }
}
