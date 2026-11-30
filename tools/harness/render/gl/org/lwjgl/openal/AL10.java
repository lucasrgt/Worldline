package org.lwjgl.openal;

import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;

/** Minimal OpenAL AL10 link stubs for headless sound-disabled execution. */
public final class AL10 {
  public static final int AL_NO_ERROR = 0;

  private AL10() {
  }

  public static int alGetError() { return AL_NO_ERROR; }
  public static int alGetSourcei(int source, int pname) { return 0; }
  public static void alGenBuffers(IntBuffer buffers) {}
  public static void alDeleteBuffers(IntBuffer buffers) {}
  public static void alBufferData(int buffer, int format, ByteBuffer data, int freq) {}
  public static void alGenSources(IntBuffer sources) {}
  public static void alDeleteSources(IntBuffer sources) {}
  public static void alListener(int pname, FloatBuffer value) {}
  public static void alListenerf(int pname, float value) {}
  public static void alSource(int source, int pname, FloatBuffer values) {}
  public static void alSourcef(int source, int pname, float value) {}
  public static void alSourcei(int source, int pname, int value) {}
  public static void alSourcePlay(int source) {}
  public static void alSourcePause(int source) {}
  public static void alSourceStop(int source) {}
  public static void alSourceStop(IntBuffer sources) {}
  public static void alSourceRewind(int source) {}
  public static void alSourceQueueBuffers(int source, IntBuffer buffers) {}
  public static void alSourceUnqueueBuffers(int source, IntBuffer buffers) {}
}
