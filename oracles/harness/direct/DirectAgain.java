package worldline.direct;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** One class of the game loaded a second time, as at a first start, and the text it reads from any file. */
final class DirectAgain extends ClassLoader {
  private final Class<?> first;
  private final String text;

  private DirectAgain(Class<?> first, String text) {
    super(first.getClassLoader());
    this.first = first;
    this.text = text;
  }

  static Class<?> load(Class<?> first, String text) {
    try {
      return Class.forName(first.getName(), true, new DirectAgain(first, text));
    } catch (ClassNotFoundException absent) {
      throw new IllegalStateException(absent);
    }
  }

  @Override
  protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
    if (!name.equals(first.getName()))
      return super.loadClass(name, resolve);
    Class<?> made = findLoadedClass(name);
    if (made != null)
      return made;
    try (InputStream in = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
      ByteArrayOutputStream code = new ByteArrayOutputStream();
      byte[] part = new byte[8192];
      for (int read = in.read(part); read >= 0; read = in.read(part))
        code.write(part, 0, read);
      return defineClass(name, code.toByteArray(), 0, code.size(), first.getProtectionDomain());
    } catch (IOException error) {
      throw new ClassNotFoundException(name, error);
    }
  }

  @Override
  public InputStream getResourceAsStream(String name) {
    return text == null ? super.getResourceAsStream(name)
        : new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
  }
}
