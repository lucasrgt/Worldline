/** Fixture mod whose literal block id collides with the alpha fixture. */
public class mod_PdBeta extends BaseMod {
    public mod_PdBeta() {
        new PdBetaBlock();
        ModLoader.RegisterTileEntity(PdBetaBlock.class, "PdAlphaTE");
    }

    @Override
    public String Version() {
        return "1";
    }
}

class PdBetaBlock extends na {
    PdBetaBlock() {
        super(200);
    }
}
