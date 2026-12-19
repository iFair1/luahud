package dev.ifair.luahud.render.pipeline;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/** Text for a draw operation, with the matching Minecraft measurement and drawing paths. */
public sealed interface RenderText {
    static RenderText of(Object value) {
        return value instanceof Text text ? new Formatted(text) : new Literal(String.valueOf(value));
    }

    int width(TextRenderer renderer);

    void draw(DrawContext context, TextRenderer renderer, int x, int y, int color, boolean shadow);

    record Literal(String value) implements RenderText {
        @Override public int width(TextRenderer renderer) {
            return renderer.getWidth(value);
        }

        @Override public void draw(DrawContext context, TextRenderer renderer, int x, int y, int color, boolean shadow) {
            context.drawText(renderer, value, x, y, color, shadow);
        }
    }

    record Formatted(Text value) implements RenderText {
        @Override public int width(TextRenderer renderer) {
            return renderer.getWidth(value.asOrderedText());
        }

        @Override public void draw(DrawContext context, TextRenderer renderer, int x, int y, int color, boolean shadow) {
            context.drawText(renderer, value, x, y, color, shadow);
        }
    }
}
