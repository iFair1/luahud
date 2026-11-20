package dev.ifair.luahud.core;

import dev.ifair.luahud.api.EventType;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;

/** Java-side dispatch adapter. Use the public api.Events facade from addons. */
public final class EventDispatcher {
    private static volatile Engine engine;
    private EventDispatcher() {}
    public static void attach(Engine value) { engine = value; }

    public static void recordKeyInput(long window, InputUtil.Key key, int action) {
        Engine target = engine;
        MinecraftClient client = MinecraftClient.getInstance();
        if (target != null && target.isReady() && window == client.getWindow().getHandle()
                && client.isWindowFocused() && !key.equals(InputUtil.UNKNOWN_KEY)) {
            target.keyInputEvents.record(key.getTranslationKey(), action);
        }
    }

    public static void releaseKeysOnFocusLoss() {
        Engine target = engine;
        if (target != null) target.keyInputEvents.releaseAll();
    }

    public static boolean isKeyDown(String key) {
        Engine target = engine;
        return target != null && target.keyInputEvents.isDown(key);
    }

    public static boolean isHudElementHidden(VanillaHudElement element) {
        Engine target = engine;
        return target != null && target.isHudElementHidden(element);
    }

    public static void fireEvent(String eventName) { fireEvent(eventName, null); }

    public static void fireEvent(String eventName, Object payload) {
        Engine target = engine;
        if (target == null) throw new IllegalStateException("LuaHUD event dispatcher is not initialized");
        target.validateEvent(eventName, payload);
        dispatch(() -> target.fireEvent(eventName, payload));
    }

    public static void fireEvent(EventType<Void> event) { fireEvent(event, null); }

    public static <T> void fireEvent(EventType<T> event, T payload) {
        Engine target = engine;
        if (target == null) throw new IllegalStateException("LuaHUD event dispatcher is not initialized");
        target.validateEvent(event, payload);
        dispatch(() -> target.fireEvent(event, payload));
    }

    private static void dispatch(Runnable publication) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.isOnThread()) publication.run();
        else client.execute(publication);
    }
}
