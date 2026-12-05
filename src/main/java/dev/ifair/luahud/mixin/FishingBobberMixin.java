package dev.ifair.luahud.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.ifair.luahud.core.EventDispatcher;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.projectile.FishingBobberEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(FishingBobberEntity.class)
public abstract class FishingBobberMixin {
    @Shadow private boolean caughtFish;

    @WrapMethod(method = "onTrackedDataSet")
    private void luahud$notifyBite(TrackedData<?> data, Operation<Void> original) {
        boolean wasBiting = caughtFish;
        original.call(data);
        if (wasBiting || !caughtFish) return;

        MinecraftClient client = MinecraftClient.getInstance();
        if (client.isOnThread() && client.player != null && client.player.fishHook == (Object) this) {
            EventDispatcher.fireEvent("fishing-bite");
        }
    }
}
