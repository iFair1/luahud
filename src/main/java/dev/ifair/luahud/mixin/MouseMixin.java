package dev.ifair.luahud.mixin;

import dev.ifair.luahud.core.EventDispatcher;
import net.minecraft.client.Mouse;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class MouseMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"))
    //? if <1.21.9 {
    private void luahud$recordButton(long window, int button, int action, int modifiers, CallbackInfo ci) {
        EventDispatcher.recordKeyInput(window, InputUtil.Type.MOUSE.createFromCode(button), action);
    }
    //?} else {
    /*private void luahud$recordButton(long window, net.minecraft.client.input.MouseInput input, int action, CallbackInfo ci) {
        EventDispatcher.recordKeyInput(window, InputUtil.Type.MOUSE.createFromCode(input.button()), action);
    }
    *///?}
}
