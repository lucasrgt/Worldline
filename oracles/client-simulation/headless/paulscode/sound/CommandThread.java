package paulscode.sound;

/** Headless command thread stub without wall-clock sleeps or worker threads. */
public class CommandThread extends SimpleThread {
  protected SoundSystem soundSystem;

  public CommandThread(SoundSystem s) {
    this.soundSystem = s;
  }
}
