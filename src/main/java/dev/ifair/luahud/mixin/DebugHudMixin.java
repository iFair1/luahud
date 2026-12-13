//? if >=1.21.5 {
/*package dev.ifair.luahud.mixin;

import dev.ifair.luahud.core.EventDispatcher;
import dev.ifair.luahud.render.VanillaHudElement;
import net.minecraft.client.gui.hud.DebugHud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DebugHud.class)
abstract class DebugHudMixin {
    @Inject(method = "renderDebugCrosshair", at = @At("HEAD"), cancellable = true)
    private void luahud$hideDebugCrosshair(CallbackInfo ci) {
        if (EventDispatcher.isHudElementHidden(VanillaHudElement.CROSSHAIR)) ci.cancel();
    }
}
*///?}
