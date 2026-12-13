package dev.ifair.luahud.mixin;

import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.gui.hud.BossBarHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BossBarHud.class)
abstract class BossBarHudMixin {
    @Inject(method = "render(Lnet/minecraft/client/gui/DrawContext;)V", at = @At("HEAD"), cancellable = true)
    private void luahud$hideBossBars(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.BOSS_BAR)) ci.cancel();
    }
}
