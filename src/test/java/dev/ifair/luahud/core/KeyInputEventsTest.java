package dev.ifair.luahud.core;

import dev.ifair.luahud.api.core.ApiRegistry;
import dev.ifair.luahud.api.core.CoreApi;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.lwjgl.glfw.GLFW.GLFW_PRESS;
import static org.lwjgl.glfw.GLFW.GLFW_RELEASE;
import static org.lwjgl.glfw.GLFW.GLFW_REPEAT;

class KeyInputEventsTest {
    private static final String KEY = "key.keyboard.k";
    private static final String BUTTON = "key.mouse.left";

    @Test void deliversQuickTapsInOrderAndIgnoresRepeats() throws Exception {
        ApiRegistry registry = new ApiRegistry(ignored -> {});
        CoreApi.register(registry);
        registry.freeze();
        CobaltRuntime runtime = new CobaltRuntime(registry, () -> {}, 0);
        runtime.start();
        runtime.execute("""
                inputs = ""
                filtered = ""
                lh.on("key-press", function(key) inputs = inputs .. "+" .. key end)
                lh.on("key-release", function(key) inputs = inputs .. "-" .. key end)
                lh.keys.onPress("key.keyboard.k", function(...)
                    assert(select("#", ...) == 0)
                    filtered = filtered .. "K"
                end)
                lh.keys.onPress("key.mouse.left", function() filtered = filtered .. "M" end)
                lh.keys.onRelease("key.keyboard.k", function(...)
                    assert(select("#", ...) == 0)
                    filtered = filtered .. "k"
                end)
                lh.keys.onRelease("key.mouse.left", function() filtered = filtered .. "m" end)
                """, "input");

        KeyInputEvents events = new KeyInputEvents();
        events.record(KEY, GLFW_RELEASE);
        events.record(KEY, GLFW_PRESS);
        events.record(KEY, GLFW_REPEAT);
        events.record(BUTTON, GLFW_PRESS);
        assertTrue(events.isDown(KEY));
        assertTrue(events.isDown(BUTTON));
        events.record(KEY, GLFW_RELEASE);
        assertFalse(events.isDown(KEY));
        events.record(BUTTON, GLFW_RELEASE);
        events.dispatch(runtime::fireEvent);

        assertEquals("+" + KEY + "+" + BUTTON + "-" + KEY + "-" + BUTTON,
                runtime.global("inputs").checkString());
        assertEquals("KMkm", runtime.global("filtered").checkString());
    }

    @Test void focusLossReleasesHeldKeysOnceAndAllowsNewPresses() {
        KeyInputEvents events = new KeyInputEvents();
        List<String> received = new ArrayList<>();
        events.record(KEY, GLFW_PRESS);
        events.record(BUTTON, GLFW_PRESS);
        events.dispatch((event, key) -> received.add(event + " " + key));
        received.clear();

        events.releaseAll();
        assertFalse(events.isDown(KEY));
        assertFalse(events.isDown(BUTTON));
        events.releaseAll();
        events.record(KEY, GLFW_RELEASE);
        events.record(KEY, GLFW_PRESS);
        events.dispatch((event, key) -> received.add(event + " " + key));

        assertEquals(List.of("key-release " + KEY, "key-release " + BUTTON, "key-press " + KEY), received);
    }

    @Test void inputMixinsApply() throws ClassNotFoundException {
        ClassLoader loader = getClass().getClassLoader();
        Class.forName("net.minecraft.client.Keyboard", false, loader);
        Class.forName("net.minecraft.client.Mouse", false, loader);
        Class.forName("net.minecraft.client.MinecraftClient", false, loader);
    }
}
