package worldline.direct;

import java.lang.reflect.Field;

/** The words, numbers and texts of a line of {@link DirectCraft}, read from left to right. */
class DirectWords {
  String text;
  int at;

  /** Where a value was read, so that it can be changed. */
  static final class Place {
    Object owner;
    Field field;
    int index;
  }

  /** The game threw this. */
  static final class Thrown extends RuntimeException {
    static final long serialVersionUID = 1;

    Thrown(Throwable cause) {
      super(cause);
    }
  }

  final char peek() {
    return at < text.length() ? text.charAt(at) : 0;
  }

  final boolean skip(char one) {
    boolean here = peek() == one;
    at += here ? 1 : 0;
    return here;
  }

  final void need(char one) {
    if (!skip(one))
      throw new IllegalStateException("no " + one + " before " + text.substring(at) + " in " + text);
  }

  final String word() {
    int start = at;
    while (Character.isJavaIdentifierPart(peek()) && peek() != 0 && (peek() != '$' || at > start) || peek() == '/'
        || peek() == '*')
      at++;
    return text.substring(start, at);
  }

  final Object number() {
    int start = at++;
    while (Character.isDigit(peek()) || peek() == '.' && Character.isDigit(text.charAt(at + 1)) || peek() == 'E'
        || peek() == '-' && text.charAt(at - 1) == 'E')
      at++;
    String digits = text.substring(start, at);
    if (skip('L'))
      return Long.valueOf(digits);
    if (skip('f'))
      return Float.valueOf(digits);
    if (skip('d'))
      return Double.valueOf(digits);
    if (skip('s'))
      return Short.valueOf(digits);
    if (skip('b'))
      return Byte.valueOf(digits);
    if (skip('c'))
      return (char) Integer.parseInt(digits);
    return Integer.valueOf(digits);
  }

  final String quoted() {
    StringBuilder out = new StringBuilder();
    for (at++; peek() != '\''; at++)
      if (peek() == '\\')
        out.append(marked(text.charAt(++at)));
      else
        out.append(peek());
    at++;
    return out.toString();
  }

  /** After a backslash: a space, a new line, a hash, the sign that colours a text, or the letter itself. */
  private static char marked(char one) {
    return one == 's' ? ' ' : one == 'n' ? '\n' : one == 'h' ? '#' : one == 'p' ? '\u00a7' : one;
  }
}
