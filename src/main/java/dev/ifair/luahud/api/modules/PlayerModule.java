package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.core.DeathEvent;
import dev.ifair.luahud.core.DeathState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.entity.player.HungerManager;

import java.util.Locale;
import java.util.function.Supplier;

public final class PlayerModule {
    private PlayerModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models, ModelBuilder<DeathEvent> death) {
        register(api, client, models, death, () -> client.getNetworkHandler() == null ? null
                : ((DeathState) client.getNetworkHandler()).luahud$getLastDeath());
    }

    static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models, ModelBuilder<DeathEvent> death,
                         Supplier<DeathEvent> lastDeath) {
        var player = models.player();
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
        local.number("attackCooldown", "Attack charge from 0 (just attacked) to 1 (fully charged)",
                value -> (double) value.getAttackCooldownProgress(0.0f));
        local.integer("air", "Current air supply in ticks", ClientPlayerEntity::getAir);
        local.integer("maxAir", "Maximum air supply in ticks", ClientPlayerEntity::getMaxAir);
        local.number("absorption", "Current absorption in health points (two points per heart)",
                value -> (double) value.getAbsorptionAmount());
        local.bool("flying", "Whether flight from player abilities is active", value -> value.getAbilities().flying);
        local.field("hunger", hunger.type(), "Current hunger", ClientPlayerEntity::getHungerManager);
        local.field("xp", xp.type(), "Current experience", value -> value);
        local.optionalField("lastDeath", death.type(),
                "Last observed death in the current connection, or nil before dying. Survives respawns, dimension changes and profile reloads; resets on reconnect.",
                value -> lastDeath.get());

        api.root().value("player", local.type(), LuaDoc.of("The current local player. Fields follow the client player across respawns."),
                () -> client.player);
    }

    private static String gameMode(MinecraftClient client, AbstractClientPlayerEntity player) {
        var handler = client.getNetworkHandler();
        return gameMode(handler == null ? null : handler.getPlayerListEntry(player.getUuid()));
    }

    static String gameMode(PlayerListEntry entry) {
        var mode = entry == null ? null : entry.getGameMode();
        return mode == null ? null : mode.name().toLowerCase(Locale.ROOT);
    }
}
