package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.profile.Profile;

public final class ProfileModel {
    private ProfileModel() {}

    public static ModelBuilder<Profile> register(LuaApiRegistrar api) {
        ModelBuilder<Profile> model = api.model("Profile", Profile.class);
        model.string("name", "Profile name", Profile::name);
        model.bool("active", "Whether the profile is enabled in the configuration", Profile::active);
        model.bool("loaded", "Whether the profile finished loading successfully and is still loaded", Profile::loaded);
        model.bool("isHudPack", "Whether the profile is a HUD pack", Profile::isHudPack);
        model.bool("hidden", "Whether the profile is hidden", Profile::hidden);
        model.string("keybind", "Profile key binding", Profile::keybind);

        var setActive = model.method("setActive", LuaType.nil(), "Enable or disable this profile.");
        var active = setActive.parameter("active", LuaType.bool(), "Whether the profile is enabled");
        setActive.call((profile, args) -> { profile.setActive(args.get(active)); return null; });

        var setHidden = model.method("setHidden", LuaType.nil(), "Show or hide this profile.");
        var hidden = setHidden.parameter("hidden", LuaType.bool(), "Whether the profile is hidden");
        setHidden.call((profile, args) -> { profile.setHidden(args.get(hidden)); return null; });

        var setKeybind = model.method("setKeybind", LuaType.nil(), "Set this profile's key binding.");
        var keybind = setKeybind.parameter("keybind", LuaType.string(), "Minecraft input key ID");
        setKeybind.call((profile, args) -> { profile.setKeybind(args.get(keybind)); return null; });

        var value = LuaType.<Object>union(LuaType.bool(), LuaType.number(), LuaType.string());
        var optionalValue = LuaType.optional(value);
        var getSetting = model.method("getSetting", optionalValue,
                "Read this profile's saved hudpack setting or its manifest default. Returns nil for an undeclared setting. "
                        + "Keybinds are input ID strings and colors are unsigned packed ARGB integers.");
        var readSettingKey = getSetting.parameter("key", LuaType.string(), "Setting key declared in pack.json");
        getSetting.call((profile, args) -> profile.getSetting(args.get(readSettingKey)));

        var setSetting = model.method("setSetting", LuaType.nil(),
                "Save a declared hudpack setting for this profile. Values must satisfy the manifest constraints. "
                        + "Colors accept an unsigned packed ARGB integer or an eight-digit AARRGGBB string.");
        var writeSettingKey = setSetting.parameter("key", LuaType.string(), "Setting key declared in pack.json");
        var settingValue = setSetting.parameter("value", value, "Setting value");
        setSetting.call((profile, args) -> {
            profile.setSetting(args.get(writeSettingKey), args.get(settingValue));
            return null;
        });

        var getStored = model.method("getStored", optionalValue, "Read this profile's stored value or return the fallback if missing.");
        var readStorageKey = getStored.parameter("key", LuaType.string(), "Storage key");
        var fallback = getStored.optionalParameter("default", value, "Fallback when the key is missing");
        getStored.call((profile, args) -> profile.getStored(args.get(readStorageKey), args.get(fallback)));

        var setStored = model.method("setStored", LuaType.nil(), "Store a string, boolean, or finite number for this profile.");
        var writeStorageKey = setStored.parameter("key", LuaType.string(), "Storage key");
        var storageValue = setStored.parameter("value", value, "Value to store");
        setStored.call((profile, args) -> {
            profile.setStored(args.get(writeStorageKey), args.get(storageValue));
            return null;
        });

        var removeStored = model.method("removeStored", LuaType.nil(), "Remove this profile's stored value, if present.");
        var removeStorageKey = removeStored.parameter("key", LuaType.string(), "Storage key");
        removeStored.call((profile, args) -> {
            profile.removeStored(args.get(removeStorageKey));
            return null;
        });
        return model;
    }
}
