package com.movablecamera.client.world;

import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/** Physical GLFW keys, independent of the display language and the world's display name. */
record WorldKey(int code, int modifiers)
{
    private static final int MODIFIERS = GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT | GLFW.GLFW_MOD_ALT;

    static WorldKey fromEvent(int code, int modifiers)
    {
        if ((modifiers & GLFW.GLFW_MOD_SUPER) != 0) return null;
        WorldKey key = new WorldKey(code, modifiers & MODIFIERS);
        return key.valid() ? key : null;
    }

    boolean valid()
    {
        if (this.code < GLFW.GLFW_KEY_SPACE || this.code >= GLFW.GLFW_KEY_LEFT_SHIFT || (this.modifiers & ~MODIFIERS) != 0)
            return false;
        if ((this.modifiers & GLFW.GLFW_MOD_ALT) != 0 && this.code == GLFW.GLFW_KEY_F4) return false;
        if ((this.modifiers & GLFW.GLFW_MOD_CONTROL) != 0 && this.code == GLFW.GLFW_KEY_B) return false;
        return switch (this.code)
        {
            case GLFW.GLFW_KEY_ESCAPE, GLFW.GLFW_KEY_F1, GLFW.GLFW_KEY_F3, GLFW.GLFW_KEY_DELETE,
                GLFW.GLFW_KEY_BACKSPACE -> false;
            default -> true;
        };
    }

    boolean isPlain()
    {
        return this.modifiers == 0;
    }

    boolean conflictsWith(KeyBinding binding, int scan)
    {
        return this.isPlain() && binding.matchesKey(this.code, scan);
    }

    Text conflict(KeyBinding[] bindings, int scan)
    {
        // Vanilla KeyBinding.matchesKey only knows the base key. A modified press is
        // consumed before vanilla dispatch, so Ctrl+1 can coexist with hotbar slot 1.
        if (!this.isPlain()) return null;
        for (KeyBinding binding : bindings)
        {
            if (this.conflictsWith(binding, scan)) return Text.translatable(binding.getTranslationKey());
        }
        return null;
    }

    static boolean isModifier(int code)
    {
        return switch (code)
        {
            case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL, GLFW.GLFW_KEY_LEFT_SHIFT,
                GLFW.GLFW_KEY_RIGHT_SHIFT, GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> true;
            default -> false;
        };
    }

    static String prefix(int modifiers)
    {
        StringBuilder label = new StringBuilder();
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) label.append("Ctrl+");
        if ((modifiers & GLFW.GLFW_MOD_ALT) != 0) label.append("Alt+");
        if ((modifiers & GLFW.GLFW_MOD_SHIFT) != 0) label.append("Shift+");
        return label.toString();
    }

    String label()
    {
        return prefix(this.modifiers) + InputUtil.Type.KEYSYM.createFromCode(this.code).getLocalizedText().getString();
    }
}
