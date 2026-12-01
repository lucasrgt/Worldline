import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Single SHA-256 helper for harness code. New copies are rejected by DuplicatePatternCheck. */
public final class HexDigest {
    private HexDigest() { }

    public static void main(String[] arguments) throws Exception {
        if (arguments.length == 2 && "--sha256-text".equals(arguments[0])) {
            System.out.println(sha256Hex(arguments[1].getBytes(StandardCharsets.UTF_8)));
            return;
        }
        if (arguments.length == 2 && "--sha256-file".equals(arguments[0])) {
            System.out.println(sha256File(Path.of(arguments[1])));
            return;
        }
        throw new IllegalArgumentException("usage: HexDigest --sha256-text VALUE | --sha256-file PATH");
    }

    public static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 is unavailable", error);
        }
    }

    public static String hex(byte[] digest) {
        return HexFormat.of().formatHex(digest);
    }

    public static String sha256Hex(byte[] payload) throws Exception {
        if (payload == null) throw new IllegalArgumentException("null digest payload");
        return hex(sha256().digest(payload));
    }

    public static String sha256File(Path path) throws IOException {
        MessageDigest digest = sha256();
        byte[] buffer = new byte[65536];
        try (InputStream in = Files.newInputStream(path)) {
            int read;
            while ((read = in.read(buffer)) >= 0) {
                digest.update(buffer, 0, read);
            }
        }
        return hex(digest.digest());
    }

    static void selfTest() throws Exception {
        require(java.lang.reflect.Modifier.isPublic(
                HexDigest.class.getDeclaredMethod("sha256").getModifiers())
                && java.lang.reflect.Modifier.isPublic(
                HexDigest.class.getDeclaredMethod("hex", byte[].class).getModifiers()),
                "source-file launchers require public digest methods across class loaders");
        String empty = sha256Hex(new byte[0]);
        String abc = sha256Hex("abc".getBytes(StandardCharsets.UTF_8));
        require(empty.equals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"),
                "SHA-256 empty-vector drift");
        require(abc.equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),
                "SHA-256 abc-vector drift");
        System.out.println("  hex digest self-test: passed");
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }
}
