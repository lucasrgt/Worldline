package org.lazuria.playtest;

/**
 * A block by its key, such as {@code examplemod:ruby_block}. A mod's key is looked up when the block is
 * used, among the blocks the loaded mods named, so a spec can name one before any game runs.
 */
final class NamedBlock implements BlockType {
    private final String key;

    NamedBlock(String key) { this.key = key; }

    @Override public String key() { return key; }

    @Override public int legacyId() {
        GameContext game = GameContext.active();
        if (game == null) SemanticSelectors.require(key, SemanticSelector.Kind.BLOCK);
        return game.modSelector(key, SemanticSelector.Kind.BLOCK).legacyId();
    }

    @Override public boolean equals(Object other) {
        return other instanceof NamedBlock && ((NamedBlock) other).key.equals(key);
    }
    @Override public int hashCode() { return key.hashCode(); }
    @Override public String toString() { return key; }
}
