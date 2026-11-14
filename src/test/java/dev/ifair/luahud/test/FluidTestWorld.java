package dev.ifair.luahud.test;

import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.fluid.FluidState;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockView;

import java.util.HashMap;
import java.util.Map;

/** Small mutable block view for fluid model and raycast tests. */
public final class FluidTestWorld implements BlockView {
    private final Map<BlockPos, BlockState> blocks = new HashMap<>();

    public void set(BlockPos pos, BlockState state) { blocks.put(pos.toImmutable(), state); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public BlockState getBlockState(BlockPos pos) { return blocks.getOrDefault(pos, Blocks.AIR.getDefaultState()); }
    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public int getHeight() { return 384; }
    @Override public int getBottomY() { return -64; }
}
