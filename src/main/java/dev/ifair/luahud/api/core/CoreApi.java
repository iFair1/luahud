package dev.ifair.luahud.api.core;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.BuiltinModels;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.models.*;
import dev.ifair.luahud.api.modules.*;
import net.minecraft.client.MinecraftClient;
import dev.ifair.luahud.core.DamageEvent;
import dev.ifair.luahud.core.DeathEvent;
import dev.ifair.luahud.error.ErrorEntry;
import net.minecraft.entity.Entity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.text.Text;

/** Registers LuaHUD's built-in API using the same builders exposed to addons. */
public final class CoreApi {
    private CoreApi() {}

    public static void register(ApiRegistry registry) {
        register(registry, MinecraftClient.getInstance());
    }

    /** Registers metadata with deferred runtime bindings; the exporter passes no client. */
    static void register(ApiRegistry registry, MinecraftClient client) {
        LuaApiRegistrar api = registry.registrar("luahud");
        CoreModels models = CoreModels.register(api);
        var death = DeathModel.register(api, models);

        var image = RenderModule.register(registry, models);
        PcModule.register(api, client);
        PerformanceModule.register(api, client);
        TimeModule.register(api, client);
        FacingModule.register(api, client, models);
        FishingModule.register(api, client, models);
        WeatherModule.register(api, client);
        SoundModule.register(api, client);
        PositionModule.register(api, client, models);
        PlayerModule.register(api, client, models, death);
        EntityModule.register(api, client, models);
        SlotsModule.register(api, client, models);
        SessionModule.register(api, client, models, image);
        FunctionsModule.register(api, client, models);
        StatsModule.register(api, client);
        ChatModule.register(api, client, models.text().type());
        DisplayModule.register(api, client);
        KeysModule.register(api);
        OptionsModule.register(api, client == null ? () -> null : () -> client.options);
        var profile = ProfileModel.register(api);
        registry.addCurrentProfile(profile.type());
        api.event("reload", "Runs after the Lua runtime is rebuilt during a world session.");
        api.event("profile-enable", profile.type(),
                "Runs after a configured profile is enabled and its load is attempted.");
        api.event("profile-disable", profile.type(),
                "Runs after a configured profile is disabled and its callbacks are removed.");
        api.event("profile-reload", profile.type(),
                "Runs after an already enabled profile is successfully reloaded on its own.");
        api.event("world-join", "Runs when the client joins a world or server.");
        api.event("world-leave", "Runs when the client disconnects from a world or server.");
        api.event("dimension-change", LuaType.string(), "Runs after a dimension change, with the new namespaced dimension ID.");
        api.event("respawn", "Runs when the local player respawns after death.");
        api.event("chat-receive", models.text().type(), "Runs for received player and game chat messages, excluding action bar messages.");
        api.event("trigger", LuaType.string(),
                "Runs when `/luahud trigger <payload>` is used, with the remaining command text as one string.");
        api.event("tick", "Runs at the end of each client tick.");
        api.event("render", "Runs before each HUD frame is drawn.");
        api.event("key-press", RegistryIds.KEY,
                "Runs when a key is pressed.");
        api.event("key-release", RegistryIds.KEY,
                "Runs when a key is released.");
        api.event("item-pickup", models.itemStack().type(),
                "Runs when the local player picks up an item.");
        api.event("item-drop", models.itemStack().type(),
                "Runs when the local player drops an item.");
        api.event("fishing-bite", "Runs once when a bite starts on the local player's line.");
        var damage = DamageModel.register(api, models);
        api.event("damage", damage.type(),
                "Runs when the local player takes damage.");
        api.event("attack", damage.type(),
                "Runs when the local player deals damage, including with projectiles.");
        api.event("kill", death.type(),
                "Runs when the client detects a living entity killed by the local player.");
        api.event("death", death.type(),
                "Runs when the local player dies.");
        var error = ErrorModel.register(api);
        api.event("error", error.type(),
                "Runs when an error is recorded.");
        LuaHUDModule.register(api, models.mod(), profile.type(), error.type());
        registry.addEventFunctions();
        registry.addKeyFunctions();
        registry.addHudFunctions();
        // LuaType exposes model metadata, so freeze definitions before sharing them with addons.
        registry.models().forEach(ModelBuilder::freeze);
        registry.builtinModels(new ModelTypes(models.text().type(), models.block().type(), models.entity().type(), models.vehicle().type(), models.itemStack().type(),
                models.statusEffect().type(), models.horse().type(), damage.type(), death.type(), error.type(), profile.type()));
    }

    private record ModelTypes(
            LuaType<Text> text,
            LuaType<CoreModels.BlockView> block,
            LuaType<Entity> entity,
            LuaType<Entity> vehicle,
            LuaType<ItemStack> itemStack,
            LuaType<StatusEffectInstance> statusEffect,
            LuaType<AbstractHorseEntity> horse,
            LuaType<DamageEvent> damage,
            LuaType<DeathEvent> death,
            LuaType<ErrorEntry> error,
            LuaType<dev.ifair.luahud.profile.Profile> profile
    ) implements BuiltinModels {}
}
