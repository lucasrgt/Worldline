/** Fixture mod built for a newer Java, using the official stone id and an optional dependency. */
public class mod_PdGamma extends BaseMod {
    public mod_PdGamma() {
        if (ModLoader.isModLoaded("mod_PdMissing")) {
            new PdGammaBlock(1);
        }
    }

    @Override
    public String Version() {
        return "1";
    }
}

class PdGammaBlock extends na {
    PdGammaBlock(int id) {
        super(id);
    }
}
