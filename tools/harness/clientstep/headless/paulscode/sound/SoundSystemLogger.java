package paulscode.sound;

/** Silent logger stub matching {@code paulscode.sound.SoundSystemLogger}. */
public class SoundSystemLogger {
  public void message(String message, int indent) {
  }

  public void importantMessage(String message, int indent) {
  }

  public boolean errorCheck(boolean error, String classname, String message, int indent) {
    return error;
  }

  public void errorMessage(String classname, String message, int indent) {
  }

  public void printStackTrace(Exception e, int indent) {
  }

  public void printExceptionMessage(Exception e, int indent) {
  }
}
