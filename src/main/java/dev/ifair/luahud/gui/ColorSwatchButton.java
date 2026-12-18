package dev.ifair.luahud.gui;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;

final class ColorSwatchButton extends ButtonWidget {
    static final int SWATCH_SIZE = 15;

    private int color;

    ColorSwatchButton(PressAction onPress) {
        super(0, 0, DEFAULT_HEIGHT, DEFAULT_HEIGHT, net.minecraft.text.Text.empty(), onPress,
                ignored -> label());
        setTooltip(Tooltip.of(label()));
    }

    private static net.minecraft.text.MutableText label() {
        return net.minecraft.text.Text.translatable("gui.luahud.settings.choose_color");
    }

    void setColor(int color) {
        this.color = color;
    }

    @Override
    //? if <1.21.11 {
    protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
        super.renderWidget(context, mouseX, mouseY, delta);
    //?} else {
    /*protected void drawIcon(DrawContext context, int mouseX, int mouseY, float delta) {
        drawButton(context);
    *///?}
        int x = getX() + (getWidth() - SWATCH_SIZE) / 2;
        int y = getY() + (getHeight() - SWATCH_SIZE) / 2;
        drawSwatch(context, x, y, color);
    }

    static void drawSwatch(DrawContext context, int x, int y, int color) {
        drawCheckerboard(context, x, y, SWATCH_SIZE, SWATCH_SIZE);
        context.fill(x, y, x + SWATCH_SIZE, y + SWATCH_SIZE, color);
    }

    static void drawCheckerboard(DrawContext context, int x, int y, int width, int height) {
        int tile = SWATCH_SIZE / 5;
        context.fill(x, y, x + width, y + height, 0xFFC8C8C8);
        for (int row = 0; row < height; row += tile) {
            for (int column = (row / tile % 2) * tile; column < width; column += 2 * tile) {
                context.fill(x + column, y + row, x + Math.min(column + tile, width),
                        y + Math.min(row + tile, height), 0xFF888888);
            }
        }
    }
}
