package paulscode.sound;

import javax.sound.sampled.AudioFormat;

/** Headless null audio source matching {@code paulscode.sound.Source}. */
public class Source {
  protected Class<?> libraryType = Library.class;
  public boolean rawDataStream;
  public AudioFormat rawDataFormat;
  public boolean temporary;
  public boolean priority;
  public boolean toStream;
  public boolean toLoop;
  public boolean toPlay;
  public String sourcename;
  public FilenameURL filenameURL;
  public Vector3D position;
  public int attModel;
  public float distOrRoll;
  public float gain = 1.0F;
  public float sourceVolume = 1.0F;
  protected float pitch = 1.0F;
  public float distanceFromListener;
  public Channel channel;
  protected SoundBuffer soundBuffer;
  protected ICodec codec;
  protected boolean reverseByteOrder;
  public boolean preLoad;
  private boolean activeFlag = true;
  private boolean playingFlag;
  private boolean pausedFlag;
  private boolean stoppedFlag = true;

  public Source(boolean priority, boolean toStream, boolean toLoop, String sourcename,
      FilenameURL filenameURL, SoundBuffer soundBuffer, float x, float y, float z,
      int attModel, float distOrRoll, boolean temporary) {
    this.priority = priority;
    this.toStream = toStream;
    this.toLoop = toLoop;
    this.sourcename = sourcename;
    this.filenameURL = filenameURL;
    this.soundBuffer = soundBuffer;
    this.position = new Vector3D(x, y, z);
    this.attModel = attModel;
    this.distOrRoll = distOrRoll;
    this.temporary = temporary;
  }

  public void cleanup() {
    playingFlag = false;
    pausedFlag = false;
    stoppedFlag = true;
    if (channel != null && channel.attachedSource == this) {
      channel.attachedSource = null;
    }
    channel = null;
  }

  public void setTemporary(boolean tmp) { temporary = tmp; }
  public void setPriority(boolean prio) { priority = prio; }
  public void setLooping(boolean loop) { toLoop = loop; }
  public void setAttenuation(int model) { attModel = model; }
  public void setDistOrRoll(float dr) { distOrRoll = dr; }
  public void setPitch(float value) { pitch = value; }
  public float getPitch() { return pitch; }
  public float getDistanceFromListener() { return distanceFromListener; }

  public void setPosition(float x, float y, float z) {
    position.x = x;
    position.y = y;
    position.z = z;
  }

  public void play(Channel c) {
    channel = c;
    if (c != null) {
      c.attachedSource = this;
    }
    activeFlag = true;
    playingFlag = true;
    pausedFlag = false;
    stoppedFlag = false;
  }

  public void pause() {
    playingFlag = false;
    pausedFlag = true;
    stoppedFlag = false;
  }

  public void stop() {
    playingFlag = false;
    pausedFlag = false;
    stoppedFlag = true;
  }

  public void rewind() {
  }

  public void flush() {
  }

  public void cull() {
    activeFlag = false;
  }

  public void activate() {
    activeFlag = true;
  }

  public boolean active() { return activeFlag; }
  public boolean playing() { return playingFlag; }
  public boolean paused() { return pausedFlag; }
  public boolean stopped() { return stoppedFlag; }
}
