package paulscode.sound;

/** Headless interface matching {@code paulscode.sound.IStreamListener}. */
public interface IStreamListener {
  void endOfStream(String sourcename, int queueSize);
}
