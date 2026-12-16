package dev.ifair.luahud.compat;

import net.minecraft.client.util.InputUtil;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

public final class InputKeys {
    private InputKeys() {}

    public static @Nullable InputUtil.Key parse(String id) {
        try {
            InputUtil.Key key = InputUtil.fromTranslationKey(id);
            int code = key.getCode();
            if (key.equals(InputUtil.UNKNOWN_KEY)
                    || (key.getCategory() == InputUtil.Type.MOUSE && code >= 0 && code <= GLFW.GLFW_MOUSE_BUTTON_LAST)
                    || (key.getCategory() == InputUtil.Type.KEYSYM && code >= GLFW.GLFW_KEY_SPACE && code <= GLFW.GLFW_KEY_LAST)
                    || (key.getCategory() == InputUtil.Type.SCANCODE && code >= 0)) {
                return key;
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException ignored) {
            // Invalid input IDs do not resolve to a binding.
        }
        return null;
    }
}
