package paulscode.sound;

import java.net.URL;
import javax.sound.sampled.AudioFormat;

/** Headless interface matching {@code paulscode.sound.ICodec}. */
public interface ICodec {
  void reverseByteOrder(boolean b);
  boolean initialize(URL url);
  boolean initialized();
  SoundBuffer read();
  SoundBuffer readAll();
  boolean endOfStream();
  void cleanup();
  AudioFormat getAudioFormat();
}
