package paulscode.sound.codecs;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;
import javax.sound.sampled.AudioFormat;
import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;

/** Null Ogg Vorbis codec matching {@code paulscode.sound.codecs.CodecJOrbis} for {@code CodecMus}. */
public class CodecJOrbis implements ICodec {
  protected URL url;
  protected URLConnection urlConnection;
  private boolean initializedFlag;

  @Override
  public void reverseByteOrder(boolean b) {}

  @Override
  public boolean initialize(URL u) {
    this.url = u;
    this.initializedFlag = u != null;
    return this.initializedFlag;
  }

  protected InputStream openInputStream() throws IOException {
    return urlConnection == null ? null : urlConnection.getInputStream();
  }

  @Override
  public boolean initialized() { return initializedFlag; }

  @Override
  public SoundBuffer read() { return null; }

  @Override
  public SoundBuffer readAll() { return null; }

  @Override
  public boolean endOfStream() { return true; }

  @Override
  public void cleanup() { initializedFlag = false; }

  @Override
  public AudioFormat getAudioFormat() { return null; }
}
