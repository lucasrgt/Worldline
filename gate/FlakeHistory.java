import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

/**
 * The cases that did not pass at once, from the case events in {@code .worldline/events/*.jsonl}:
 * {@code java gate/FlakeHistory.java [DAYS]} lists each case that was FLAKY or FAIL in the last DAYS days
 * (30 without DAYS), with how often, when last, and the detail of its last failed attempt. A retry that
 * passes hides the failure from the ledger; the events keep it. This file uses the JDK only.
 */
public final class FlakeHistory {
    static final String EVENTS = ".worldline/events";

    /** What the events say about one case of one suite. */
    static final class Case {
        int runs, flaky, failed;
        String last = "", detail = "";

        int unstable() {
            return flaky + failed;
        }
    }

    private FlakeHistory() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length > 1 || arguments.length == 1 && !arguments[0].matches("\\d+"))
            throw new IllegalArgumentException("usage: java gate/FlakeHistory.java [DAYS]");
        Path events = Path.of("").toAbsolutePath().normalize().resolve(EVENTS);
        if (!Files.isDirectory(events))
            throw new IllegalStateException(EVENTS + " does not exist: a case run writes it");
        int days = arguments.length == 1 ? Integer.parseInt(arguments[0]) : 30;
        List<String> lines = new ArrayList<>();
        try (Stream<Path> files = Files.list(events)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".jsonl")).sorted().toList())
                lines.addAll(Files.readAllLines(file, StandardCharsets.UTF_8));
        }
        report(lines, days, Instant.now()).forEach(System.out::println);
    }

    static List<String> report(List<String> lines, int days, Instant now) {
        String since = now.minus(days, ChronoUnit.DAYS).toString();
        Map<String, Case> cases = new TreeMap<>();
        int classified = 0;
        for (String line : lines) {
            Map<String, String> event = parse(line);
            String name = event.get("case"), result = event.getOrDefault("result", "");
            if (name == null || event.getOrDefault("ts", "").compareTo(since) < 0) continue;
            Case seen = cases.computeIfAbsent(event.get("suite") + "\t" + name, key -> new Case());
            switch (event.getOrDefault("event", "")) {
                case "classified" -> {
                    classified++;
                    seen.runs++;
                    if (result.equals("FLAKY")) seen.flaky++;
                    if (result.equals("FAIL")) seen.failed++;
                    if (!result.equals("PASS")) seen.last = event.get("ts");
                }
                case "finish", "attempt" -> {
                    if (result.equals("FAIL")) seen.detail = event.getOrDefault("detail", "");
                }
                default -> { }
            }
        }
        List<String> out = new ArrayList<>(List.of("cases that did not pass at once in " + EVENTS + " (last " + days
                + " days, " + classified + " case runs)"));
        cases.entrySet().stream().filter(entry -> entry.getValue().unstable() > 0)
                .sorted(Comparator.comparingInt((Map.Entry<String, Case> entry) -> -entry.getValue().unstable())
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> out.add(line(entry.getKey().split("\t", 2), entry.getValue())));
        if (out.size() == 1) out.add("  none");
        return out;
    }

    private static String line(String[] key, Case seen) {
        String text = seen.detail.replaceAll("\\s+", " ");
        String detail = text.length() > 160 ? text.substring(0, 160) + "..." : text;
        return String.format(Locale.ROOT, "  %s %s: %d runs, %d flaky, %d failed, last %s: %s", key[0], key[1],
                seen.runs, seen.flaky, seen.failed, seen.last, detail);
    }

    /** The members of one flat JSON object as the case events write it; empty for any other line. */
    static Map<String, String> parse(String line) {
        Map<String, String> members = new LinkedHashMap<>();
        int at = line.indexOf('{') + 1;
        if (at == 0) return members;
        while (at < line.length() && line.charAt(at) == '"') {
            StringBuilder name = new StringBuilder(), value = new StringBuilder();
            at = string(line, at, name);
            if (at >= line.length() || line.charAt(at) != ':') return new LinkedHashMap<>();
            at++;
            if (at < line.length() && line.charAt(at) == '"') at = string(line, at, value);
            else while (at < line.length() && ",}".indexOf(line.charAt(at)) < 0) value.append(line.charAt(at++));
            members.put(name.toString(), value.toString());
            if (at < line.length() && line.charAt(at) == ',') at++;
        }
        return members;
    }

    /** Reads the string that opens at {@code at} into {@code text}; returns the index after its closing quote. */
    private static int string(String line, int at, StringBuilder text) {
        for (at++; at < line.length() && line.charAt(at) != '"'; at++) {
            char c = line.charAt(at);
            if (c != '\\' || at + 1 >= line.length()) {
                text.append(c);
                continue;
            }
            char escaped = line.charAt(++at);
            if (escaped == 'u' && at + 4 < line.length()) {
                text.append((char) Integer.parseInt(line.substring(at + 1, at + 5), 16));
                at += 4;
            } else {
                text.append(escaped == 'n' ? '\n' : escaped == 't' ? '\t' : escaped == 'r' ? '\r' : escaped);
            }
        }
        return at + 1;
    }
}
