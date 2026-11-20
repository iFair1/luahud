package dev.ifair.luahud.mixin;

import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.render.VanillaHudElement;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

//? if <1.21.6 {
import net.minecraft.client.gui.hud.InGameHud;

//? if <1.21.2 {
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;
//?}

@Mixin(InGameHud.class)
abstract class VanillaHudVisibilityMixin {
    @Inject(method = "renderHotbar", at = @At("HEAD"), cancellable = true)
    private void luahud$hideHotbar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.HOTBAR)) ci.cancel();
    }

    @Inject(method = "renderStatusEffectOverlay", at = @At("HEAD"), cancellable = true)
    private void luahud$hideStatusEffects(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.STATUS_EFFECTS)) ci.cancel();
    }

    @Inject(method = "renderHealthBar", at = @At("HEAD"), cancellable = true)
    private void luahud$hideHealthBar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.HEALTH_BAR)) ci.cancel();
    }

    @Inject(method = "renderFood", at = @At("HEAD"), cancellable = true)
    private void luahud$hideFoodBar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.FOOD_BAR)) ci.cancel();
    }

    @Inject(method = "renderArmor", at = @At("HEAD"), cancellable = true)
    private static void luahud$hideArmorBar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.ARMOR_BAR)) ci.cancel();
    }

    //? if <1.21.2 {
    // In 1.21 and 1.21.1 only the two air bubble textures are drawn directly here.
    @WrapWithCondition(method = "renderStatusBars", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lnet/minecraft/util/Identifier;IIII)V"),
            require = 2, allow = 2)
    private boolean luahud$showAirBubble(DrawContext context, Identifier texture, int x, int y, int width, int height) {
        return !EventDispatcher.isHudElementHidden(VanillaHudElement.AIR_BAR);
    }
    //?} else {
    /*@Inject(method = "renderAirBubbles", at = @At("HEAD"), cancellable = true)
    private void luahud$hideAirBar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.AIR_BAR)) ci.cancel();
    }
    *///?}

    @Inject(method = "renderMountHealth", at = @At("HEAD"), cancellable = true)
    private void luahud$hideMountHealth(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.MOUNT_HEALTH)) ci.cancel();
    }

    @Inject(method = "renderExperienceBar", at = @At("HEAD"), cancellable = true)
    private void luahud$hideExperienceBar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.EXPERIENCE_BAR)) ci.cancel();
    }

    @Inject(method = "renderExperienceLevel", at = @At("HEAD"), cancellable = true)
    private void luahud$hideExperienceLevel(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.EXPERIENCE_LEVEL)) ci.cancel();
    }

    @Inject(method = "renderScoreboardSidebar(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/client/render/RenderTickCounter;)V",
            at = @At("HEAD"), cancellable = true)
    private void luahud$hideScoreboard(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.SCOREBOARD)) ci.cancel();
    }

    @Inject(method = "renderCrosshair", at = @At("HEAD"), cancellable = true)
    private void luahud$hideCrosshair(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.CROSSHAIR)) ci.cancel();
    }
}
//?} else {
/*import net.minecraft.client.gui.hud.bar.ExperienceBar;

@Mixin(ExperienceBar.class)
abstract class VanillaHudVisibilityMixin {
    @Inject(method = "renderBar", at = @At("HEAD"), cancellable = true)
    private void luahud$hideExperienceBar(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.EXPERIENCE_BAR)) ci.cancel();
    }
}
*///?}
