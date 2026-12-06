package paulscode.sound;

import javax.sound.sampled.AudioFormat;

/** Headless stub matching {@code paulscode.sound.SoundBuffer}. */
public class SoundBuffer {
  public byte[] audioData;
  public AudioFormat audioFormat;

  public SoundBuffer(byte[] audioData, AudioFormat audioFormat) {
    this.audioData = audioData;
    this.audioFormat = audioFormat;
  }

  public void cleanup() {
    audioData = null;
    audioFormat = null;
  }

  public void trimData(int maxLength) {
    if (audioData != null && maxLength >= 0 && maxLength < audioData.length) {
      byte[] trimmed = new byte[maxLength];
      System.arraycopy(audioData, 0, trimmed, 0, maxLength);
      audioData = trimmed;
    }
  }
}
