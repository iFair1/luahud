package dev.ifair.luahud.render.preview;

import dev.ifair.luahud.render.layout.RenderDimensions;
import dev.ifair.luahud.render.pipeline.RenderElement;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.DiffuseLighting;
//? if <1.21.9 {
import net.minecraft.client.render.entity.EntityRenderDispatcher;
//?} else {
/*import net.minecraft.client.render.entity.EntityRenderManager;
*///?}
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.boss.dragon.EnderDragonPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class EntityPainter {
    private EntityPainter() {}

    public static void paintCanvas(DrawContext context, RenderElement.Entity entity) {
        paintCanvas(context, entity, 0);
    }

    static void paintCanvas(DrawContext context, RenderElement.Entity entity, float roll) {
        paint(context, entity.value(), 1, entity.yaw(), entity.pitch(), entity.fullBright(),
                entity.useEntityRotation(), 1, 0, 0, roll);
    }

    public static void paint(DrawContext context, Entity entity, float iconScale, float yaw, float pitch,
                      boolean fullBright, boolean useEntityRotation, float sectionScale, int x, int y) {
        paint(context, entity, iconScale, yaw, pitch, fullBright, useEntityRotation, sectionScale, x, y, 0);
    }

    @SuppressWarnings("deprecation")
    static void paint(
            DrawContext context,
            Entity requestedEntity,
            float iconScale,
            float yaw,
            float pitch,
            boolean fullBright,
            boolean useEntityRotation,
            float sectionScale,
            int x,
            int y,
            float screenRotation
    ) {
        Entity entity = renderEntity(requestedEntity);
        if (entity == null || entity.isRemoved()) return;

        int size = RenderDimensions.scaledIconSize(iconScale, sectionScale);
        // Deferred entity draws use screen-space placement and rotation.
        //? if >=1.21.6 {
        /*var pose = context.getMatrices();
        float poseScale = (float) Math.hypot(pose.m00(), pose.m01());
        var center = pose.transformPosition(x + size / 2f, y + size / 2f, new org.joml.Vector2f());
        float scaledSize = size * poseScale;
        x = Math.round(center.x - scaledSize / 2);
        y = Math.round(center.y - scaledSize / 2);
        size = Math.max(1, Math.round(scaledSize));
        screenRotation += (float) Math.atan2(pose.m01(), pose.m00());
        *///?}
        // Block displays have a zero-sized hitbox. Their model occupies a unit cube,
        // centered by BlockPainter; use its diagonal to fit the isometric view.
        boolean blockDisplay = entity instanceof GuiBlockDisplayEntity;
        float modelHeight = blockDisplay ? 0 : entity.getHeight();
        float extent = blockDisplay ? (float) Math.sqrt(3) : Math.max(entity.getWidth(), modelHeight);
        if (!Float.isFinite(extent) || extent <= 0) return;
        float scale = size / extent;

        //? if <1.21.6 {
        float originalYaw = entity.getYaw();
        float originalPitch = entity.getPitch();
        LivingRotation livingRotation = LivingRotation.capture(entity);
        MatrixStack matrices = context.getMatrices();
        EntityRenderDispatcher dispatcher = MinecraftClient.getInstance().getEntityRenderDispatcher();
        Quaternionf dispatcherRotation = new Quaternionf(dispatcher.getRotation());

        if (!useEntityRotation) {
            entity.setYaw(180f);
            entity.setPitch(0f);
            livingRotation.faceForward();
        }
        matrices.push();
        try {
            float yawRadians = (float) Math.toRadians(yaw);
            float pitchRadians = (float) Math.toRadians(pitch);
            Quaternionf verticalRotation = new Quaternionf().rotateX(pitchRadians);
            matrices.translate(x + size / 2f, y + size / 2f, 50);
            matrices.scale(scale, scale, -scale);
            matrices.translate(0, modelHeight / 2f, 0);
            matrices.multiply(new Quaternionf()
                    .rotateZ((float) Math.PI + screenRotation)
                    .mul(verticalRotation)
                    .rotateY(yawRadians));
            //? if <1.21.5 {
            DiffuseLighting.method_34742();
            //?} else {
            /*DiffuseLighting.enableGuiShaderLighting();
            *///?}
            dispatcher.setRotation(new Quaternionf(verticalRotation).conjugate().rotateY((float) Math.PI));
            dispatcher.setRenderShadows(false);
            float entityYaw = useEntityRotation ? originalYaw : 0;
            int light = light(entity, fullBright);
            //? if <1.21.2 {
            RenderSystem.runAsFancy(() -> dispatcher.render(
                    entity, 0, 0, 0, entityYaw, 1, matrices, context.getVertexConsumers(), light));
            //?} else {
            /*context.draw(consumers -> dispatcher.render(
                    entity, 0, 0, 0, 1, matrices, consumers, light));
            *///?}
            context.draw();
        } finally {
            dispatcher.setRenderShadows(true);
            dispatcher.setRotation(dispatcherRotation);
            matrices.pop();
            DiffuseLighting.enableGuiDepthLighting();
            livingRotation.restore();
            entity.setYaw(originalYaw);
            entity.setPitch(originalPitch);
        }
        //?} else {
        /*var dispatcher = MinecraftClient.getInstance().getEntityRenderDispatcher();
        var state = createState(dispatcher.getRenderer(entity), entity, useEntityRotation);
        if (!useEntityRotation && state instanceof net.minecraft.client.render.entity.state.LivingEntityRenderState living) {
            living.bodyYaw = 180f;
            living.relativeHeadYaw = 0f;
            living.pitch = 0f;
        }
        state.displayName = null;
        state.leashDatas = null;
        state.onFire = false;
        // Lighting is read by the deferred entity renderer in 1.21.9+.
        //? if >=1.21.9 {
        state.light = light(entity, fullBright);
        state.shadowPieces.clear();
        state.outlineColor = 0;
        //?} else {
        ((GuiEntityLight) state).luahud$setGuiLight(light(entity, fullBright));
        state.hitbox = null;
        state.debugInfo = null;
        //?}
        Quaternionf vertical = new Quaternionf().rotateX((float) Math.toRadians(pitch));
        Quaternionf rotation = new Quaternionf().rotateZ((float) Math.PI + screenRotation)
                .mul(vertical).rotateY((float) Math.toRadians(yaw));
        // The deferred renderer clips to its render texture, even without a scissor.
        // Use the screen as the viewport so heads and animated limbs can overflow
        // the layout slot, keeping the original hitbox-based scale and position.
        int viewportWidth = context.getScaledWindowWidth();
        int viewportHeight = context.getScaledWindowHeight();
        context.addEntity(state, scale,
                viewportTranslation(x, y, size, modelHeight, scale, viewportWidth, viewportHeight),
                rotation, vertical, 0, 0, viewportWidth, viewportHeight);
        *///?}
    }

    private static int light(Entity entity, boolean fullBright) {
        if (fullBright) return 0xF000F0;
        if (entity instanceof GuiBlockDisplayEntity) return 0xF000F0;
        return MinecraftClient.getInstance().getEntityRenderDispatcher().getLight(entity, 1);
    }

    static Entity renderEntity(Entity entity) {
        // Dragon hitbox parts share their owner's entity type, but the renderer
        // only accepts the dragon itself. Resolve before sizing or rendering.
        return entity instanceof EnderDragonPart part ? part.owner : entity;
    }

    static Vector3f viewportTranslation(
            int x, int y, int size, float entityHeight, float scale, int viewportWidth, int viewportHeight) {
        // Translation is applied after scaling but before rotation. Compensate
        // for the new viewport center in model units, independent of animation.
        return new Vector3f(
                (x + size / 2f - viewportWidth / 2f) / scale,
                entityHeight / 2f + (y + size / 2f - viewportHeight / 2f) / scale,
                0);
    }

    private record LivingRotation(
            LivingEntity entity,
            float bodyYaw,
            float headYaw,
            float prevHeadYaw
    ) {
        private static LivingRotation capture(Entity entity) {
            return entity instanceof LivingEntity living
                    //? if <1.21.5 {
                    ? new LivingRotation(living, living.bodyYaw, living.headYaw, living.prevHeadYaw)
                    //?} else {
                    /* ? new LivingRotation(living, living.bodyYaw, living.headYaw, living.lastHeadYaw)
                    *///?}
                    : new LivingRotation(null, 0, 0, 0);
        }

        private void faceForward() {
            if (entity == null) return;
            entity.bodyYaw = 180f;
            entity.headYaw = 180f;
            //? if <1.21.5 {
            entity.prevHeadYaw = 180f;
            //?} else {
            /*entity.lastHeadYaw = 180f;
            *///?}
        }

        private void restore() {
            if (entity == null) return;
            entity.bodyYaw = bodyYaw;
            entity.headYaw = headYaw;
            //? if <1.21.5 {
            entity.prevHeadYaw = prevHeadYaw;
            //?} else {
            /*entity.lastHeadYaw = prevHeadYaw;
            *///?}
        }
    }

    //? if >=1.21.6 {
    /*private static <E extends Entity, S extends net.minecraft.client.render.entity.state.EntityRenderState> S createState(
            net.minecraft.client.render.entity.EntityRenderer<E, S> renderer, E entity, boolean useEntityRotation) {
        float originalYaw = entity.getYaw();
        float originalPitch = entity.getPitch();
        LivingRotation livingRotation = LivingRotation.capture(entity);
        if (!useEntityRotation) {
            entity.setYaw(180f);
            entity.setPitch(0f);
            livingRotation.faceForward();
        }
        try {
            // A fresh snapshot prevents multiple icons of one entity type from
            // sharing the renderer's mutable state while drawing is deferred.
            S state = renderer.createRenderState();
            renderer.updateRenderState(entity, state, 1);
            return state;
        } finally {
            livingRotation.restore();
            entity.setYaw(originalYaw);
            entity.setPitch(originalPitch);
        }
    }
    *///?}
}
