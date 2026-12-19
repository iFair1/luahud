package dev.ifair.luahud.render.preview;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.LightType;
import net.minecraft.world.biome.ColorResolver;
import net.minecraft.world.chunk.light.LightingProvider;

/** Isolated full-bright block view; only biome tint comes from the world. */
record GuiBlockView(BlockRenderView source, BlockPos pos, BlockState state) implements BlockRenderView {
    @Override public BlockState getBlockState(BlockPos at) { return at.equals(pos) ? state : Blocks.AIR.getDefaultState(); }
    @Override public BlockEntity getBlockEntity(BlockPos at) { return at.equals(pos) ? source.getBlockEntity(at) : null; }
    @Override public FluidState getFluidState(BlockPos at) { return getBlockState(at).getFluidState(); }
    @Override public int getHeight() { return source.getHeight(); }
    @Override public int getBottomY() { return source.getBottomY(); }
    @Override public float getBrightness(Direction direction, boolean shaded) { return 1; }
    @Override public LightingProvider getLightingProvider() { return source.getLightingProvider(); }
    @Override public int getColor(BlockPos at, ColorResolver resolver) { return source.getColor(at, resolver); }
    @Override public int getLightLevel(LightType type, BlockPos at) { return 15; }
    @Override public int getBaseLightLevel(BlockPos at, int ambientDarkness) {
        return 15;
    }
}
