package dev.ifair.luahud.render;

import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.World;

/** Context captured per HUD drawing, independently of the cached display entity. */
public record GuiBlockRenderData(BlockRenderView view, BlockState state, BlockPos pos, BlockEntity blockEntity) {
    static GuiBlockRenderData create(BlockRenderView world, BlockState state, BlockPos pos, boolean fullBright,
                                     GuiBlockRenderData previous) {
        BlockEntity blockEntity = world.getBlockState(pos).equals(state) ? world.getBlockEntity(pos) : null;
        if (blockEntity == null && state.hasBlockEntity()) {
            if (previous != null && previous.state().equals(state) && previous.pos().equals(pos)) {
                blockEntity = previous.blockEntity();
            }
            if (blockEntity == null && state.getBlock() instanceof BlockEntityProvider provider) {
                blockEntity = provider.createBlockEntity(pos, state);
                if (blockEntity != null) blockEntity.setWorld(world instanceof World actualWorld ? actualWorld : null);
            }
        }
        return new GuiBlockRenderData(new GuiBlockView(world, pos, state, fullBright), state, pos, blockEntity);
    }

    static int surfaceLight(BlockRenderView view, BlockPos pos) {
        int light = WorldRenderer.getLightmapCoordinates(view, pos);
        // A solid block's interior is dark even in daylight. Special models need
        // one packed light value; normal models use the world's per-face values.
        for (Direction direction : Direction.values()) {
            int neighbor = WorldRenderer.getLightmapCoordinates(view, pos.offset(direction));
            light = Math.max(light & 0xFFFF, neighbor & 0xFFFF)
                    | Math.max(light >>> 16, neighbor >>> 16) << 16;
        }
        return light;
    }
}
