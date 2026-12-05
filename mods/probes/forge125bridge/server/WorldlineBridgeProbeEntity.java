/**
 * Probe entity with deterministic motion: gravity, drag and block collision through the game's
 * own {@code moveEntity}, no random numbers. It removes itself after 60 ticks.
 *
 * <p>1.2.5 server names: tv Entity, ge World, ph NBTTagCompound.
 */
public final class WorldlineBridgeProbeEntity extends tv {
    public static final int LIFETIME = 60;
    public int age;

    public WorldlineBridgeProbeEntity(ge world) {
        super(world);
        b(0.5F, 0.5F); // setSize
    }

    @Override
    protected void b() { // entityInit
    }

    @Override
    public void F_() { // onUpdate
        bL = bm; // prevPosX = posX
        bM = bn;
        bN = bo;
        bq -= 0.04D;
        a(bp, bq, br); // moveEntity
        bp *= 0.98D;
        bq *= 0.98D;
        br *= 0.98D;
        if (bx) { // onGround
            bp *= 0.7D;
            br *= 0.7D;
            bq *= -0.5D;
        }
        if (++age >= LIFETIME) {
            X(); // setDead
        }
    }

    @Override
    protected void a(ph tag) { // readEntityFromNBT
        age = tag.f("WlAge");
    }

    @Override
    protected void b(ph tag) { // writeEntityToNBT
        tag.a("WlAge", age);
    }
}
