package worldline.testmodel;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Single SHA-256 hex helper for TestKit 2.0 scenario and trace digests. */
public final class ScenarioHexDigest {
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private ScenarioHexDigest() {
    }

    public static String sha256(String text) {
        if (text == null) {
            throw new NullPointerException("text");
        }
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    public static String sha256(byte[] bytes) {
        if (bytes == null) {
            throw new NullPointerException("bytes");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            char[] out = new char[digest.length * 2];
            for (int index = 0; index < digest.length; index++) {
                int value = digest[index] & 0xff;
                out[index * 2] = HEX[value >>> 4];
                out[index * 2 + 1] = HEX[value & 0x0f];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException("SHA-256 unavailable", error);
        }
    }
}
