package dev.ifair.luahud.profile;

import com.google.gson.JsonObject;
import dev.ifair.luahud.config.ConfigData;
import dev.ifair.luahud.config.ConfigManager;
import dev.ifair.luahud.config.ProfileId;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** One snapshot of the inputs needed to load a profile and describe it to Lua. */
public record ProfileSource(ProfileId id, Path file, Path storage, JsonObject settings, Profile metadata, boolean configBacked) {
    public ProfileSource(ProfileId id, Path file, Path storage, JsonObject settings, Profile metadata) {
        this(id, file, storage, settings, metadata, false);
    }

    public static List<ProfileSource> configured() {
        List<ProfileSource> sources = new ArrayList<>();
        for (String name : ConfigManager.getSystemScripts()) {
            sources.add(new ProfileSource(ProfileId.parse(name), ConfigManager.getProfilePath(name), null,
                    new JsonObject(), null));
        }
        for (ConfigData.ProfileData profile : ConfigManager.getProfiles()) {
            String name = profile.getName();
            ProfileId id = ProfileId.parse(name);
            sources.add(new ProfileSource(id, ConfigManager.getProfilePath(name), ConfigManager.storagePath(profile),
                    profile.getSettings(), new Profile(id.name(), profile.isActive(), profile.isHidden(), profile.getKeybind()), true));
        }
        return sources;
    }

    public boolean active() {
        return metadata == null || metadata.active();
    }

    public Profile profileView(boolean loaded, ProfileAccess access) {
        return new Profile(metadata.name(), metadata.active(), metadata.hidden(), metadata.keybind(), loaded,
                id.kind() == ProfileId.Kind.PACK, access);
    }

    public boolean needsReload(ProfileSource previous) {
        return previous == null || active() != previous.active() || !settings.equals(previous.settings)
                || !file.equals(previous.file) || !Objects.equals(storage, previous.storage);
    }
}
