package dev.ifair.luahud.render;

import net.minecraft.block.BlockRenderType;
import net.minecraft.client.render.OverlayVertexConsumer;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;

public final class BlockBreakOverlay {
    private BlockBreakOverlay() {}

    public static RenderLayer layer(int stage) {
        Identifier texture = Identifier.of("minecraft", "textures/block/destroy_stage_" + stage + ".png");
        //? if <1.21.11 {
        return RenderLayer.getBlockBreaking(texture);
        //?} else {
        /*return net.minecraft.client.render.RenderLayers.crumbling(texture);
        *///?}
    }

    public static void paint(GuiBlockRenderData icon, int stage, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        if (stage < 0 || icon.state().getRenderType() != BlockRenderType.MODEL) return;
        var vertices = new OverlayVertexConsumer(consumers.getBuffer(layer(stage)), matrices.peek(), 1);
        // Project cracks from the block's coordinates instead of reusing its atlas UVs.
        GuiBlockModels.model(icon, matrices, vertices);
    }

    //? if >=1.21.9 {
    /*public static void submit(GuiBlockRenderData icon, int stage, MatrixStack matrices,
                              net.minecraft.client.render.command.OrderedRenderCommandQueue queue, int light) {
        if (stage < 0 || icon.state().getRenderType() != BlockRenderType.MODEL) return;
        queue.submitCustom(matrices, layer(stage), (entry, vertices) -> {
            MatrixStack pose = new MatrixStack();
            pose.peek().copy(entry);
            var projected = new OverlayVertexConsumer(vertices, entry, 1);
            GuiBlockModels.model(icon, pose, projected);
        });
    }
    *///?}
}
