package dev.ifair.luahud.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class ConfigData {
    static final String PACK_PREFIX = "pack/";
    static final int DEFAULT_LUA_TIMEOUT_MS = 25;
    static final int MAX_LUA_TIMEOUT_MS = 1000;

    boolean showHiddenFiles = false;
    boolean generateExampleProfiles = true;
    int luaTimeoutMs = DEFAULT_LUA_TIMEOUT_MS;
    String sectionDurationClock = "realTime";
    List<ProfileData> profiles = new ArrayList<>();

    public static boolean isHudPack(String name) {
        return name != null && name.startsWith(PACK_PREFIX);
    }

    public static String profileDisplayName(String name) {
        return isHudPack(name) ? name.substring(PACK_PREFIX.length()) : name;
    }

    static boolean isValidProfileName(String name) {
        if (name == null || name.isBlank() || name.equals(".") || name.equals("..")
                || name.indexOf('/') >= 0 || name.indexOf('\\') >= 0) return false;
        try {
            Path path = Path.of(name + ".lua");
            return !path.isAbsolute() && path.getNameCount() == 1;
        } catch (InvalidPathException ignored) {
            return false;
        }
    }

    boolean normalize() {
        boolean changed = false;
        if (!"realTime".equals(sectionDurationClock) && !"gameTime".equals(sectionDurationClock)) {
            sectionDurationClock = "realTime";
            changed = true;
        }
        if (luaTimeoutMs < 0 || luaTimeoutMs > MAX_LUA_TIMEOUT_MS) {
            luaTimeoutMs = DEFAULT_LUA_TIMEOUT_MS;
            return true;
        }
        return changed;
    }

    public static final class ProfileData {
        private String name;
        private String storageId;
        private boolean active = true;
        private String keybind = "key.keyboard.unknown";
        private boolean hidden = false;
        private JsonElement settings;

        public ProfileData(String name) {
            this(name, UUID.randomUUID().toString());
        }

        private ProfileData(String name, String storageId) {
            this.name = name;
            this.storageId = storageId;
        }

        UUID getStorageId() {
            if (storageId == null) return null;
            try {
                UUID id = UUID.fromString(storageId);
                return id.toString().equals(storageId) ? id : null;
            } catch (IllegalArgumentException ignored) {
                return null;
            }
        }

        void assignStorageId() {
            storageId = UUID.randomUUID().toString();
        }

        public String getName() {
            return this.name;
        }

        public boolean isActive() {
            return this.active;
        }

        public String getKeybind() {
            return this.keybind;
        }

        public boolean isHidden() {
            return this.hidden;
        }

        public JsonObject getSettings() {
            return settings != null && settings.isJsonObject() ? settings.getAsJsonObject().deepCopy() : new JsonObject();
        }

        void setSettings(JsonObject values) {
            settings = values.size() == 0 ? null : values.deepCopy();
        }

        void setActive(boolean active) {
            this.active = active;
        }

        void setName(String name) {
            this.name = name;
        }

        void setKeybind(String keybind) {
            this.keybind = keybind;
        }

        void setHidden(boolean hidden) {
            this.hidden = hidden;
        }

        boolean normalize() {
            String normalized = normalizeKeybind(keybind);
            if (!normalized.equals(keybind)) {
                keybind = normalized;
                return true;
            }
            return false;
        }

        static String normalizeKeybind(String binding) {
            if (binding != null && !binding.isBlank()) {
                try {
                    InputUtil.Key key = InputUtil.fromTranslationKey(binding);
                    int code = key.getCode();
                    if (key.equals(InputUtil.UNKNOWN_KEY)
                            || (key.getCategory() == InputUtil.Type.MOUSE && code >= 0 && code <= GLFW.GLFW_MOUSE_BUTTON_LAST)
                            || (key.getCategory() == InputUtil.Type.KEYSYM && code >= GLFW.GLFW_KEY_SPACE && code <= GLFW.GLFW_KEY_LAST)
                            || (key.getCategory() == InputUtil.Type.SCANCODE && code >= 0)) {
                        return key.getTranslationKey();
                    }
                } catch (IllegalArgumentException ignored) {
                    // Invalid hand-edited bindings should behave as unbound keys.
                }
            }
            return "key.keyboard.unknown";
        }

        ProfileData copy() {
            ProfileData copy = new ProfileData(this.name, this.storageId);
            copy.active = this.active;
            copy.keybind = this.keybind;
            copy.hidden = this.hidden;
            copy.settings = settings == null ? null : settings.deepCopy();
            return copy;
        }
    }

}
