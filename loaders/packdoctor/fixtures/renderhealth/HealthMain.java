import org.lwjgl.opengl.GL11;

/** Drives 40 frames of HealthFrame and prints what each frame drew; a frame that throws is reported and skipped. */
public final class HealthMain {
    private HealthMain() {
    }

    public static void main(String[] args) {
        for (int frame = 0; frame < 40; frame++) {
            try {
                HealthFrame.render(frame);
            } catch (IllegalStateException error) {
                System.out.println("frame " + frame + " threw " + error.getMessage());
            }
            System.out.println("frame " + frame + " " + GL11.drawn());
        }
    }
}
