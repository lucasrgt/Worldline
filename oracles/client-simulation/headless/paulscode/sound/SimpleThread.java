package paulscode.sound;

/** Headless thread stub that never spawns a background OS thread. */
public class SimpleThread {
  public void cleanup() {}
  public void start() {}
  public void interrupt() {}
  public boolean alive() { return false; }
  public void kill() {}
}
