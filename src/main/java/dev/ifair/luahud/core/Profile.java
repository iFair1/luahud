package dev.ifair.luahud.core;

/** Immutable profile metadata exposed to Lua. */
public record Profile(String name, boolean active, boolean hidden, String keybind, boolean loaded) {
    public Profile(String name, boolean active, boolean hidden, String keybind) {
        this(name, active, hidden, keybind, false);
    }

    Profile withLoaded(boolean loaded) {
        return new Profile(name, active, hidden, keybind, loaded);
    }
}
