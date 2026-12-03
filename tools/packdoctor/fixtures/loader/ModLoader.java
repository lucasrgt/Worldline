/** First-party loader stand-in: the registration entry points the fixtures call. */
public final class ModLoader {
    public static void RegisterEntityID(Class<?> type, String name, int id) {
    }

    public static void RegisterTileEntity(Class<?> type, String name) {
    }

    public static void AddSmelting(int input, Object output) {
    }

    public static boolean isModLoaded(String name) {
        return false;
    }
}
