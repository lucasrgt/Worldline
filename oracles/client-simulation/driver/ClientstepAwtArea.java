package net.minecraft.src;

import java.awt.Component;
import java.awt.HeadlessException;

/**
 * Headless replacement for {@code java.awt.TextArea} in {@link PanelCrashReport} rewritten by
 * {@code ClientstepRewriter}. Fails with {@link HeadlessException} unless {@code awt-seam on}.
 */
public final class ClientstepAwtArea extends Component {
  private static final long serialVersionUID = 1L;
  public final String text;

  public ClientstepAwtArea(String text, int rows, int cols, int scrollbars) {
    if (!ClientstepAwt.enabled()) {
      throw new HeadlessException();
    }
    this.text = text;
    ClientstepAwt.textArea(text, rows, cols, scrollbars);
  }
}
