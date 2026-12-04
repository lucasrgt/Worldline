package paulscode.sound;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sound.sampled.AudioFormat;

/** Synchronous null audio library matching {@code paulscode.sound.Library}. */
public class Library {
  protected ListenerData listener = new ListenerData();
  protected HashMap<String, SoundBuffer> bufferMap = new LinkedHashMap<String, SoundBuffer>();
  protected HashMap<String, Source> sourceMap = new LinkedHashMap<String, Source>();
  protected List<Channel> streamingChannels = new ArrayList<Channel>();
  protected List<Channel> normalChannels = new ArrayList<Channel>();
  protected StreamThread streamThread = new StreamThread();

  public void init() throws SoundSystemException {
    listener = new ListenerData();
  }

  public void cleanup() {
    for (Source source : sourceMap.values()) {
      source.cleanup();
    }
    sourceMap.clear();
    bufferMap.clear();
  }

  public static boolean libraryCompatible() {
    return true;
  }

  protected Channel createChannel(int type) {
    return new Channel(type);
  }

  public boolean loadSound(FilenameURL filenameURL) {
    return filenameURL != null;
  }

  public void unloadSound(String filename) {
    if (filename != null) {
      bufferMap.remove(filename);
    }
  }

  public void rawDataStream(AudioFormat audioFormat, boolean priority, String sourcename,
      float x, float y, float z, int attModel, float distOrRoll) {
    putSource(new Source(priority, true, false, sourcename, null, null, x, y, z, attModel, distOrRoll, false));
  }

  public void newSource(boolean priority, boolean toStream, boolean toLoop, String sourcename,
      FilenameURL filenameURL, float x, float y, float z, int attModel, float distOrRoll) {
    putSource(new Source(priority, toStream, toLoop, sourcename, filenameURL, null,
        x, y, z, attModel, distOrRoll, false));
  }

  public void quickPlay(boolean priority, boolean toStream, boolean toLoop, String sourcename,
      FilenameURL filenameURL, float x, float y, float z, int attModel, float distOrRoll, boolean temporary) {
    Source source = new Source(priority, toStream, toLoop, sourcename, filenameURL, null,
        x, y, z, attModel, distOrRoll, temporary);
    putSource(source);
    source.play(createChannel(toStream ? SoundSystemConfig.TYPE_STREAMING : SoundSystemConfig.TYPE_NORMAL));
  }

  private void putSource(Source source) {
    Source prev = sourceMap.put(source.sourcename, source);
    if (prev != null) {
      prev.cleanup();
    }
  }

  public void setTemporary(String sourcename, boolean temporary) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setTemporary(temporary);
    }
  }

  public void setPosition(String sourcename, float x, float y, float z) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setPosition(x, y, z);
    }
  }

  public void setPriority(String sourcename, boolean priority) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setPriority(priority);
    }
  }

  public void setLooping(String sourcename, boolean toLoop) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setLooping(toLoop);
    }
  }

  public void setAttenuation(String sourcename, int model) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setAttenuation(model);
    }
  }

  public void setDistOrRoll(String sourcename, float dr) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setDistOrRoll(dr);
    }
  }

  public void play(String sourcename) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      play(s);
    }
  }

  public void play(Source source) {
    if (source != null) {
      source.play(createChannel(source.toStream
          ? SoundSystemConfig.TYPE_STREAMING : SoundSystemConfig.TYPE_NORMAL));
    }
  }

  public void stop(String sourcename) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.stop();
    }
  }

  public void pause(String sourcename) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.pause();
    }
  }

  public void rewind(String sourcename) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.rewind();
    }
  }

  public void setMasterVolume(float value) {
    SoundSystemConfig.setMasterGain(value);
  }

  public void setVolume(String sourcename, float value) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.sourceVolume = value;
    }
  }

  public float getVolume(String sourcename) {
    Source s = sourceMap.get(sourcename);
    return s == null ? 0.0F : s.sourceVolume;
  }

  public void setPitch(String sourcename, float value) {
    Source s = sourceMap.get(sourcename);
    if (s != null) {
      s.setPitch(value);
    }
  }

  public float getPitch(String sourcename) {
    Source s = sourceMap.get(sourcename);
    return s == null ? 1.0F : s.getPitch();
  }

  public void setListenerPosition(float x, float y, float z) {
    listener.setPosition(x, y, z);
  }

  public void setListenerOrientation(float lx, float ly, float lz, float ux, float uy, float uz) {
    listener.setOrientation(lx, ly, lz, ux, uy, uz);
  }

  public void removeSource(String sourcename) {
    Source prev = sourceMap.remove(sourcename);
    if (prev != null) {
      prev.cleanup();
    }
  }

  public Source getSource(String sourcename) {
    return sourceMap.get(sourcename);
  }

  public HashMap<String, Source> getSources() {
    return sourceMap;
  }

  public ListenerData getListenerData() {
    return listener;
  }

  public void copySources(HashMap<String, Source> srcMap) {
    if (srcMap == null) {
      return;
    }
    sourceMap.clear();
    for (Map.Entry<String, Source> e : srcMap.entrySet()) {
      sourceMap.put(e.getKey(), e.getValue());
    }
  }

  public static String getTitle() { return "No Sound"; }
  public static String getDescription() { return "Silent headless null library"; }
}
