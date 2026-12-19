package dev.ifair.luahud.profile;

import java.io.IOException;

/** Immutable profile metadata exposed to Lua. */
public record Profile(String name, boolean active, boolean hidden, String keybind, boolean loaded,
                      boolean isHudPack, ProfileAccess access) {
    public Profile(String name, boolean active, boolean hidden, String keybind) {
        this(name, active, hidden, keybind, false);
    }

    public Profile(String name, boolean active, boolean hidden, String keybind, boolean loaded) {
        this(name, active, hidden, keybind, loaded, false, null);
    }

    private ProfileAccess requireAccess() {
        if (access == null) throw new IllegalStateException("Profile is not bound to a Lua runtime");
        return access;
    }

    public void setActive(boolean active) { requireAccess().setActive(active); }
    public void setHidden(boolean hidden) { requireAccess().setHidden(hidden); }
    public void setKeybind(String keybind) { requireAccess().setKeybind(keybind); }
    public Object getSetting(String key) throws IOException { return requireAccess().getSetting(key); }
    public void setSetting(String key, Object value) throws IOException { requireAccess().setSetting(key, value); }
    public Object getStored(String key, Object fallback) throws IOException { return requireAccess().storage().get(key, fallback); }
    public void setStored(String key, Object value) throws IOException { requireAccess().storage().set(key, value); }
    public void removeStored(String key) throws IOException { requireAccess().storage().remove(key); }
}
