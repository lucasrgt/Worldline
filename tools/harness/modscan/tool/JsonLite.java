import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Minimal lenient JSON parser for mod metadata ({@code fabric.mod.json}, {@code mcmod.info},
 * {@code mmc-pack.json}, {@code patches/*.json}, and mixin configs). Tolerates unescaped newlines
 * inside string literals and trailing commas, which appear in real historical mod manifests.
 */
final class JsonLite {
  private final String text;
  private int pos;

  private JsonLite(String text) {
    this.text = text;
  }

  static Object parse(String text) {
    if (text == null || text.isBlank()) {
      return null;
    }
    JsonLite parser = new JsonLite(text);
    parser.skipWs();
    if (parser.pos >= parser.text.length()) {
      return null;
    }
    return parser.readValue();
  }

  @SuppressWarnings("unchecked")
  static Map<String, Object> asObject(Object value) {
    return value instanceof Map<?, ?> map ? (Map<String, Object>) map : null;
  }

  @SuppressWarnings("unchecked")
  static List<Object> asArray(Object value) {
    return value instanceof List<?> list ? (List<Object>) list : null;
  }

  static String asString(Object value) {
    return value == null ? null : value.toString();
  }

  private Object readValue() {
    skipWs();
    if (pos >= text.length()) {
      return null;
    }
    char ch = text.charAt(pos);
    return switch (ch) {
      case '{' -> readObject();
      case '[' -> readArray();
      case '"' -> readString();
      case 't', 'f' -> readBoolean();
      case 'n' -> readNull();
      default -> readNumberOrAtom();
    };
  }

  private Map<String, Object> readObject() {
    Map<String, Object> out = new LinkedHashMap<>();
    pos++;
    while (true) {
      skipWs();
      if (pos >= text.length() || text.charAt(pos) == '}') {
        if (pos < text.length()) pos++;
        return out;
      }
      String key = text.charAt(pos) == '"' ? readString() : readNumberOrAtom().toString();
      skipWs();
      if (pos < text.length() && text.charAt(pos) == ':') {
        pos++;
      }
      Object value = readValue();
      out.put(key, value);
      skipWs();
      if (pos < text.length() && text.charAt(pos) == ',') {
        pos++;
      }
    }
  }

  private List<Object> readArray() {
    List<Object> out = new ArrayList<>();
    pos++;
    while (true) {
      skipWs();
      if (pos >= text.length() || text.charAt(pos) == ']') {
        if (pos < text.length()) pos++;
        return out;
      }
      out.add(readValue());
      skipWs();
      if (pos < text.length() && text.charAt(pos) == ',') {
        pos++;
      }
    }
  }

  private String readString() {
    StringBuilder sb = new StringBuilder();
    pos++;
    while (pos < text.length()) {
      char ch = text.charAt(pos++);
      if (ch == '"') {
        return sb.toString();
      }
      if (ch == '\\' && pos < text.length()) {
        char esc = text.charAt(pos++);
        switch (esc) {
          case '"', '\\', '/' -> sb.append(esc);
          case 'b' -> sb.append('\b');
          case 'f' -> sb.append('\f');
          case 'n' -> sb.append('\n');
          case 'r' -> sb.append('\r');
          case 't' -> sb.append('\t');
          case 'u' -> {
            if (pos + 4 <= text.length()) {
              String hex = text.substring(pos, pos + 4);
              try {
                sb.append((char) Integer.parseInt(hex, 16));
                pos += 4;
              } catch (NumberFormatException ignored) {
                sb.append('u');
              }
            }
          }
          default -> sb.append(esc);
        }
      } else {
        sb.append(ch);
      }
    }
    return sb.toString();
  }

  private Boolean readBoolean() {
    if (text.startsWith("true", pos)) {
      pos += 4;
      return Boolean.TRUE;
    }
    if (text.startsWith("false", pos)) {
      pos += 5;
      return Boolean.FALSE;
    }
    return Boolean.FALSE;
  }

  private Object readNull() {
    if (text.startsWith("null", pos)) {
      pos += 4;
    }
    return null;
  }

  private Object readNumberOrAtom() {
    int start = pos;
    while (pos < text.length()) {
      char ch = text.charAt(pos);
      if (ch == ',' || ch == '}' || ch == ']' || ch == ':' || Character.isWhitespace(ch)) {
        break;
      }
      pos++;
    }
    return text.substring(start, pos);
  }

  private void skipWs() {
    while (pos < text.length()) {
      char ch = text.charAt(pos);
      if (Character.isWhitespace(ch) || ch == '\uFEFF') {
        pos++;
      } else {
        break;
      }
    }
  }
}
