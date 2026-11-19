package dev.ifair.luahud.core;

import org.lwjgl.glfw.GLFW;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.function.BiConsumer;

/** Collects client-thread input transitions for delivery during the client tick. */
final class KeyInputEvents {
    private record Transition(String event, String key) {}

    private final Set<String> down = new LinkedHashSet<>();
    private final Deque<Transition> pending = new ArrayDeque<>();

    boolean isDown(String key) {
        return down.contains(key);
    }

    void record(String key, int action) {
        if (action == GLFW.GLFW_PRESS && down.add(key)) {
            pending.addLast(new Transition("key-press", key));
        } else if (action == GLFW.GLFW_RELEASE && down.remove(key)) {
            pending.addLast(new Transition("key-release", key));
        }
    }

    void releaseAll() {
        down.forEach(key -> pending.addLast(new Transition("key-release", key)));
        down.clear();
    }

    void dispatch(BiConsumer<String, String> fireEvent) {
        Transition transition;
        while ((transition = pending.pollFirst()) != null) {
            fireEvent.accept(transition.event(), transition.key());
        }
    }

    void clear() {
        down.clear();
        pending.clear();
    }
}
