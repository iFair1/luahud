package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.core.DeathEvent;
import dev.ifair.luahud.core.DeathState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.HungerManager;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

public final class PlayerModule {
    private PlayerModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models,
                                ModelBuilder<DeathEvent> death) {
        register(api, client, models, death, () -> client.getNetworkHandler() == null ? null
                : ((DeathState) client.getNetworkHandler()).luahud$getLastDeath());
    }

    static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models,
                         ModelBuilder<DeathEvent> death, Supplier<DeathEvent> lastDeath) {
        var player = api.model("Player", AbstractClientPlayerEntity.class);
        models.entity().method("asPlayer", LuaType.optional(player.type()),
                        "This entity as a Player, or nil if it is not a client-side player")
                .call((self, arguments) -> self instanceof AbstractClientPlayerEntity value ? value : null);
        player.include(models.entity());
        //? if <1.21.9 {
        player.string("username", "Account username", value -> value.getGameProfile().getName());
        //?} else {
        /*player.string("username", "Account username", value -> value.getGameProfile().name());
        *///?}
        player.optionalString("gamemode", "Game mode from the player list, or nil if unavailable",
                value -> gameMode(client, value));

        var hunger = api.model("PlayerHunger", HungerManager.class);
        hunger.integer("food", "Food level", HungerManager::getFoodLevel);
        hunger.number("saturation", "Saturation level", value -> (double) value.getSaturationLevel());
        var xp = api.model("PlayerExperience", ClientPlayerEntity.class);
        xp.integer("total", "Total experience points", value -> value.totalExperience);
        xp.integer("level", "Experience level", value -> value.experienceLevel);
        xp.number("progress", "Progress toward the next level", value -> (double) value.experienceProgress);

        var local = api.model("LocalPlayer", ClientPlayerEntity.class).include(player);
        local.bool("flying", "Whether flight from player abilities is active", value -> value.getAbilities().flying);
        local.bool("canSleep", "Whether it is night or thundering", value -> client.world.isNight() || client.world.isThundering());
        local.bool("sprintHeld", "Whether the sprint key is held or toggled", value -> client.options.sprintKey.isPressed());
        local.bool("sneakHeld", "Whether the sneak key is held or toggled", value -> client.options.sneakKey.isPressed());
        local.field("hunger", hunger.type(), "Current hunger", ClientPlayerEntity::getHungerManager);
        local.field("xp", xp.type(), "Current experience", value -> value);
        local.optionalField("lastDeath", death.type(),
                "Last observed death in the current connection, or nil before dying. Survives respawns, dimension changes and profile reloads; resets on reconnect.",
                value -> lastDeath.get());

        api.root().value("player", local.type(), LuaDoc.of("The current local player. Fields follow the client player across respawns."),
                () -> client.player);
        api.root().function("getPlayers", LuaType.list(player.type()),
                        "Players loaded in the client world, including the local player when loaded. Returns an empty list without a world.")
                .call(arguments -> client.world == null ? List.of() : List.copyOf(client.world.getPlayers()));
    }

    private static String gameMode(MinecraftClient client, AbstractClientPlayerEntity player) {
        var handler = client.getNetworkHandler();
        var entry = handler == null ? null : handler.getPlayerListEntry(player.getUuid());
        var mode = entry == null ? null : entry.getGameMode();
        return mode == null ? null : mode.name().toLowerCase(Locale.ROOT);
    }
}
