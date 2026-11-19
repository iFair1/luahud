package dev.ifair.luahud.mixin;

import net.minecraft.client.util.InputUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(InputUtil.Key.class)
public interface InputKeyAccessor {
    @Accessor("KEYS")
    static Map<String, InputUtil.Key> luahud$getKeysById() {
        throw new AssertionError();
    }
}
