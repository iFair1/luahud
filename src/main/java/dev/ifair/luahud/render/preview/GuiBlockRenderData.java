package dev.ifair.luahud.render.preview;

import net.minecraft.block.BlockEntityProvider;
import net.minecraft.block.BlockState;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.BlockRenderView;
import net.minecraft.world.World;

/** Context captured per HUD drawing, independently of the cached display entity. */
public record GuiBlockRenderData(BlockRenderView view, BlockState state, BlockPos pos, BlockEntity blockEntity) {
    static GuiBlockRenderData create(BlockRenderView world, BlockState state, BlockPos pos,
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
        return new GuiBlockRenderData(new GuiBlockView(world, pos, state), state, pos, blockEntity);
    }

}
