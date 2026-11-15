package dev.ifair.luahud.render;

/** Copies the HUD icon's crack stage into its independent deferred render snapshot. */
public interface GuiBlockBreaking {
    GuiBlockRenderData luahud$getBlockIcon();
    void luahud$setBlockIcon(GuiBlockRenderData icon);
    int luahud$getBreakStage();
    void luahud$setBreakStage(int stage);
}
