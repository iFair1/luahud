package dev.ifair.luahud.render;

import net.minecraft.block.BlockRenderType;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;

/** Renders blocks as world models, including their BlockEntity parts, rather than as items. */
public final class GuiBlockModels {
    private GuiBlockModels() {}

    private static RenderLayer layer(GuiBlockRenderData icon) {
        //? if <1.21.2 {
        return net.minecraft.client.render.RenderLayers.getEntityBlockLayer(icon.state(), false);
        //?} elif <1.21.11 {
        /*return net.minecraft.client.render.RenderLayers.getEntityBlockLayer(icon.state());
        *///?} else {
        /*return net.minecraft.client.render.BlockRenderLayers.getEntityBlockLayer(icon.state());
        *///?}
    }

    static void model(GuiBlockRenderData icon, MatrixStack matrices, VertexConsumer vertices) {
        var manager = MinecraftClient.getInstance().getBlockRenderManager();
        Random random = Random.create(icon.state().getRenderingSeed(icon.pos()));
        // Show every face of the isolated HUD model; retain actual face light,
        // biome colors, model offsets and ambient occlusion from its location.
        matrices.push();
        try {
            //? if <1.21.5 {
            manager.renderBlock(icon.state(), icon.pos(), icon.view(), matrices, vertices, false, random);
            //?} else {
            /*manager.renderBlock(icon.state(), icon.pos(), icon.view(), matrices, vertices, false,
                    manager.getModel(icon.state()).getParts(random));
            *///?}
        } finally { matrices.pop(); }
    }

    //? if <1.21.9 {
    public static void paint(GuiBlockRenderData icon, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        if (icon.state().getRenderType() == BlockRenderType.MODEL) model(icon, matrices, consumers.getBuffer(layer(icon)));
        if (icon.blockEntity() != null) blockEntity(icon.blockEntity(), matrices, consumers, light);
    }

    private static <T extends BlockEntity> void blockEntity(T entity, MatrixStack matrices, VertexConsumerProvider consumers, int light) {
        var renderer = MinecraftClient.getInstance().getBlockEntityRenderDispatcher().get(entity);
        if (renderer == null) return;
        // Use the actual BlockState (and sign text/chest animation where present).
        //? if <1.21.5 {
        renderer.render(entity, 1, matrices, consumers, light, OverlayTexture.DEFAULT_UV);
        //?} else {
        /*renderer.render(entity, 1, matrices, consumers, light, OverlayTexture.DEFAULT_UV, Vec3d.ofCenter(entity.getPos()));
        *///?}
    }
    //?} else {
    /*public static void submit(GuiBlockRenderData icon, MatrixStack matrices,
                              net.minecraft.client.render.command.OrderedRenderCommandQueue queue, int light) {
        if (icon.state().getRenderType() == BlockRenderType.MODEL) {
            queue.submitCustom(matrices, layer(icon), (entry, vertices) -> {
                MatrixStack pose = new MatrixStack();
                pose.peek().copy(entry);
                model(icon, pose, vertices);
            });
        }
        if (icon.blockEntity() != null) blockEntity(icon.blockEntity(), matrices, queue, light);
    }

    private static <T extends BlockEntity, S extends net.minecraft.client.render.block.entity.state.BlockEntityRenderState> void blockEntity(
            T entity, MatrixStack matrices, net.minecraft.client.render.command.OrderedRenderCommandQueue queue, int light) {
        net.minecraft.client.render.block.entity.BlockEntityRenderer<T, S> renderer =
                MinecraftClient.getInstance().getBlockEntityRenderDispatcher().get(entity);
        if (renderer == null) return;
        S state = renderer.createRenderState();
        Vec3d cameraPos = Vec3d.ofCenter(entity.getPos()).add(0, 0, 2);
        renderer.updateRenderState(entity, state, 1, cameraPos, null);
        state.lightmapCoordinates = light;
        var camera = new net.minecraft.client.render.state.CameraRenderState();
        camera.pos = cameraPos;
        renderer.render(state, matrices, queue, camera);
    }
    *///?}
}
