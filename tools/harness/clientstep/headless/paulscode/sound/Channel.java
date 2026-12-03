package paulscode.sound;

import java.util.LinkedList;
import javax.sound.sampled.AudioFormat;

/** Null audio channel matching {@code paulscode.sound.Channel}. */
public class Channel {
  protected Class<?> libraryType = Library.class;
  public int channelType;
  public Source attachedSource;

  public Channel(int type) {
    this.channelType = type;
  }

  public void cleanup() {
    attachedSource = null;
  }

  public boolean preLoadBuffers(LinkedList<byte[]> bufferList) { return true; }
  public boolean queueBuffer(byte[] buffer) { return true; }
  public int feedRawAudioData(byte[] buffer) { return 0; }
  public int buffersProcessed() { return 0; }
  public float millisecondsPlayed() { return -1.0F; }
  public boolean processBuffer() { return false; }
  public void setAudioFormat(AudioFormat audioFormat) {}
  public void flush() {}
  public void close() {}
  public void play() {}
  public void pause() {}
  public void stop() {}
  public void rewind() {}

  public boolean playing() {
    return attachedSource != null && attachedSource.playing();
  }
}
