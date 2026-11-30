package worldline.testkit;

import java.util.LinkedHashMap;
import java.util.Map;

/** Field-level token comparison helpers for domain trace lines. */
final class DomainTraceFields {
    private static final String[] LOCKSTEP_ENTITY_COLS = {
            "id", "name", "posX", "posY", "posZ", "motionX", "motionY", "motionZ",
            "yaw", "pitch", "onGround", "isDead", "fallDistance", "fire", "extra", "rng"
    };
    private static final String[] CLIENT_PLAYER_COLS = {
            "kind", "posX", "posY", "posZ", "motionX", "motionY", "motionZ", "yaw", "pitch"
    };

    private DomainTraceFields() {
    }

    static final class FieldDiff {
        final String unitKind;
        final String unit;
        final String field;
        final String expected;
        final String actual;

        FieldDiff(String unitKind, String unit, String field, String expected, String actual) {
            this.unitKind = unitKind;
            this.unit = unit;
            this.field = field;
            this.expected = expected;
            this.actual = actual;
        }
    }

    static FieldDiff diffKeyValues(String unitKind, String unit, String prefix,
            String expectedLine, String actualLine, int startIndex) {
        String[] left = split(expectedLine);
        String[] right = split(actualLine);
        Map<String, String> leftMap = extractKeyValues(left, startIndex);
        Map<String, String> rightMap = extractKeyValues(right, startIndex);
        if (!leftMap.isEmpty() || !rightMap.isEmpty()) {
            for (Map.Entry<String, String> entry : leftMap.entrySet()) {
                String actual = rightMap.get(entry.getKey());
                if (!entry.getValue().equals(actual)) {
                    String name = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                    return new FieldDiff(unitKind, unit, name, entry.getValue(),
                            actual == null ? "<missing>" : actual);
                }
            }
            for (Map.Entry<String, String> entry : rightMap.entrySet()) {
                if (!leftMap.containsKey(entry.getKey())) {
                    String name = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
                    return new FieldDiff(unitKind, unit, name, "<missing>", entry.getValue());
                }
            }
        }
        return diffPositional(unitKind, unit, prefix, left, right, startIndex, null);
    }

    static FieldDiff diffLockstepLine(String unit, String expected, String actual) {
        String[] left = split(expected);
        String[] right = split(actual);
        String tag = left.length > 0 ? left[0] : (right.length > 0 ? right[0] : "line");
        if ("t".equals(tag) || "setup".equals(tag)) {
            return diffKeyValues("tick", unit, "summary", expected, actual, "t".equals(tag) ? 2 : 1);
        }
        if ("d".equals(tag)) {
            return diffKeyValues("tick", unit, "digest", expected, actual, 2);
        }
        if ("p".equals(tag) && left.length >= 2 && right.length >= 2 && left[1].equals(right[1])) {
            return diffKeyValues("tick", unit, "player(" + left[1] + ")", expected, actual, 3);
        }
        if ("b".equals(tag) && sameCoords(left, right)) {
            String field = "block(" + left[1] + "," + left[2] + "," + left[3] + ")";
            return new FieldDiff("tick", unit, field,
                    left[4] + ":" + left[5], right[4] + ":" + right[5]);
        }
        if ("e".equals(tag) && left.length >= 3 && right.length >= 3 && left[1].equals(right[1])) {
            String prefix = "entity(" + left[1] + ":" + left[2] + ")";
            return diffPositional("tick", unit, prefix, left, right, 1, LOCKSTEP_ENTITY_COLS);
        }
        if ("h".equals(tag) && left.length >= 4 && right.length >= 4
                && left[1].equals(right[1]) && left[2].equals(right[2])) {
            return new FieldDiff("chunk", "chunk (" + left[1] + "," + left[2] + ")",
                    "setup.hash", left[3], right[3]);
        }
        if ("w".equals(tag)) {
            return diffKeyValues("tick", unit, "dimension", expected, actual, 2);
        }
        return new FieldDiff("tick", unit, tag, expected, actual);
    }

    static FieldDiff diffClientLine(String unit, String expected, String actual) {
        String[] left = split(expected);
        String[] right = split(actual);
        String tag = left.length > 0 ? left[0] : (right.length > 0 ? right[0] : "line");
        if ("t".equals(tag) || "setup".equals(tag)) {
            return diffKeyValues("tick", unit, "summary", expected, actual, "t".equals(tag) ? 2 : 1);
        }
        if ("p".equals(tag)) {
            int limit = Math.min(CLIENT_PLAYER_COLS.length, Math.min(left.length, right.length));
            for (int index = 1; index < limit; index++) {
                if (!left[index].equals(right[index])) {
                    return new FieldDiff("tick", unit, "player." + CLIENT_PLAYER_COLS[index],
                            left[index], right[index]);
                }
            }
            return diffKeyValues("tick", unit, "player", expected, actual, 9);
        }
        if ("inv".equals(tag)) {
            return diffKeyValues("tick", unit, "inventory", expected, actual, 1);
        }
        if ("d".equals(tag)) {
            return diffKeyValues("tick", unit, "digest", expected, actual, 2);
        }
        if ("b".equals(tag) && sameCoords(left, right)) {
            String field = "block(" + left[1] + "," + left[2] + "," + left[3] + ")";
            return new FieldDiff("tick", unit, field,
                    left[4] + ":" + left[5], right[4] + ":" + right[5]);
        }
        return new FieldDiff("tick", unit, tag, expected, actual);
    }

