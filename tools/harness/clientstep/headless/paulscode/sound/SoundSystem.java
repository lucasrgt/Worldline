package paulscode.sound;

import java.net.URL;
import java.util.List;
import java.util.Random;

/** Headless null SoundSystem matching {@code paulscode.sound.SoundSystem} without threads or audio I/O. */
public class SoundSystem {
  private static final Object INIT_LOCK = new Object();
  private static SoundSystemException lastException;
  private static boolean initializedFlag;
  private static Class<?> currentLib;

  protected SoundSystemLogger logger = SoundSystemConfig.getLogger();
  protected Library soundLibrary;
  protected List<CommandObject> commandQueue;
  protected CommandThread commandThread;
  public Random randomNumberGenerator = new Random(0L);
  protected String className = "SoundSystem";

  public SoundSystem() {
    for (Class<?> libClass : SoundSystemConfig.getLibraries()) {
      try {
        initDirect(libClass);
        return;
      } catch (SoundSystemException ignored) {
      }
    }
    try {
      initDirect(Library.class);
    } catch (SoundSystemException error) {
      setException(error);
    }
  }

  public SoundSystem(Class<?> libraryClass) throws SoundSystemException {
    initDirect(libraryClass);
  }

  protected void linkDefaultLibrariesAndCodecs() {
  }

  protected void init(Class<?> libraryClass) throws SoundSystemException {
    initDirect(libraryClass);
  }

  private void initDirect(Class<?> libraryClass) throws SoundSystemException {
    if (libraryClass == null || !SoundSystemConfig.libraryCompatible(libraryClass)) {
      throw new SoundSystemException("Incompatible sound library", SoundSystemException.LIBRARY_TYPE);
    }
    try {
      Library lib = (Library) libraryClass.getConstructor().newInstance();
      lib.init();
      synchronized (INIT_LOCK) {
        soundLibrary = lib;
        currentLib = libraryClass;
        initializedFlag = true;
      }
    } catch (SoundSystemException error) {
      throw error;
    } catch (Throwable error) {
      throw new SoundSystemException(error.getMessage(), SoundSystemException.LIBRARY_NULL);
    }
  }

  public void cleanup() {
    HeadlessAudio.recordCleanup();
    if (soundLibrary != null) {
      soundLibrary.cleanup();
      soundLibrary = null;
    }
    synchronized (INIT_LOCK) {
      initializedFlag = false;
    }
  }

  public void interruptCommandThread() {}
  public void loadSound(String filename) {}
  public void loadSound(URL url, String identifier) {}
  public void unloadSound(String filename) {
    if (soundLibrary != null) soundLibrary.unloadSound(filename);
  }

  public void backgroundMusic(String sourcename, String filename, boolean toLoop) {
    create("backgroundMusic", false, true, toLoop, sourcename,
        new FilenameURL(filename), 0.0F, 0.0F, 0.0F, SoundSystemConfig.ATTENUATION_NONE, 0.0F);
  }

  public void backgroundMusic(String sourcename, URL url, String identifier, boolean toLoop) {
    create("backgroundMusic", false, true, toLoop, sourcename,
        new FilenameURL(url, identifier), 0.0F, 0.0F, 0.0F, SoundSystemConfig.ATTENUATION_NONE, 0.0F);
  }

  public void newSource(boolean priority, String sourcename, String filename, boolean toLoop,
      float x, float y, float z, int attmodel, float distOrRoll) {
    create("newSource", priority, false, toLoop, sourcename,
        new FilenameURL(filename), x, y, z, attmodel, distOrRoll);
  }

  public void newSource(boolean priority, String sourcename, URL url, String identifier,
      boolean toLoop, float x, float y, float z, int attmodel, float distOrRoll) {
    create("newSource", priority, false, toLoop, sourcename,
        new FilenameURL(url, identifier), x, y, z, attmodel, distOrRoll);
  }

  public void newStreamingSource(boolean priority, String sourcename, String filename,
      boolean toLoop, float x, float y, float z, int attmodel, float distOrRoll) {
    create("newStreamingSource", priority, true, toLoop, sourcename,
        new FilenameURL(filename), x, y, z, attmodel, distOrRoll);
  }

  public void newStreamingSource(boolean priority, String sourcename, URL url, String identifier,
      boolean toLoop, float x, float y, float z, int attmodel, float distOrRoll) {
    create("newStreamingSource", priority, true, toLoop, sourcename,
        new FilenameURL(url, identifier), x, y, z, attmodel, distOrRoll);
  }

  public String quickPlay(boolean priority, String filename, boolean toLoop,
      float x, float y, float z, int attmodel, float distOrRoll) {
    return quick("quickPlay", priority, false, toLoop, new FilenameURL(filename), x, y, z, attmodel, distOrRoll);
  }

  public String quickPlay(boolean priority, URL url, String identifier, boolean toLoop,
      float x, float y, float z, int attmodel, float distOrRoll) {
    return quick("quickPlay", priority, false, toLoop,
        new FilenameURL(url, identifier), x, y, z, attmodel, distOrRoll);
  }

  public String quickStream(boolean priority, String filename, boolean toLoop,
      float x, float y, float z, int attmodel, float distOrRoll) {
    return quick("quickStream", priority, true, toLoop, new FilenameURL(filename), x, y, z, attmodel, distOrRoll);
  }

  public String quickStream(boolean priority, URL url, String identifier, boolean toLoop,
      float x, float y, float z, int attmodel, float distOrRoll) {
    return quick("quickStream", priority, true, toLoop,
        new FilenameURL(url, identifier), x, y, z, attmodel, distOrRoll);
  }

