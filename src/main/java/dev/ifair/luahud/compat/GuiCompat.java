package dev.ifair.luahud.compat;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.util.Identifier;

/** Minecraft GUI operations whose signatures differ across supported releases. */
public final class GuiCompat {
    private GuiCompat() {}

    public static void drawTexture(DrawContext context, Identifier texture, int x, int y,
                                   float u, float v, int width, int height, int textureWidth, int textureHeight) {
        drawTexture(context, texture, x, y, u, v, width, height, textureWidth, textureHeight, false);
    }

    public static void drawTexture(DrawContext context, Identifier texture, int x, int y,
                                   float u, float v, int width, int height, int textureWidth, int textureHeight,
                                   boolean invertBlend) {
        //? if <1.21.2 {
        if (invertBlend) {
            boolean wasBlending = org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND);
            com.mojang.blaze3d.systems.RenderSystem.enableBlend();
            com.mojang.blaze3d.systems.RenderSystem.blendFuncSeparate(
                    com.mojang.blaze3d.platform.GlStateManager.SrcFactor.ONE_MINUS_DST_COLOR,
                    com.mojang.blaze3d.platform.GlStateManager.DstFactor.ONE_MINUS_SRC_COLOR,
                    com.mojang.blaze3d.platform.GlStateManager.SrcFactor.ONE,
                    com.mojang.blaze3d.platform.GlStateManager.DstFactor.ZERO);
            try {
                context.drawTexture(texture, x, y, u, v, width, height, textureWidth, textureHeight);
            } finally {
                com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
                if (!wasBlending) com.mojang.blaze3d.systems.RenderSystem.disableBlend();
            }
            return;
        }
        context.drawTexture(texture, x, y, u, v, width, height, textureWidth, textureHeight);
        //?} else if <1.21.6 {
        /*if (invertBlend) {
            //? if <1.21.5 {
            // Keep the crosshair layer's blend function while retaining shader alpha.
            context.draw();
            dev.ifair.luahud.render.Opacity.push(1);
            try {
            //?}
                context.drawTexture(net.minecraft.client.render.RenderLayer::getCrosshair, texture,
                        x, y, u, v, width, height, textureWidth, textureHeight);
            //? if <1.21.5 {
                context.draw();
            } finally {
                dev.ifair.luahud.render.Opacity.pop();
            }
            //?}
        } else {
            context.drawTexture(net.minecraft.client.render.RenderLayer::getGuiTextured, texture,
                    x, y, u, v, width, height, textureWidth, textureHeight);
        }
        *///?} else {
        /*context.drawTexture(invertBlend ? net.minecraft.client.gl.RenderPipelines.CROSSHAIR
                        : net.minecraft.client.gl.RenderPipelines.GUI_TEXTURED,
                texture, x, y, u, v, width, height, textureWidth, textureHeight);
        *///?}
    }

    public static void push(DrawContext context, int x, int y, float scale) {
        //? if <1.21.6 {
        context.getMatrices().push();
        context.getMatrices().translate(x, y, 0);
        context.getMatrices().scale(scale, scale, 1f);
        //?} else {
        /*context.getMatrices().pushMatrix();
        context.getMatrices().translate(x, y);
        context.getMatrices().scale(scale, scale);
        *///?}
    }

    public static void pop(DrawContext context) {
        //? if <1.21.6 {
        context.getMatrices().pop();
        //?} else {
        /*context.getMatrices().popMatrix();
        *///?}
    }
}
