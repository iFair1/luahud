package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.ModelBuilder;
import dev.ifair.luahud.api.models.CoreModels.BlockView;
import dev.ifair.luahud.mixin.ClientPlayerInteractionManagerAccessor;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.registry.Registries;
import net.minecraft.state.property.Property;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.EmptyBlockView;

import java.util.LinkedHashMap;
import java.util.Map;

public final class BlockModel {
    static ModelBuilder<BlockView> register(LuaApiRegistrar api) {
        ModelBuilder<BlockView> block = api.model("Block", BlockView.class);
        var id = block.field("id", RegistryIds.BLOCK, "Namespaced block ID", BlockModel::blockId).inputRequired();
        block.string("name", "Localized block name", BlockModel::blockName);
        block.integer("x", "Block X coordinate", value -> value.pos() == null ? 0 : value.pos().getX());
        block.integer("y", "Block Y coordinate", value -> value.pos() == null ? 0 : value.pos().getY());
        block.integer("z", "Block Z coordinate", value -> value.pos() == null ? 0 : value.pos().getZ());
        block.number("breakProgress", "Local player's break progress from 0 to 1; 0 when not breaking this block",
                value -> breakProgress(value, MinecraftClient.getInstance()));
        var properties = block.field("properties", LuaType.map(LuaType.string(), LuaType.string()),
                "Block state properties as serialized strings, such as facing='east' or waterlogged='true'",
                value -> properties(value.state())).inputOptional();
        block.number("hardness", "Mining hardness; -1 for unbreakable blocks", value -> (double) value.state().getHardness(
                value.world() == null ? EmptyBlockView.INSTANCE : value.world(), value.pos() == null ? BlockPos.ORIGIN : value.pos()));
        block.number("blastResistance", "Resistance to explosions", value -> (double) value.state().getBlock().getBlastResistance());
        block.integer("luminance", "Emitted block light from 0 to 15", value -> value.state().getLuminance());
        block.bool("isSolid", "Whether this state is solid according to Minecraft's block-state classification", value -> value.state().isSolid());
        block.bool("isReplaceable", "Whether this state can be replaced when placing a block", value -> value.state().isReplaceable());
        block.fromFields(fields -> {
            String requestedId = fields.get(id);
            BlockView source = fields.source();
            boolean sameBlock = source != null && blockId(source).equals(requestedId);
            if (sameBlock && !fields.isExplicit(properties)) return source;
            BlockState state = sameBlock ? source.state()
                    : ModelRegistryValues.registryValue(Registries.BLOCK, requestedId, "block").getDefaultState();
            if (source == null || fields.isExplicit(properties)) state = withProperties(state, fields.get(properties));
            return new BlockView(sameBlock ? source.world() : null, sameBlock ? source.pos() : null, state);
        });
        return block;
    }

    static Map<String, String> properties(BlockState state) {
        Map<String, String> result = new LinkedHashMap<>();
        for (Property<?> property : state.getProperties()) result.put(property.getName(), propertyValue(state, property));
        return result;
    }

    private static <T extends Comparable<T>> String propertyValue(BlockState state, Property<T> property) {
        return property.name(state.get(property));
    }

    static BlockState withProperties(BlockState state, Map<String, String> properties) {
        if (properties == null) return state;
        for (var entry : properties.entrySet()) {
            Property<?> property = state.getBlock().getStateManager().getProperty(entry.getKey());
            if (property == null) throw new IllegalArgumentException("Unknown block property: " + entry.getKey());
            state = withProperty(state, property, entry.getValue());
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState withProperty(BlockState state, Property<T> property, String value) {
        return state.with(property, property.parse(value).orElseThrow(
                () -> new IllegalArgumentException("Invalid value for block property '" + property.getName() + "': " + value)));
    }

    public static double breakProgress(BlockView value, MinecraftClient client) {
        if (client == null || value.world() == null || value.world() != client.world || value.pos() == null
                || client.interactionManager == null || !client.interactionManager.isBreakingBlock()) return 0;
        var access = (ClientPlayerInteractionManagerAccessor) client.interactionManager;
        if (!value.pos().equals(access.luahud$getCurrentBreakingPos())) return 0;
        return Math.clamp((double) access.luahud$getCurrentBreakingProgress(), 0, 1);
    }

    static String blockId(BlockView value) {
        return Registries.BLOCK.getId(value.state().getBlock()).toString();
    }

    static String blockName(BlockView value) {
        return value.state().getBlock().getName().getString();
    }
}
