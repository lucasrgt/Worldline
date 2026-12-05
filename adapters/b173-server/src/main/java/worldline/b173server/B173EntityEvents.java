package worldline.b173server;

import java.io.DataInputStream;
import java.io.IOException;

/** Single reader for Packet38 and Packet29 shared by combat, items, mobs, objects and paintings. */
final class B173EntityEvents {
    private final B173CombatTracker combat;
    private final B173DroppedItemTracker dropped;
    private final B173MobTracker mobs;
    private final B173PaintingTracker paintings;
    private final B173ObjectTracker objects;
    B173EntityEvents(B173CombatTracker combat, B173DroppedItemTracker dropped, B173MobTracker mobs,
            B173PaintingTracker paintings, B173ObjectTracker objects) {
        this.combat = combat; this.dropped = dropped; this.mobs = mobs;
        this.paintings = paintings; this.objects = objects;
    }
    void status(DataInputStream input) throws IOException {
        int entity = input.readInt(), status = input.readByte();
        combat.status(entity, status); mobs.status(entity, status);
    }
    void destroy(DataInputStream input) throws IOException {
        int entity = input.readInt(); dropped.destroy(entity);
        mobs.destroy(entity); paintings.destroy(entity); objects.destroy(entity);
    }
}
