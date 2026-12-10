package dev.ifair.luahud.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ifair.luahud.compat.ChatText;
import net.minecraft.client.gui.screen.ChatScreen;
import net.minecraft.text.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ChatScreen.class)
public abstract class ChatScreenMixin {
    //? if >=1.21.11 {
    /*@WrapOperation(method = "mouseClicked", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/ChatScreen;handleClickEvent(Lnet/minecraft/text/Style;Z)Z"))
    private boolean luahud$runChatCallback(ChatScreen screen, Style style, boolean insert, Operation<Boolean> original) {
        return !insert && ChatText.runClickCallback(style) || original.call(screen, style, insert);
    }
    *///?} else {
    @WrapOperation(method = "mouseClicked", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screen/ChatScreen;handleTextClick(Lnet/minecraft/text/Style;)Z"))
    private boolean luahud$runChatCallback(ChatScreen screen, Style style, Operation<Boolean> original) {
        //? if >=1.21.9 {
        /*boolean insert = net.minecraft.client.MinecraftClient.getInstance().isShiftPressed();
        *///?} else {
        boolean insert = net.minecraft.client.gui.screen.Screen.hasShiftDown();
        //?}
        return !insert && ChatText.runClickCallback(style) || original.call(screen, style);
    }
    //?}
}
