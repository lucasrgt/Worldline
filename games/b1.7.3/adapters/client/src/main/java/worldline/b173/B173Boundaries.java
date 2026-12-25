package worldline.b173;

import java.awt.image.BufferedImage;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.src.Achievement;
import net.minecraft.src.GameSettings;
import net.minecraft.src.MouseHelper;
import net.minecraft.src.RenderEngine;
import net.minecraft.src.StatBase;
import net.minecraft.src.StatFileWriter;
import net.minecraft.src.UnexpectedThrowable;

/** Minimal substitutions for process boundaries that require a desktop or disk. */
final class B173Boundaries {
    private B173Boundaries() {}

    static <T> T allocateWithoutConstructor(Class<T> type) {
        try {
            Class<?> unsafeType = Class.forName("sun.misc.Unsafe");
            Field singleton = unsafeType.getDeclaredField("theUnsafe");
            singleton.setAccessible(true);
            Object unsafe = singleton.get(null);
            Method allocate = unsafeType.getMethod("allocateInstance", Class.class);
            return type.cast(allocate.invoke(unsafe, type));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException("cannot allocate controlled boundary", error);
        }
    }

    static final class Client extends Minecraft {
        /** The window is in front, as Playtest's game() asks; the controlled fixtures leave it behind. */
        boolean windowActive;

        Client() { super(null, null, null, 320, 240, false); }

        /** The game's own steps; the headless Display always reports a window behind others. */
        @Override public void setIngameFocus() {
            if (!windowActive || inGameHasFocus) return;
            inGameHasFocus = true;
            mouseHelper.grabMouseCursor();
            displayGuiScreen(null);
            B173Reflect.setInt(Minecraft.class, "@f:net/minecraft/client/Minecraft:leftClickCounter", this, 10000);
            B173Reflect.setInt(Minecraft.class, "@f:net/minecraft/client/Minecraft:mouseTicksRan", this,
                    B173Reflect.getInt(Minecraft.class, "@f:net/minecraft/client/Minecraft:ticksRan", this) + 10000);
        }

        @Override
        public void displayUnexpectedThrowable(UnexpectedThrowable error) {
            throw new IllegalStateException("vanilla client crashed", error.exception);
        }
    }

    /** A mouse with no window to centre it in. */
    static final class Pointer extends MouseHelper {
        private Pointer() { super(null); }
        @Override public void grabMouseCursor() { deltaX = 0; deltaY = 0; }
        @Override public void ungrabMouseCursor() {}
        @Override public void mouseXYChange() {}
    }

    static final class Textures extends RenderEngine {
        Textures(GameSettings settings) { super(null, settings); }
        @Override public int getTexture(String name) { return 0; }
        @Override public int allocateAndSetupTexture(BufferedImage image) { return 0; }
        @Override public void updateDynamicTextures() {}
    }

    static final class Statistics extends StatFileWriter {
        private Statistics() { super(null, (File) null); }
        @Override public void func_27178_d() {}
        @Override public void syncStats() {}
        @Override public void func_27175_b() {}
        @Override public boolean hasAchievementUnlocked(Achievement achievement) { return true; }
        @Override public void readStat(StatBase stat, int amount) {}
    }
}
