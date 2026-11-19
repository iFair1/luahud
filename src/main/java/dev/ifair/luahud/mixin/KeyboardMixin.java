package dev.ifair.luahud.mixin;

import dev.ifair.luahud.core.EventDispatcher;
import net.minecraft.client.Keyboard;
import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public abstract class KeyboardMixin {
    @Inject(method = "onKey", at = @At("HEAD"))
    //? if <1.21.9 {
    private void luahud$recordKey(long window, int key, int scancode, int action, int modifiers, CallbackInfo ci) {
        EventDispatcher.recordKeyInput(window, InputUtil.fromKeyCode(key, scancode), action);
    }
    //?} else {
    /*private void luahud$recordKey(long window, int action, net.minecraft.client.input.KeyInput input, CallbackInfo ci) {
        EventDispatcher.recordKeyInput(window, InputUtil.fromKeyCode(input), action);
    }
    *///?}
}
