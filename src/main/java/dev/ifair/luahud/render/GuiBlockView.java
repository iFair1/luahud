package dev.ifair.luahud.render;

import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;

/** Keeps biome tint, face lighting and ambient occlusion in world coordinates. */
record GuiBlockView(BlockRenderView source, BlockPos pos, BlockState state, boolean fullBright) implements BlockRenderView {
    @Override public BlockState getBlockState(BlockPos at) { return at.equals(pos) ? state : source.getBlockState(at); }
    @Override public BlockEntity getBlockEntity(BlockPos at) { return source.getBlockEntity(at); }
    @Override public FluidState getFluidState(BlockPos at) { return getBlockState(at).getFluidState(); }
    @Override public int getHeight() { return source.getHeight(); }
    @Override public int getBottomY() { return source.getBottomY(); }
    @Override public float getBrightness(Direction direction, boolean shaded) { return source.getBrightness(direction, shaded); }
    @Override public LightingProvider getLightingProvider() { return source.getLightingProvider(); }
    @Override public int getColor(BlockPos at, ColorResolver resolver) { return source.getColor(at, resolver); }
    @Override public int getLightLevel(LightType type, BlockPos at) { return fullBright ? 15 : source.getLightLevel(type, at); }
    @Override public int getBaseLightLevel(BlockPos at, int ambientDarkness) {
        return fullBright ? 15 : source.getBaseLightLevel(at, ambientDarkness);
    }
}