  private void create(String op, boolean priority, boolean toStream, boolean toLoop,
      String sourcename, FilenameURL fu, float x, float y, float z, int att, float dist) {
    if (soundLibrary != null) {
      soundLibrary.newSource(priority, toStream, toLoop, sourcename, fu, x, y, z, att, dist);
    }
    HeadlessAudio.recordSource(op, priority, sourcename, fu.getFilename(), toLoop, x, y, z, att, dist);
  }

  private String quick(String op, boolean priority, boolean toStream, boolean toLoop,
      FilenameURL fu, float x, float y, float z, int att, float dist) {
    String sourcename = "quick_" + fu.getFilename();
    if (soundLibrary != null) {
      soundLibrary.quickPlay(priority, toStream, toLoop, sourcename, fu, x, y, z, att, dist, true);
    }
    HeadlessAudio.recordSource(op, priority, sourcename, fu.getFilename(), toLoop, x, y, z, att, dist);
    HeadlessAudio.recordAction("play", sourcename);
    return sourcename;
  }

  public void setPosition(String sourcename, float x, float y, float z) {
    if (soundLibrary != null) soundLibrary.setPosition(sourcename, x, y, z);
    HeadlessAudio.recordPosition(sourcename, x, y, z);
  }

  public void setVolume(String sourcename, float value) {
    if (soundLibrary != null) soundLibrary.setVolume(sourcename, value);
    HeadlessAudio.recordFloat("setVolume", sourcename, value);
  }

  public float getVolume(String sourcename) {
    return soundLibrary == null ? 0.0F : soundLibrary.getVolume(sourcename);
  }

  public void setPitch(String sourcename, float value) {
    if (soundLibrary != null) soundLibrary.setPitch(sourcename, value);
    HeadlessAudio.recordFloat("setPitch", sourcename, value);
  }

  public float getPitch(String sourcename) {
    return soundLibrary == null ? 1.0F : soundLibrary.getPitch(sourcename);
  }

  public void setPriority(String sourcename, boolean priority) {
    if (soundLibrary != null) soundLibrary.setPriority(sourcename, priority);
    HeadlessAudio.recordFlag("setPriority", sourcename, priority);
  }

  public void setLooping(String sourcename, boolean toLoop) {
    if (soundLibrary != null) soundLibrary.setLooping(sourcename, toLoop);
    HeadlessAudio.recordFlag("setLooping", sourcename, toLoop);
  }

  public void setAttenuation(String sourcename, int model) {
    if (soundLibrary != null) soundLibrary.setAttenuation(sourcename, model);
    HeadlessAudio.recordInt("setAttenuation", sourcename, model);
  }

  public void setDistOrRoll(String sourcename, float dr) {
    if (soundLibrary != null) soundLibrary.setDistOrRoll(sourcename, dr);
    HeadlessAudio.recordFloat("setDistOrRoll", sourcename, dr);
  }

  public void play(String sourcename) {
    if (soundLibrary != null) soundLibrary.play(sourcename);
    HeadlessAudio.recordAction("play", sourcename);
  }

  public void pause(String sourcename) {
    if (soundLibrary != null) soundLibrary.pause(sourcename);
    HeadlessAudio.recordAction("pause", sourcename);
  }

  public void stop(String sourcename) {
    if (soundLibrary != null) soundLibrary.stop(sourcename);
    HeadlessAudio.recordAction("stop", sourcename);
  }

  public void rewind(String sourcename) {
    if (soundLibrary != null) soundLibrary.rewind(sourcename);
    HeadlessAudio.recordAction("rewind", sourcename);
  }

  public void removeSource(String sourcename) {
    if (soundLibrary != null) soundLibrary.removeSource(sourcename);
    HeadlessAudio.recordAction("removeSource", sourcename);
  }

  public void setListenerPosition(float x, float y, float z) {
    if (soundLibrary != null) soundLibrary.setListenerPosition(x, y, z);
    HeadlessAudio.recordListenerPosition(x, y, z);
  }

  public void setListenerOrientation(float lx, float ly, float lz, float ux, float uy, float uz) {
    if (soundLibrary != null) soundLibrary.setListenerOrientation(lx, ly, lz, ux, uy, uz);
    HeadlessAudio.recordListenerOrientation(lx, ly, lz, ux, uy, uz);
  }

  public void setMasterVolume(float value) {
    if (soundLibrary != null) soundLibrary.setMasterVolume(value);
    HeadlessAudio.recordFloat("setMasterVolume", "-", value);
  }

  public float getMasterVolume() {
    return SoundSystemConfig.getMasterGain();
  }

  public ListenerData getListenerData() {
    return soundLibrary == null ? null : soundLibrary.getListenerData();
  }

  public boolean playing(String sourcename) {
    if (soundLibrary == null || sourcename == null) {
      return false;
    }
    Source s = soundLibrary.getSource(sourcename);
    return s != null && s.playing();
  }

  public boolean playing() {
    if (soundLibrary == null) {
      return false;
    }
    for (Source s : soundLibrary.getSources().values()) {
      if (s.playing()) {
        return true;
      }
    }
    return false;
  }

  public static boolean libraryCompatible(Class<?> libraryClass) {
    return SoundSystemConfig.libraryCompatible(libraryClass);
  }

  public static Class<?> currentLibrary() {
    synchronized (INIT_LOCK) { return currentLib; }
  }

  public static boolean initialized() {
    synchronized (INIT_LOCK) { return initializedFlag; }
  }

  public static SoundSystemException getLastException() {
    synchronized (INIT_LOCK) { return lastException; }
  }

  public static void setException(SoundSystemException e) {
    synchronized (INIT_LOCK) { lastException = e; }
  }
}
