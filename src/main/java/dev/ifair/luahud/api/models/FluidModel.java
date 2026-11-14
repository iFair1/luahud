package dev.ifair.luahud.api.models;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.ModelBuilder;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.Registries;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;

public final class FluidModel {
    private FluidModel() {}

    public record FluidView(BlockView world, BlockPos pos) {
        public FluidView {
            pos = pos.toImmutable();
        }

        public FluidState state() { return world.getFluidState(pos); }
    }

    static ModelBuilder<FluidView> register(LuaApiRegistrar api) {
        ModelBuilder<FluidView> fluid = api.model("Fluid", FluidView.class);
        fluid.field("id", RegistryIds.FLUID, "Namespaced fluid ID; flowing variants have their own IDs",
                value -> Registries.FLUID.getId(value.state().getFluid()).toString());
        fluid.string("name", "Localized name of the fluid's block", value -> value.state().getBlockState().getBlock().getName().getString());
        fluid.integer("x", "Block X coordinate", value -> value.pos().getX());
        fluid.integer("y", "Block Y coordinate", value -> value.pos().getY());
        fluid.integer("z", "Block Z coordinate", value -> value.pos().getZ());
        fluid.bool("isWater", "Whether the fluid belongs to the water tag", value -> value.state().isIn(FluidTags.WATER));
        fluid.bool("isLava", "Whether the fluid belongs to the lava tag", value -> value.state().isIn(FluidTags.LAVA));
        fluid.bool("isSource", "Whether this is a source fluid state", value -> value.state().isStill());
        fluid.bool("isFalling", "Whether the fluid is falling downward", value -> {
            FluidState state = value.state();
            return state.contains(FlowableFluid.FALLING) && state.get(FlowableFluid.FALLING);
        });
        fluid.integer("level", "Fluid amount; vanilla water and lava use 1 to 8, with 8 for source blocks",
                value -> value.state().getLevel());
        fluid.number("height", "Fluid surface height within this block in metres (0 to 1); includes fluid above this block",
                value -> (double) value.state().getHeight(value.world(), value.pos()));
        return fluid;
    }
}
