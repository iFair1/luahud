package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.compat.CanvasCompat;
import dev.ifair.luahud.compat.GuiCompat;
import dev.ifair.luahud.render.Opacity;
import dev.ifair.luahud.render.layout.CanvasTransform;
import dev.ifair.luahud.render.layout.RenderDimensions;
import dev.ifair.luahud.render.preview.BlockPainter;
import dev.ifair.luahud.render.preview.EntityPainter;
import dev.ifair.luahud.render.resource.TextureImage;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;

final class RenderPainter {
    private RenderPainter() {}

    static void paint(DrawContext context, TextRenderer textRenderer, RenderLayout layout) {
        for (RenderLayout.PositionedElement positioned : layout.elements()) {
            RenderElement element = positioned.element();
            if (element.opacity() == 0) continue;
            boolean rotateSection = positioned.sectionRotation() != CanvasTransform.IDENTITY;
            boolean rotateElement = positioned.elementRotation() != CanvasTransform.IDENTITY;
            if (rotateSection) CanvasCompat.push(context, positioned.sectionRotation());
            if (rotateElement) CanvasCompat.push(context, positioned.elementRotation());
            Opacity.begin(context, element.opacity());
            try {
                drawBackground(
                        context,
                        element.backgroundColor(),
                        positioned.backgroundX(),
                        positioned.backgroundY(),
                        positioned.backgroundX() + positioned.backgroundWidth(),
                        positioned.backgroundY() + positioned.rowHeight()
                );
                if (element instanceof RenderElement.Texture texture && texture.invertBlend()) {
                    CanvasCompat.nextLayer(context);
                    try {
                        paintContent(context, textRenderer, positioned);
                    } finally {
                        CanvasCompat.nextLayer(context);
                    }
                } else {
                    paintContent(context, textRenderer, positioned);
                }
            } finally {
                Opacity.end(context);
                if (rotateElement) GuiCompat.pop(context);
                if (rotateSection) GuiCompat.pop(context);
            }
        }
    }

    private static void paintContent(
            DrawContext context,
            TextRenderer textRenderer,
            RenderLayout.PositionedElement positioned
    ) {
        RenderElement element = positioned.element();
        int x = positioned.contentX();
        int y = positioned.contentY();

        switch (element) {
            case RenderElement.Canvas canvas -> CanvasPainter.paint(context, textRenderer,
                    canvas.drawing(), x, y, positioned.sectionScale(), positioned.sectionRotation() != CanvasTransform.IDENTITY);
            case RenderElement.Text text -> paintText(
                    context, textRenderer, text, RenderElementMeasurer.effectiveTextScale(text.scale(), positioned.sectionScale()), x, y);
            case RenderElement.Stack stack -> paintItem(
                    context, textRenderer, stack.value(), stack.scale(), positioned.sectionScale(),
                    x, y - 1);
            case RenderElement.Item item -> paintItem(
                    context, textRenderer, item.value(), item.scale(), positioned.sectionScale(),
                    x, y - 1);
            case RenderElement.Block block -> BlockPainter.paint(context, block, positioned.sectionScale(), x, y);
            case RenderElement.Entity entity -> EntityPainter.paint(
                    context, entity.value(), entity.scale(), entity.yaw(), entity.pitch(),
                    entity.fullBright(), entity.useEntityRotation(), positioned.sectionScale(),
                    x, y);
            case RenderElement.Texture texture -> {
                int size = RenderDimensions.scaledIconSize(texture.scale(), positioned.sectionScale());
                paintTexture(context, texture, x, y - 1, size);
            }
        }
    }

    private static void paintTexture(DrawContext context, RenderElement.Texture texture, int x, int y, int size) {
        TextureImage image = texture.image();
        if (image == null) {
            GuiCompat.drawTexture(context, texture.value(), x, y, 0, 0, size, size, size, size, texture.invertBlend());
            return;
        }
        GuiCompat.push(context, x, y, 1);
        try {
            CanvasCompat.scale(context, (float) size / image.width(), (float) size / image.height());
            GuiCompat.drawTexture(context, texture.value(), 0, 0, image.x(), image.y(),
                    image.width(), image.height(), image.sourceWidth(), image.sourceHeight(), texture.invertBlend());
        } finally {
            GuiCompat.pop(context);
        }
    }

    private static void paintText(
            DrawContext context,
            TextRenderer textRenderer,
            RenderElement.Text text,
            float scale,
            int x,
            int y
    ) {
        if (scale == 1f) {
            text.value().draw(context, textRenderer, x, y, text.textColor(), text.shadow());
            return;
        }

        GuiCompat.push(context, x, y, scale);
        text.value().draw(context, textRenderer, 0, 0, text.textColor(), text.shadow());
        GuiCompat.pop(context);
    }

    private static void paintItem(
            DrawContext context,
            TextRenderer textRenderer,
            ItemStack stack,
            float iconScale,
            float sectionScale,
            int x,
            int y
    ) {
        if (stack == null || stack.isEmpty()) return;

        float scale = RenderDimensions.effectiveScale(iconScale, sectionScale);
        float matrixScale = (RenderDimensions.BASE_ICON_SIZE / 16f) * scale;
        GuiCompat.push(context, x, y, matrixScale);
        context.drawItem(stack, 0, 0);
        //? if <1.21.2 {
        context.drawItemInSlot(textRenderer, stack, 0, 0);
        //?} else {
        /*context.drawStackOverlay(textRenderer, stack, 0, 0);
        *///?}
        GuiCompat.pop(context);
    }

    private static void drawBackground(DrawContext context, int color, int x1, int y1, int x2, int y2) {
        if ((color >>> 24) > 0) context.fill(x1, y1, x2, y2, color);
    }
}
