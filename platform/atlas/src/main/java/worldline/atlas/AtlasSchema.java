package worldline.atlas;

import java.util.regex.Pattern;

/** Stable identifiers and artifact scope for WORLDLINE-ATLAS/1 records. */
public final class AtlasSchema {
    public static final String HEADER = "WORLDLINE-ATLAS/1";
    public static final String STORE = "WORLDLINE-ATLAS-STORE/1";
    public static final String SCOPE = "b1.7.3";
    public static final String SCOPE_125 = "1.2.5";
    public static final String CLIENT = "minecraft-b1.7.3-client";
    public static final String SERVER = "minecraft-b1.7.3-server";
    public static final String WORLDLINE = "worldline";
    static final Pattern ID = Pattern.compile(
            "atlas\\.(role|boundary|invariant|experiment|scenario|claim|subsystem|coverage-unit|"
            + "hypothesis|field|loader|api|mapping-set|namespace|ecosystem-claim|case|code|"
            + "capability)\\."
            + "[A-Za-z0-9][A-Za-z0-9_.-]*");
    static final Pattern HEX = Pattern.compile("[a-f0-9]{64}");
    static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");

    private AtlasSchema() {}

    public static String requireId(String id) {
        if (id == null || !ID.matcher(id).matches()) throw new IllegalArgumentException("id");
        AtlasKind.ofId(id);
        return id;
    }

    /** The official artifact of {@code side}, client or server, in {@code game}. */
    static String artifact(String game, String side) { return "minecraft-" + game + "-" + side; }

    static boolean scope(String value) { return SCOPE.equals(value) || SCOPE_125.equals(value); }

    /** {@code value} with every character an ID cannot hold replaced. */
    static String token(String value) {
        return value.replace('/', '.').replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    public static boolean shaToken(String value) {
        return value != null && HEX.matcher(value).matches();
    }
}
