/** First-party loader stand-in for the mod base class. */
public abstract class BaseMod {
    public abstract String Version();

    public void OnTickInGame(net.minecraft.server.MinecraftServer server) {
    }
}
