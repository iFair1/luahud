package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.mixin.ClientPlayerInteractionManagerAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;

import dev.ifair.luahud.api.models.CoreModels.BlockView;


public final class PlacedBlockModel {
    static ModelBuilder<BlockView> register(LuaApiRegistrar api) {
        ModelBuilder<BlockView> block = api.model("PlacedBlock", BlockView.class);
        block.field("id", RegistryIds.BLOCK, "Namespaced block ID", PlacedBlockModel::blockId);
        block.string("name", "Localized block name", PlacedBlockModel::blockName);
        block.integer("x", "Block X coordinate", value -> value.pos() == null ? 0 : value.pos().getX());
        block.integer("y", "Block Y coordinate", value -> value.pos() == null ? 0 : value.pos().getY());
        block.integer("z", "Block Z coordinate", value -> value.pos() == null ? 0 : value.pos().getZ());
        block.number("breakProgress", "Local player's break progress from 0 to 1; 0 when not breaking this block",
                value -> breakProgress(value, MinecraftClient.getInstance()));
        return block;
    }

    static double breakProgress(BlockView value, MinecraftClient client) {
        if (client == null || value.world() == null || value.world() != client.world || value.pos() == null
                || client.interactionManager == null || !client.interactionManager.isBreakingBlock()) return 0;
        var access = (ClientPlayerInteractionManagerAccessor) client.interactionManager;
        if (!value.pos().equals(access.luahud$getCurrentBreakingPos())) return 0;
        return Math.clamp((double) access.luahud$getCurrentBreakingProgress(), 0, 1);
    }

    static String blockId(BlockView value) {
        if (value.world() == null || value.pos() == null) return "minecraft:air";
        return Registries.BLOCK.getId(value.world().getBlockState(value.pos()).getBlock()).toString();
    }

    static String blockName(BlockView value) {
        if (value.world() == null || value.pos() == null) return "Air";
        return value.world().getBlockState(value.pos()).getBlock().getName().getString();
    }
}
