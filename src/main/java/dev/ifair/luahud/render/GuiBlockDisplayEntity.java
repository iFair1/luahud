package dev.ifair.luahud.render;

import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.decoration.DisplayEntity.BlockDisplayEntity;

/** Private, unspawned display used only by HUD block icons. */
public final class GuiBlockDisplayEntity extends BlockDisplayEntity {
    public int breakStage = -1;
    public int light = 0xF000F0;
    public GuiBlockRenderData icon;

    public GuiBlockDisplayEntity(ClientWorld world) {
        super(EntityType.BLOCK_DISPLAY, world);
    }
}
