package paulscode.sound;

import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.Locale;
import java.util.Map;

/** Headless stub matching {@code paulscode.sound.SoundSystemConfig}. */
public class SoundSystemConfig {
  public static final Object THREAD_SYNC = new Object();
  public static final int TYPE_NORMAL = 0;
  public static final int TYPE_STREAMING = 1;
  public static final int ATTENUATION_NONE = 0;
  public static final int ATTENUATION_ROLLOFF = 1;
  public static final int ATTENUATION_LINEAR = 2;
  public static final String EXTENSION_MIDI = ".*[mM][iI][dD][iI]?$";
  public static final String PREFIX_URL = "^[hH][tT][tT][pP]://.*";

  private static final LinkedList<Class<?>> LIBRARIES = new LinkedList<Class<?>>();
  private static final Map<String, Class<?>> CODECS = new LinkedHashMap<String, Class<?>>();
  private static SoundSystemLogger logger = new SoundSystemLogger();
  private static int numberNormalChannels = 28;
  private static int numberStreamingChannels = 4;
  private static float masterGain = 1.0F;
  private static int defaultAttenuation = ATTENUATION_ROLLOFF;
  private static float defaultRolloffFactor = 0.03F;
  private static float defaultFadeDistance = 1000.0F;
  private static String soundFilesPackage = "Sounds/";
  private static int streamingBufferSize = 131072;
  private static int numberStreamingBuffers = 3;
  private static int maxFileSize = 268435456;
  private static int fileChunkSize = 1048576;

  public static void addLibrary(Class<?> libraryClass) throws SoundSystemException {
    if (libraryClass == null) {
      throw new SoundSystemException("Parameter null in addLibrary", SoundSystemException.NULL_PARAMETER);
    }
    if (!Library.class.isAssignableFrom(libraryClass)) {
      throw new SoundSystemException("Not a Library subclass", SoundSystemException.CLASS_TYPE_MISMATCH);
    }
    if (!LIBRARIES.contains(libraryClass)) {
      LIBRARIES.add(libraryClass);
    }
  }

  public static void removeLibrary(Class<?> libraryClass) {
    LIBRARIES.remove(libraryClass);
  }

  public static LinkedList<Class<?>> getLibraries() {
    return LIBRARIES;
  }

  public static boolean libraryCompatible(Class<?> libraryClass) {
    if (libraryClass == null || !Library.class.isAssignableFrom(libraryClass)) {
      return false;
    }
    try {
      return (Boolean) libraryClass.getMethod("libraryCompatible").invoke(null);
    } catch (Throwable error) {
      return false;
    }
  }

  public static String getLibraryTitle(Class<?> libraryClass) {
    return "Headless Null Audio";
  }

  public static String getLibraryDescription(Class<?> libraryClass) {
    return "Deterministic headless null audio device";
  }

  public static void setLogger(SoundSystemLogger l) { logger = l; }
  public static SoundSystemLogger getLogger() { return logger; }
  public static synchronized void setNumberNormalChannels(int n) { numberNormalChannels = n; }
  public static synchronized int getNumberNormalChannels() { return numberNormalChannels; }
  public static synchronized void setNumberStreamingChannels(int n) { numberStreamingChannels = n; }
  public static synchronized int getNumberStreamingChannels() { return numberStreamingChannels; }
  public static synchronized void setMasterGain(float v) { masterGain = v; }
  public static synchronized float getMasterGain() { return masterGain; }
  public static synchronized void setDefaultAttenuation(int v) { defaultAttenuation = v; }
  public static synchronized int getDefaultAttenuation() { return defaultAttenuation; }
  public static synchronized void setDefaultRolloff(float v) { defaultRolloffFactor = v; }
  public static synchronized float getDefaultRolloff() { return defaultRolloffFactor; }
  public static synchronized void setDefaultFadeDistance(float v) { defaultFadeDistance = v; }
  public static synchronized float getDefaultFadeDistance() { return defaultFadeDistance; }
  public static synchronized void setSoundFilesPackage(String p) { soundFilesPackage = p; }
  public static synchronized String getSoundFilesPackage() { return soundFilesPackage; }
  public static synchronized void setStreamingBufferSize(int v) { streamingBufferSize = v; }
  public static synchronized int getStreamingBufferSize() { return streamingBufferSize; }
  public static synchronized void setNumberStreamingBuffers(int v) { numberStreamingBuffers = v; }
  public static synchronized int getNumberStreamingBuffers() { return numberStreamingBuffers; }
  public static synchronized void setMaxFileSize(int v) { maxFileSize = v; }
  public static synchronized int getMaxFileSize() { return maxFileSize; }
  public static synchronized void setFileChunkSize(int v) { fileChunkSize = v; }
  public static synchronized int getFileChunkSize() { return fileChunkSize; }

  public static synchronized void setCodec(String extension, Class<?> iCodecClass) throws SoundSystemException {
    if (extension == null || iCodecClass == null || !ICodec.class.isAssignableFrom(iCodecClass)) {
      throw new SoundSystemException("Invalid codec", SoundSystemException.CLASS_TYPE_MISMATCH);
    }
    CODECS.put(extension.toLowerCase(Locale.ROOT), iCodecClass);
  }

  public static synchronized ICodec getCodec(String filename) {
    if (filename == null) {
      return null;
    }
    int dot = filename.lastIndexOf('.');
    String ext = dot >= 0 ? filename.substring(dot + 1).toLowerCase(Locale.ROOT) : "";
    Class<?> cls = CODECS.get(ext);
    if (cls == null) {
      return null;
    }
    try {
      return (ICodec) cls.getConstructor().newInstance();
    } catch (Throwable ignored) {
      return null;
    }
  }

  public static boolean midiCodec() {
    return false;
  }
}
