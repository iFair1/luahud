package dev.ifair.luahud.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.option.AttackIndicator;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Slice;

//? if >=1.21.6 {
/*import com.mojang.blaze3d.pipeline.RenderPipeline;
*///?} else if >=1.21.2 {
/*import net.minecraft.client.render.RenderLayer;
import java.util.function.Function;
*///?}

@Mixin(InGameHud.class)
abstract class CrosshairHudMixin {
    @ModifyExpressionValue(method = {"renderCrosshair", "renderHotbar"},
            slice = @Slice(from = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/option/GameOptions;getAttackIndicator()Lnet/minecraft/client/option/SimpleOption;")),
            at = @At(value = "INVOKE", ordinal = 0, target = "Lnet/minecraft/client/option/SimpleOption;getValue()Ljava/lang/Object;"),
            require = 2, allow = 2)
    private Object luahud$hideAttackIndicator(Object mode) {
        return EventDispatcher.isHudElementHidden(VanillaHudElement.ATTACK_INDICATOR) ? AttackIndicator.OFF : mode;
    }

    // The first sprite is the crosshair. The remaining sprites are the attack indicator.
    @WrapWithCondition(method = "renderCrosshair", at = @At(value = "INVOKE", ordinal = 0,
            //? if >=1.21.6 {
            /*target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/util/Identifier;IIII)V"))
    private boolean luahud$showCrosshair(DrawContext context, RenderPipeline pipeline, Identifier texture,
                                        int x, int y, int width, int height) {
            *///?} else if >=1.21.2 {
            /*target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Ljava/util/function/Function;Lnet/minecraft/util/Identifier;IIII)V"))
    private boolean luahud$showCrosshair(DrawContext context, Function<Identifier, RenderLayer> layer, Identifier texture,
                                        int x, int y, int width, int height) {
            *///?} else {
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lnet/minecraft/util/Identifier;IIII)V"))
    private boolean luahud$showCrosshair(DrawContext context, Identifier texture, int x, int y, int width, int height) {
            //?}
        return !EventDispatcher.isHudElementHidden(VanillaHudElement.CROSSHAIR);
    }

    //? if <1.21.5 {
    @WrapWithCondition(method = "renderCrosshair", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/systems/RenderSystem;renderCrosshair(I)V"))
    private boolean luahud$showDebugCrosshair(int size) {
        return !EventDispatcher.isHudElementHidden(VanillaHudElement.CROSSHAIR);
    }
    //?}
}
