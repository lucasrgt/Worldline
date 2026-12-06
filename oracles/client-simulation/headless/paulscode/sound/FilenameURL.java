package paulscode.sound;

import java.net.URL;

/** Headless stub matching {@code paulscode.sound.FilenameURL}. */
public class FilenameURL {
  private final String filename;
  private final URL url;

  public FilenameURL(URL url, String identifier) {
    this.filename = identifier;
    this.url = url;
  }

  public FilenameURL(String filename) {
    this.filename = filename;
    this.url = null;
  }

  public String getFilename() {
    return filename;
  }

  public URL getURL() {
    return url;
  }
}
