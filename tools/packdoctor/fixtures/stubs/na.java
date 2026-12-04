/** First-party stand-in for the Beta server's block root, so fixtures compile without the official JAR. */
public class na {
    public static final na[] list = new na[256];
    public static final na stone = new na(1);

    public na(int id) {
        list[id] = this;
    }
}
