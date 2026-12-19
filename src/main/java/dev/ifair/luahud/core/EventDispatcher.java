package dev.ifair.luahud.core;

import dev.ifair.luahud.api.EventType;
import dev.ifair.luahud.profile.Profile;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.InputUtil;

import java.util.List;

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

    public static List<Profile> profileSnapshot() {
        Engine target = engine;
        return target == null ? List.of() : target.profileSnapshot();
    }

    public static void fireEvent(String name) {
        fireEvent(name, null);
    }

    public static void fireEvent(String name, Object payload) {
        Engine target = requireEngine();
        dispatch(target, target.validateEvent(name, payload), payload);
    }

    public static void fireEvent(EventType<Void> event) {
        fireEvent(event, null);
    }

    public static <T> void fireEvent(EventType<T> event, T payload) {
        Engine target = requireEngine();
        dispatch(target, target.validateEvent(event, payload), payload);
    }

    private static Engine requireEngine() {
        Engine target = engine;
        if (target == null) throw new IllegalStateException("LuaHUD event dispatcher is not initialized");
        return target;
    }

    // Validate on the caller's thread so addons receive argument errors synchronously.
    private static void dispatch(Engine target, EventType<?> event, Object payload) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.isOnThread()) target.dispatchValidated(event, payload);
        else client.execute(() -> target.dispatchValidated(event, payload));
    }
}
