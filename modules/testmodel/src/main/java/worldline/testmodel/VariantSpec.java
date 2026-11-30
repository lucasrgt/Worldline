package worldline.testmodel;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

/** Immutable game variant: either {@code vanilla} or {@code loader+mod...}. */
public final class VariantSpec {
    public static final String VANILLA_ID = "vanilla";
    private static final Pattern TOKEN = Pattern.compile("[a-z0-9][a-z0-9._-]*");
    private static final VariantSpec VANILLA = new VariantSpec(VANILLA_ID, null,
            Collections.<String>emptyList());

    private final String id;
    private final String loader;
    private final List<String> mods;

    private VariantSpec(String id, String loader, List<String> mods) {
        this.id = id;
        this.loader = loader;
        this.mods = Collections.unmodifiableList(new ArrayList<String>(mods));
    }

    public static VariantSpec vanilla() {
        return VANILLA;
    }

    public static VariantSpec of(String loader, List<String> mods) {
        String cleanLoader = requireToken(loader, "loader");
        if (VANILLA_ID.equals(cleanLoader)) {
            throw new IllegalArgumentException("vanilla cannot declare a loader");
        }
        if (mods == null || mods.isEmpty()) {
            throw new IllegalArgumentException("mod variant requires at least one mod id");
        }
        List<String> sorted = new ArrayList<String>(mods.size());
        for (String mod : mods) {
            String clean = requireToken(mod, "mod");
            if (VANILLA_ID.equals(clean)) {
                throw new IllegalArgumentException("mod id cannot be vanilla");
            }
            if (sorted.contains(clean)) {
                throw new IllegalArgumentException("duplicate mod id: " + clean);
            }
            sorted.add(clean);
        }
        Collections.sort(sorted);
        StringBuilder builder = new StringBuilder(cleanLoader);
        for (String mod : sorted) {
            builder.append('+').append(mod);
        }
        return new VariantSpec(builder.toString(), cleanLoader, sorted);
    }

    public static VariantSpec parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            throw new IllegalArgumentException("variant is blank");
        }
        String trimmed = raw.trim();
        if (VANILLA_ID.equals(trimmed)) {
            return VANILLA;
        }
        String[] parts = trimmed.split("\\+", -1);
        if (parts.length < 2) {
            throw new IllegalArgumentException(
                    "variant must be 'vanilla' or 'loader+mod...': " + raw);
        }
        List<String> mods = new ArrayList<String>(parts.length - 1);
        for (int index = 1; index < parts.length; index++) {
            mods.add(parts[index]);
        }
        return of(parts[0], mods);
    }

    public String id() {
        return id;
    }

    public boolean isVanilla() {
        return loader == null;
    }

    public String loader() {
        return loader;
    }

    public List<String> mods() {
        return mods;
    }

    private static String requireToken(String value, String role) {
        if (value == null || !TOKEN.matcher(value.trim()).matches()) {
            throw new IllegalArgumentException("invalid " + role + " token: " + value);
        }
        return value.trim();
    }

    @Override public boolean equals(Object other) {
        return other instanceof VariantSpec && id.equals(((VariantSpec) other).id);
    }

    @Override public int hashCode() {
        return id.hashCode();
    }

    @Override public String toString() {
        return id;
    }
}
