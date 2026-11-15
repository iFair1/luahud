package dev.ifair.luahud.mixin;

import dev.ifair.luahud.render.BlockBreakOverlay;
import dev.ifair.luahud.render.GuiBlockDisplayEntity;
import dev.ifair.luahud.render.GuiBlockBreaking;
import dev.ifair.luahud.render.GuiBlockModels;
import net.minecraft.client.render.entity.DisplayEntityRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DisplayEntityRenderer.BlockDisplayEntityRenderer.class)
public abstract class GuiBlockDisplayRendererMixin {
    //? if <1.21.2 {
    @Inject(method = "render(Lnet/minecraft/entity/decoration/DisplayEntity$BlockDisplayEntity;Lnet/minecraft/entity/decoration/DisplayEntity$BlockDisplayEntity$Data;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IF)V", at = @At("HEAD"), cancellable = true)
    private void luahud$renderIcon(BlockDisplayEntity entity, BlockDisplayEntity.Data data, MatrixStack matrices,
                               net.minecraft.client.render.VertexConsumerProvider consumers, int light, float progress, CallbackInfo ci) {
        if (entity instanceof GuiBlockDisplayEntity icon && icon.icon != null) {
            GuiBlockModels.paint(icon.icon, matrices, consumers, light);
            BlockBreakOverlay.paint(icon.icon, icon.breakStage, matrices, consumers, light);
            ci.cancel();
        }
    }
    //?} else {
    /*@Inject(method = "updateRenderState(Lnet/minecraft/entity/decoration/DisplayEntity$BlockDisplayEntity;Lnet/minecraft/client/render/entity/state/BlockDisplayEntityRenderState;F)V", at = @At("TAIL"))
    private void luahud$snapshot(BlockDisplayEntity entity, net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState state,
                                 float delta, CallbackInfo ci) {
        ((GuiBlockBreaking) state).luahud$setBreakStage(entity instanceof GuiBlockDisplayEntity icon ? icon.breakStage : -1);
        ((GuiBlockBreaking) state).luahud$setBlockIcon(entity instanceof GuiBlockDisplayEntity icon ? icon.icon : null);
    }

    //? if <1.21.9 {
    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/BlockDisplayEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/VertexConsumerProvider;IF)V", at = @At("HEAD"), cancellable = true)
    private void luahud$renderIcon(net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState state, MatrixStack matrices,
                               net.minecraft.client.render.VertexConsumerProvider consumers, int light, float progress, CallbackInfo ci) {
        var icon = ((GuiBlockBreaking) state).luahud$getBlockIcon();
        if (icon == null) return;
        GuiBlockModels.paint(icon, matrices, consumers, light);
        BlockBreakOverlay.paint(icon, ((GuiBlockBreaking) state).luahud$getBreakStage(), matrices, consumers, light);
        ci.cancel();
    }
    //?} else {
    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/BlockDisplayEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;IF)V", at = @At("HEAD"), cancellable = true)
    private void luahud$renderIcon(net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState state, MatrixStack matrices,
                               net.minecraft.client.render.command.OrderedRenderCommandQueue queue, int light, float progress, CallbackInfo ci) {
        var icon = ((GuiBlockBreaking) state).luahud$getBlockIcon();
        if (icon == null) return;
        GuiBlockModels.submit(icon, matrices, queue, light);
        BlockBreakOverlay.submit(icon, ((GuiBlockBreaking) state).luahud$getBreakStage(), matrices, queue, light);
        ci.cancel();
    }
    //?}
    *///?}
}
