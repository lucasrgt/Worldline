package worldline.probe.examplemod;

import net.minecraft.src.Item;

/**
 * examplemod:ruby: a gem item. It ships no icon: it draws the vanilla item icon at column
 * {@link #ICON_COLUMN}, row {@link #ICON_ROW}, the icon the vanilla diamond draws.
 */
final class Ruby extends Item {
    static final int ICON_COLUMN = 7;
    static final int ICON_ROW = 3;

    /** {@code id} is the item id, 256 or more. */
    Ruby(int id) {
        super(id - 256);
        setIconCoord(ICON_COLUMN, ICON_ROW);
        setItemName("ruby");
    }
}
