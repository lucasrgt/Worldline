/** A stand-in game loop for the phase clock test: two roots per tick, one timed method and one timed call site. */
public final class LabRoot {
    static long sink;

    static void spin(long micros) {
        long end = System.nanoTime() + micros * 1000;
        long x = 7;
        while (System.nanoTime() < end)
            x = x * 6364136223846793005L + 1442695040888963407L;
        sink ^= micros;
    }

    static void slow() {
        spin(3000);
    }

    static void tickWorld() {
        spin(1000);
        slow();
    }

    static void tickTail() {
        spin(1000);
    }

    public static void main(String[] args) {
        for (int tick = 0; tick < 25; tick++) {
            tickWorld();
            tickTail();
        }
        System.out.println("sink " + sink);
    }
}
