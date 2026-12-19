//? if >=1.21.2 {
/*package dev.ifair.luahud.mixin;

import dev.ifair.luahud.render.preview.GuiBlockBreaking;
import dev.ifair.luahud.render.preview.GuiBlockRenderData;
import net.minecraft.client.render.entity.state.BlockDisplayEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockDisplayEntityRenderState.class)
public abstract class GuiBlockDisplayStateMixin implements GuiBlockBreaking {
    @Unique private GuiBlockRenderData luahud$icon;
    @Override public GuiBlockRenderData luahud$getBlockIcon() { return luahud$icon; }
    @Override public void luahud$setBlockIcon(GuiBlockRenderData icon) { luahud$icon = icon; }

    @Unique private int luahud$breakStage = -1;

    @Override public int luahud$getBreakStage() { return luahud$breakStage; }
    @Override public void luahud$setBreakStage(int stage) { luahud$breakStage = stage; }
}
*///?}
