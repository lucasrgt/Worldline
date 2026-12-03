package paulscode.sound.codecs;

import java.net.URL;
import javax.sound.sampled.AudioFormat;
import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;

/** Null WAV codec matching {@code paulscode.sound.codecs.CodecWav}. */
public class CodecWav implements ICodec {
  private boolean initializedFlag;

  @Override
  public void reverseByteOrder(boolean b) {}

  @Override
  public boolean initialize(URL u) {
    this.initializedFlag = u != null;
    return this.initializedFlag;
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
