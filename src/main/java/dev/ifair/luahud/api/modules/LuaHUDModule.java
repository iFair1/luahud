package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.profile.Profile;
import dev.ifair.luahud.error.ErrorEntry;
import dev.ifair.luahud.error.ErrorManager;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModMetadata;

public final class LuaHUDModule {
    private LuaHUDModule() {}

    public static void register(LuaApiRegistrar api, ModelBuilder<ModMetadata> mod,
                                LuaType<Profile> profile, LuaType<ErrorEntry> error) {
        var luahud = api.model("LuaHUD", ModMetadata.class).include(mod);
        luahud.field("profiles", LuaType.list(profile),
                "Configured profiles in profile order, including disabled and hidden profiles.",
                metadata -> EventDispatcher.profileSnapshot());
        luahud.field("errors", LuaType.list(error), "Current errors shown in the LuaHUD error screen.",
                metadata -> ErrorManager.snapshot());
        api.root().model("luahud", luahud, "LuaHUD mod metadata and current state.",
                () -> FabricLoader.getInstance().getModContainer(LuaHUD.MOD_ID).orElseThrow().getMetadata());
    }
}
