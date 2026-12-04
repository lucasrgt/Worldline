import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lightweight Java source parsing helpers for extracting wait bounds and context snippets. */
final class SourceParsing {
    private static final Pattern DURATION = Pattern.compile(
            "Duration\\.of(Seconds|Minutes|Millis)\\s*\\(\\s*(\\d+)\\s*\\)");

    private SourceParsing() { }

    static long detectTimeoutMs(String src, long propTimeoutSec) {
        Matcher d = DURATION.matcher(src);
        long best = propTimeoutSec > 0 ? propTimeoutSec * 1000L : 0L;
        while (d.find()) {
            long n = Long.parseLong(d.group(2));
            long ms = switch (d.group(1)) {
                case "Minutes" -> n * 60_000L;
                case "Seconds" -> n * 1_000L;
                default -> n;
            };
            best = Math.max(best, ms);
        }
        return best;
    }

    static long evalBound(String expr, Map<String, Long> vars) {
        String clean = expr.replace("L", "").replace("_", "").trim();
        if (clean.matches("\\d+")) return Long.parseLong(clean);
        if (vars.containsKey(clean)) return vars.get(clean);
        if (clean.startsWith("Math.max(") && clean.endsWith(")")) {
            List<String> parts = splitTopLevel(clean.substring("Math.max(".length(), clean.length() - 1));
            if (parts.size() == 2) {
                long a = evalBound(parts.get(0).trim(), vars), b = evalBound(parts.get(1).trim(), vars);
                return Math.max(a, b);
            }
        }
        if (clean.contains("*")) {
            long product = 1L;
            for (String part : clean.split("\\*")) {
                long v = evalBound(part.trim(), vars);
                if (v < 0) return -1L;
                product *= v;
            }
            return product;
        }
        return -1L;
    }

    static String extractArgs(String src, int openParen) {
        int depth = 0;
        boolean inStr = false;
        for (int i = openParen; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '"' && (i == 0 || src.charAt(i - 1) != '\\')) inStr = !inStr;
            if (inStr) continue;
            if (c == '(') depth++;
            else if (c == ')') {
                depth--;
                if (depth == 0) return src.substring(openParen + 1, i);
            }
        }
        return "";
    }

    static List<String> splitTopLevel(String args) {
        List<String> parts = new ArrayList<>();
        int depth = 0, start = 0;
        boolean inStr = false;
        for (int i = 0; i < args.length(); i++) {
            char c = args.charAt(i);
            if (c == '"' && (i == 0 || srcCharPrev(args, i) != '\\')) inStr = !inStr;
            if (inStr) continue;
            if (c == '(' || c == '{' || c == '[') depth++;
            else if (c == ')' || c == '}' || c == ']') depth--;
            else if (c == ',' && depth == 0) {
                parts.add(args.substring(start, i));
                start = i + 1;
            }
        }
        if (start < args.length()) parts.add(args.substring(start));
        return parts;
    }

    private static char srcCharPrev(String text, int index) {
        return index == 0 ? '\0' : text.charAt(index - 1);
    }

    static String extractStringArg(List<String> args, String fallback) {
        for (String arg : args) {
            String trimmed = arg.trim();
            if (trimmed.startsWith("\"") && trimmed.endsWith("\"") && trimmed.length() >= 2) {
                return trimmed.substring(1, trimmed.length() - 1);
            }
        }
        return fallback;
    }

    static String summarizeContext(String src, int end) {
        String after = snippet(src, Math.min(src.length(), end), 120);
        if (after.contains("require(")) return "fixed-tick hold before assertion";
        if (after.contains("blockAt(")) return "block state observation";
        if (after.contains("health")) return "health observation";
        return "tick observation window";
    }

    static String summarizeLoop(String body) {
        if (body.contains("FISH")) return "blind fishing reel-and-recast";
        if (body.contains("awaitTame") || body.contains("BONE")) return "wolf taming attempts";
        if (body.contains("leaped")) return "spider leap and contact";
        if (body.contains("pursuit")) return "mob melee pursuit";
        if (body.contains("awaitIncomingHit") || body.contains("health() < 20")) return "mob melee hit";
        if (body.contains("awaitExplosion")) return "explosion impact";
        if (body.contains("punchOne") || body.contains("redirectedUp")) return "ghast fireball punch";
        if (body.contains("playerArrow")) return "bow arrow hit";
        if (body.contains("take(TYPE)")) return "slime natural/spawner hunt";
        if (body.contains("horizontal")) return "pig horizontal movement";
        return "bounded poll loop";
    }

    static int lineOf(String src, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < src.length(); i++) if (src.charAt(i) == '\n') line++;
        return line;
    }

    static String snippet(String src, int start, int len) {
        int from = Math.max(0, Math.min(start, src.length()));
        int to = Math.min(src.length(), from + len);
        return src.substring(from, to).replaceAll("\\s+", " ").trim();
    }

    static long parseLong(String val, long fallback) {
        try { return Long.parseLong(val.trim()); }
        catch (NumberFormatException ignored) { return fallback; }
    }
}
