package dev.ifair.luahud.profile;

import com.google.gson.JsonPrimitive;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.config.ProfileId;

import java.io.IOException;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Supplier;

/** Resolves settings and storage for the profile used as a Lua method receiver. */
public final class ProfileAccess {
    private final ProfileSource source;
    private final ProfileStorage storage;
    private final Supplier<HudPack> loadedPack;

    public ProfileAccess(ProfileSource source, ProfileStorage storage, Supplier<HudPack> loadedPack) {
        this.source = source;
        this.storage = storage;
        this.loadedPack = loadedPack;
    }

    void setActive(boolean active) {
        requireConfiguredProfile();
        ConfigManager.setProfileActive(source.id().key(), active);
    }

    void setHidden(boolean hidden) {
        requireConfiguredProfile();
        ConfigManager.setProfileHidden(source.id().key(), hidden);
    }

    void setKeybind(String keybind) {
        requireConfiguredProfile();
        ConfigManager.setProfileKeybind(source.id().key(), keybind);
    }

    private void requireConfiguredProfile() {
        if (!source.configBacked()) throw new IllegalStateException("Profile is not configured");
        requireCurrentProfile();
    }

    Object getSetting(String key) throws IOException {
        requireCurrentProfile();
        HudPack.Setting setting = findSetting(key);
        if (setting == null) return null;
        var overrides = source.configBacked() ? ConfigManager.getHudPackSettings(source.id().key()) : source.settings();
        var value = setting.value(overrides);
        return switch (setting.type()) {
            case BOOLEAN -> value.getAsBoolean();
            case NUMBER, SLIDER -> value.getAsDouble();
            case COLOR -> Long.parseLong(value.getAsString(), 16);
            case STRING, KEYBIND, CHOICE -> value.getAsString();
        };
    }

    void setSetting(String key, Object value) throws IOException {
        requireCurrentProfile();
        HudPack.Setting setting = findSetting(key);
        if (setting == null) throw new IllegalArgumentException("Unknown hudpack setting: " + key);
        JsonPrimitive saved = switch (value) {
            case Boolean flag -> new JsonPrimitive(flag);
            case String string -> new JsonPrimitive(string);
            case Number number -> setting.type() == HudPack.SettingType.COLOR
                    ? packedColor(number.doubleValue()) : new JsonPrimitive(number);
            default -> throw new IllegalArgumentException("Unsupported hudpack setting value");
        };
        if (!setting.accepts(saved)) throw new IllegalArgumentException("Invalid value for hudpack setting: " + key);
        if (source.configBacked()) {
            if (!ConfigManager.saveHudPackSetting(source.id().key(), source.storage(), key, saved)) {
                throw new IOException("Could not save hudpack setting: " + key);
            }
        } else {
            source.settings().add(key, saved);
        }
    }

    ProfileStorage storage() {
        requireCurrentProfile();
        if (storage == null) throw new IllegalStateException("Profile has no storage");
        return storage;
    }

    private HudPack.Setting findSetting(String key) throws IOException {
        if (source.id().kind() != ProfileId.Kind.PACK) return null;
        HudPack pack = loadedPack.get();
        if (pack == null) pack = new HudPack(source.file());
        return pack.settings().stream().filter(setting -> setting.key().equals(key)).findFirst().orElse(null);
    }

    private void requireCurrentProfile() {
        if (source.configBacked() && !Objects.equals(source.storage(), ConfigManager.getProfileStoragePath(source.id().key()))) {
            throw new IllegalStateException("Profile is no longer configured: " + source.id().name());
        }
    }

    private static JsonPrimitive packedColor(double value) {
        if (value != Math.rint(value) || value < 0 || value > 0xFFFFFFFFL) {
            throw new IllegalArgumentException("Expected an unsigned packed ARGB integer");
        }
        return new JsonPrimitive(String.format(Locale.ROOT, "%08x", (long) value));
    }
}
