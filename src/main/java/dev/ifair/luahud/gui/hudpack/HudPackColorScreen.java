package dev.ifair.luahud.gui.hudpack;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.screen.ScreenTexts;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

import java.awt.Color;
import java.util.HexFormat;
import java.util.function.IntConsumer;

final class HudPackColorScreen extends Screen {
    private static final int GAP = 8;
    private static final int BAR_WIDTH = 28;

    private final Screen parent;
    private final IntConsumer onDone;
    private float hue;
    private float saturation;
    private float brightness;
    private float opacity;
    private ColorControl square;
    private ColorControl hueBar;
    private ColorControl alphaBar;
    private Text colorLabel;

    HudPackColorScreen(Screen parent, Text title, int color, IntConsumer onDone) {
        super(title);
        this.parent = parent;
        this.onDone = onDone;
        float[] hsv = Color.RGBtoHSB(color >> 16 & 255, color >> 8 & 255, color & 255, null);
        hue = hsv[0];
        saturation = hsv[1];
        brightness = hsv[2];
        opacity = (color >>> 24) / 255f;
        updateColorLabel();
    }

    @Override
    protected void init() {
        int size = Math.clamp(Math.min(height - 82, width - 2 * BAR_WIDTH - 4 * GAP), 32, 136);
        int panelWidth = size + 2 * (GAP + BAR_WIDTH);
        int x = (width - panelWidth) / 2;
        int y = (height - size - 26) / 2;
        square = addDrawableChild(new ColorControl(Channel.SATURATION_BRIGHTNESS, x, y, size, size));
        hueBar = addDrawableChild(new ColorControl(Channel.HUE, square.getRight() + GAP, y, BAR_WIDTH, size));
        alphaBar = addDrawableChild(new ColorControl(Channel.ALPHA, hueBar.getRight() + GAP, y, BAR_WIDTH, size));

        int footerY = square.getBottom() + ColorSwatchButton.SWATCH_SIZE + 2 * GAP;
        int buttonWidth = (panelWidth - GAP) / 2;
        addDrawableChild(ButtonWidget.builder(ScreenTexts.CANCEL, button -> close())
                .dimensions(x, footerY, buttonWidth, ButtonWidget.DEFAULT_HEIGHT).build());
        addDrawableChild(ButtonWidget.builder(ScreenTexts.DONE, button -> {
            onDone.accept(color());
            close();
        }).dimensions(x + buttonWidth + GAP, footerY, buttonWidth, ButtonWidget.DEFAULT_HEIGHT).build());
    }

    @Override
    public void close() {
        MinecraftClient.getInstance().setScreen(parent);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        super.render(context, mouseX, mouseY, delta);
        context.drawCenteredTextWithShadow(textRenderer, textRenderer.trimToWidth(title.getString(), width - 2 * GAP),
                width / 2, square.getY() - 26, 0xFFFFFFFF);
        drawBarLabel(context, hueBar);
        drawBarLabel(context, alphaBar);
        int previewY = square.getBottom() + GAP;
        ColorSwatchButton.drawSwatch(context, square.getX(), previewY, color());
        context.drawTextWithShadow(textRenderer, colorLabel, square.getX() + ColorSwatchButton.SWATCH_SIZE + GAP,
                previewY + (ColorSwatchButton.SWATCH_SIZE - textRenderer.fontHeight) / 2, 0xFFFFFFFF);
    }

    private void drawBarLabel(DrawContext context, ColorControl bar) {
        context.drawCenteredTextWithShadow(textRenderer, bar.getMessage(), bar.getX() + BAR_WIDTH / 2,
                bar.getY() - textRenderer.fontHeight - 3, 0xFFE0E0E0);
    }

    private int color() {
        return (Color.HSBtoRGB(hue, saturation, brightness) & 0xFFFFFF) | (Math.round(opacity * 255) << 24);
    }

    private void updateColorLabel() {
        colorLabel = Text.literal(HexFormat.of().withUpperCase().toHexDigits(color()));
    }

    private enum Channel {
        SATURATION_BRIGHTNESS("saturation_brightness"), HUE("hue"), ALPHA("alpha");

        private final Text label;

        Channel(String key) {
            label = Text.translatable("gui.luahud.settings." + key);
        }
    }

    private final class ColorControl extends ClickableWidget {
        private final Channel channel;

        ColorControl(Channel channel, int x, int y, int width, int height) {
            super(x, y, width, height, channel.label);
            this.channel = channel;
        }

        @Override
        protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            int right = getRight();
            int bottom = getBottom();
            int outline = isFocused() ? 0xFFFFFFFF : 0xFF555555;
            context.fill(x - 1, y - 1, right + 1, bottom + 1, outline);

