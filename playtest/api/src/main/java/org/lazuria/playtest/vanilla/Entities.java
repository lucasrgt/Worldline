package org.lazuria.playtest.vanilla;

import java.util.Locale;
import org.lazuria.playtest.EntityType;
import worldline.api.GameEntity;

/**
 * The vanilla Beta 1.7.3 entities. {@code ctx.spawn} takes those a world can hold on their own: not the
 * player, a painting, a falling block, a fireball, a fish hook or lightning. Items have
 * {@code ctx.spawnItem}.
 */
public enum Entities implements EntityType {
    PLAYER("player"), PIG("pig"), COW("cow"), SHEEP("sheep"), CHICKEN("chicken"), SQUID("squid"), WOLF("wolf"),
    ZOMBIE("zombie"), SKELETON("skeleton"), CREEPER("creeper"), SPIDER("spider"), SLIME("slime"),
    GHAST("ghast"), ZOMBIE_PIGMAN("pig-zombie"), ITEM("item"), PRIMED_TNT("tnt"),
    FALLING_BLOCK("falling-block"), ARROW("arrow"), SNOWBALL("snowball"), EGG("egg"), FIREBALL("fireball"),
    FISH_HOOK("fish-hook"), BOAT("boat"), MINECART("minecart"), PAINTING("painting"), LIGHTNING("lightning");

    private final String type;

    Entities(String name) { type = "minecraft:" + name; }

    @Override public String key() { return "b1.7.3:" + name().toLowerCase(Locale.ROOT); }
    @Override public String type() { return type; }
    @Override public String toString() { return key(); }

    /**
     * An entity of a mod, by the name the mod registered it with, which the game saves it under:
     * {@code Entities.saved("RubyGolem")}.
     */
    public static EntityType saved(String name) {
        if (name == null || name.isEmpty()) throw new IllegalArgumentException("the entity name is blank");
        return new Saved(name);
    }

    private static final class Saved implements EntityType {
        private final String name;
        Saved(String name) { this.name = name; }
        @Override public String key() { return name; }
        @Override public String type() { return "saved:" + name; }
        @Override public boolean matches(GameEntity entity) {
            return entity != null && name.equals(entity.savedName());
        }
        @Override public String toString() { return name; }
    }
}