    static FieldDiff diffTerrainLine(String a, String b) {
        String[] left = split(a);
        String[] right = split(b);
        if (left.length >= 3 && right.length >= 3
                && isInteger(left[0]) && isInteger(left[1])
                && left[0].equals(right[0]) && left[1].equals(right[1])) {
            return diffKeyValues("chunk", "chunk (" + left[0] + "," + left[1] + ")", "", a, b, 2);
        }
        if (left.length >= 2 && isInteger(left[0]) && isInteger(left[1])) {
            return new FieldDiff("chunk", "chunk (" + left[0] + "," + left[1] + ")",
                    "chunk", a, b);
        }
        return diffHeaderLine(a, b);
    }

    static FieldDiff diffSavesLine(String currentFile, String a, String b) {
        String[] left = split(a);
        String[] right = split(b);
        if (left.length >= 2 && "file".equals(left[0]) && right.length >= 2
                && "file".equals(right[0]) && left[1].equals(right[1])) {
            return diffKeyValues("file", left[1], "", a, b, 2);
        }
        if (left.length >= 3 && "chunk".equals(left[0]) && right.length >= 3
                && "chunk".equals(right[0]) && left[1].equals(right[1])
                && left[2].equals(right[2])) {
            String unit = currentFile + " chunk (" + left[1] + "," + left[2] + ")";
            return diffKeyValues("chunk", unit, "", a, b, 3);
        }
        return diffHeaderLine(a, b);
    }

    static FieldDiff diffWireLine(String a, String b) {
        if ((a.startsWith("C2S ") || a.startsWith("S2C "))
                && (b.startsWith("C2S ") || b.startsWith("S2C "))) {
            String[] left = split(a);
            String[] right = split(b);
            if (left.length >= 4 && right.length >= 4
                    && left[0].equals(right[0]) && left[1].equals(right[1])
                    && left[2].equals(right[2]) && left[3].equals(right[3])) {
                String unit = left[0] + " #" + left[1] + " " + left[2] + " " + left[3];
                return diffKeyValues("packet", unit, "", a, b, 4);
            }
            String unit = left.length >= 4
                    ? left[0] + " #" + left[1] + " " + left[2] + " " + left[3] : "packet";
            return new FieldDiff("packet", unit, "packet", a, b);
        }
        return diffHeaderLine(a, b);
    }

    static FieldDiff diffHeaderLine(String a, String b) {
        String[] left = a.split("\\s+", 2);
        String[] right = b.split("\\s+", 2);
        String key = left.length > 0 && !left[0].isEmpty() ? left[0] : "line";
        String expVal = left.length > 1 ? left[1] : a;
        String actVal = right.length > 1 ? right[1] : b;
        return new FieldDiff("header", "header", key, expVal, actVal);
    }

    static boolean isInteger(String token) {
        if (token == null || token.isEmpty()) {
            return false;
        }
        int start = token.charAt(0) == '-' ? 1 : 0;
        if (start == token.length()) {
            return false;
        }
        for (int index = start; index < token.length(); index++) {
            if (!Character.isDigit(token.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private static FieldDiff diffPositional(String unitKind, String unit, String prefix,
            String[] left, String[] right, int startIndex, String[] columnNames) {
        int max = Math.max(left.length, right.length);
        for (int index = startIndex; index < max; index++) {
            String a = index < left.length ? left[index] : "<missing>";
            String b = index < right.length ? right[index] : "<missing>";
            if (!a.equals(b)) {
                String col = columnNames != null && index - startIndex < columnNames.length
                        ? columnNames[index - startIndex] : "col" + index;
                String field = prefix.isEmpty() ? col : prefix + "." + col;
                return new FieldDiff(unitKind, unit, field, a, b);
            }
        }
        return new FieldDiff(unitKind, unit, prefix.isEmpty() ? "line" : prefix,
                String.join(" ", left), String.join(" ", right));
    }

    private static boolean sameCoords(String[] left, String[] right) {
        return left.length >= 6 && right.length >= 6
                && left[1].equals(right[1]) && left[2].equals(right[2])
                && left[3].equals(right[3]);
    }

    private static Map<String, String> extractKeyValues(String[] tokens, int startIndex) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (int index = startIndex; index < tokens.length; index++) {
            int eq = tokens[index].indexOf('=');
            if (eq > 0) {
                values.put(tokens[index].substring(0, eq), tokens[index].substring(eq + 1));
            }
        }
        return values;
    }

    private static String[] split(String line) {
        return line == null || line.isEmpty() ? new String[0] : line.split("\\s+");
    }
}