            switch (channel) {
                case SATURATION_BRIGHTNESS -> {
                    for (int column = 0; column < getWidth(); column++) {
                        int top = Color.HSBtoRGB(hue, column / (float) (getWidth() - 1), 1);
                        context.fillGradient(x + column, y, x + column + 1, bottom, top, 0xFF000000);
                    }
                    int markerX = x + Math.round(saturation * (getWidth() - 1));
                    int markerY = y + Math.round((1 - brightness) * (getHeight() - 1));
                    drawMarker(context, markerX - 3, markerY - 3, markerX + 4, markerY + 4);
                }
                case HUE -> {
                    for (int row = 0; row < getHeight(); row++) {
                        int rgb = Color.HSBtoRGB(row / (float) (getHeight() - 1), 1, 1);
                        context.fill(x, y + row, right, y + row + 1, rgb);
                    }
                    int markerY = y + Math.round(hue * (getHeight() - 1));
                    drawMarker(context, x - 2, markerY - 2, right + 2, markerY + 3);
                }
                case ALPHA -> {
                    ColorSwatchButton.drawCheckerboard(context, x, y, getWidth(), getHeight());
                    int rgb = color() & 0xFFFFFF;
                    context.fillGradient(x, y, right, bottom, rgb | 0xFF000000, rgb);
                    int markerY = y + Math.round((1 - opacity) * (getHeight() - 1));
                    drawMarker(context, x - 2, markerY - 2, right + 2, markerY + 3);
                }
            }
        }

        private void drawMarker(DrawContext context, int left, int top, int right, int bottom) {
            // Keep the selected pixel visible inside a white outline with a black edge.
            context.drawHorizontalLine(left, right - 1, top, 0xFF000000);
            context.drawHorizontalLine(left, right - 1, bottom - 1, 0xFF000000);
            context.drawVerticalLine(left, top - 1, bottom, 0xFF000000);
            context.drawVerticalLine(right - 1, top - 1, bottom, 0xFF000000);
            context.drawHorizontalLine(left + 1, right - 2, top + 1, 0xFFFFFFFF);
            context.drawHorizontalLine(left + 1, right - 2, bottom - 2, 0xFFFFFFFF);
            context.drawVerticalLine(left + 1, top, bottom - 1, 0xFFFFFFFF);
            context.drawVerticalLine(right - 2, top, bottom - 1, 0xFFFFFFFF);
        }

        @Override
        protected void appendClickableNarrations(NarrationMessageBuilder builder) {
            appendDefaultNarrations(builder);
        }

        @Override
        //? if <1.21.9 {
        public void onClick(double mouseX, double mouseY) {
            select(mouseX, mouseY);
        }

        @Override
        protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
            select(mouseX, mouseY);
        }
        //?} else {
        /*public void onClick(net.minecraft.client.gui.Click click, boolean doubled) {
            select(click.x(), click.y());
        }

        @Override
        protected void onDrag(net.minecraft.client.gui.Click click, double deltaX, double deltaY) {
            select(click.x(), click.y());
        }
        *///?}

        private void select(double mouseX, double mouseY) {
            float y = (float) Math.clamp((mouseY - getY()) / (getHeight() - 1), 0, 1);
            switch (channel) {
                case SATURATION_BRIGHTNESS -> {
                    saturation = (float) Math.clamp((mouseX - getX()) / (getWidth() - 1), 0, 1);
                    brightness = 1 - y;
                }
                case HUE -> hue = y;
                case ALPHA -> opacity = 1 - y;
            }
            updateColorLabel();
        }

        @Override
        //? if <1.21.9 {
        public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        //?} else {
        /*public boolean keyPressed(net.minecraft.client.input.KeyInput input) {
            int keyCode = input.key();
        *///?}
            int horizontal = switch (keyCode) {
                case GLFW.GLFW_KEY_LEFT -> -1;
                case GLFW.GLFW_KEY_RIGHT -> 1;
                default -> 0;
            };
            int vertical = switch (keyCode) {
                case GLFW.GLFW_KEY_UP -> -1;
                case GLFW.GLFW_KEY_DOWN -> 1;
                default -> 0;
            };
            if (channel == Channel.SATURATION_BRIGHTNESS && (horizontal != 0 || vertical != 0)) {
                saturation = Math.clamp(saturation + horizontal * 0.01f, 0, 1);
                brightness = Math.clamp(brightness - vertical * 0.01f, 0, 1);
            } else if (channel == Channel.HUE && vertical != 0) {
                hue = Math.clamp(hue + vertical / 360f, 0, 1);
            } else if (channel == Channel.ALPHA && vertical != 0) {
                opacity = Math.clamp(opacity - vertical / 255f, 0, 1);
            } else {
                return false;
            }
            updateColorLabel();
            return true;
        }
    }
}
