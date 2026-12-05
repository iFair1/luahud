package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.mixin.FishingBobberAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.projectile.FishingBobberEntity;
import net.minecraft.registry.tag.FluidTags;

public final class FishingModule {
    private FishingModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        api.root().namespace("fishing", fishing -> fishing
                .bool("isCast", "Whether the local player has an active fishing bobber.",
                        () -> bobber(client) != null)
                .bool("isOpenWater", "Whether the bobber is in water that currently passes the vanilla open-water block check for treasure. Uses client-side blocks. False without a bobber.",
                        () -> isOpenWater(client))
                .bool("hasCaught", "Whether a bite is active and the line can be reeled in for fishing loot. False without a bobber.",
                        () -> {
                            var bobber = bobber(client);
                            return bobber != null && ((FishingBobberAccessor) bobber).luahud$hasCaughtFish();
                        })
                .value("hooked", LuaType.optional(models.entity().type()),
                        LuaDoc.of("Entity attached to the fishing hook, or nil if none."),
                        () -> {
                            var bobber = bobber(client);
                            return bobber == null ? null : bobber.getHookedEntity();
                        }));
    }

    private static FishingBobberEntity bobber(MinecraftClient client) {
        var bobber = client == null || client.player == null ? null : client.player.fishHook;
        return bobber == null || bobber.isRemoved() ? null : bobber;
    }

    private static boolean isOpenWater(MinecraftClient client) {
        // The server's open-water flag is not synchronized to the client.
        var bobber = bobber(client);
        if (bobber == null || client.world == null || bobber.getHookedEntity() != null) return false;
        var pos = bobber.getBlockPos();
        return client.world.getFluidState(pos).isIn(FluidTags.WATER)
                && ((FishingBobberAccessor) bobber).luahud$isOpenOrWaterAround(pos);
    }
}
