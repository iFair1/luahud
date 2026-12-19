package dev.ifair.luahud.render.pipeline;

import dev.ifair.luahud.render.resource.TextureImage;
import net.minecraft.block.BlockState;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

public sealed interface RenderElement permits RenderElement.Text, RenderElement.Stack, RenderElement.Item, RenderElement.Entity, RenderElement.Block, RenderElement.Texture, RenderElement.Canvas {
    default float opacity() { return 1; }
    int backgroundColor();
    float offsetX();
    float offsetY();

    record Canvas(CanvasDrawing drawing, float offsetX, float offsetY) implements RenderElement {
        @Override public int backgroundColor() { return 0; }
    }

    record Text(
            RenderText value,
            int textColor,
            int backgroundColor,
            boolean shadow,
            float offsetX,
            float offsetY,
            float opacity,
            float scale
    ) implements RenderElement {
        Text(RenderText value, int textColor, int backgroundColor, boolean shadow, float offsetX, float offsetY) {
            this(value, textColor, backgroundColor, shadow, offsetX, offsetY, 1, 1);
        }

        Text(RenderText value, int textColor, int backgroundColor, boolean shadow, float offsetX, float offsetY, float opacity) {
            this(value, textColor, backgroundColor, shadow, offsetX, offsetY, opacity, 1);
        }
    }

    record Stack(
            ItemStack value,
            float scale,
            int backgroundColor,
            float offsetX,
            float offsetY,
            boolean drawAir,
            float opacity
    ) implements RenderElement {
        Stack(ItemStack value, float scale, int backgroundColor, float offsetX, float offsetY, boolean drawAir) {
            this(value, scale, backgroundColor, offsetX, offsetY, drawAir, 1);
        }
    }

    record Item(
            ItemStack value,
            float scale,
            int backgroundColor,
            float offsetX,
            float offsetY,
            float opacity
    ) implements RenderElement {
        Item(ItemStack value, float scale, int backgroundColor, float offsetX, float offsetY) {
            this(value, scale, backgroundColor, offsetX, offsetY, 1);
        }
    }

    record Block(
            BlockState value,
            float scale,
            float yaw,
            float pitch,
            float roll,
            BlockPos sourcePos,
            int breakStage,
            boolean drawAir,
            int backgroundColor,
            float offsetX,
            float offsetY,
            float opacity
    ) implements RenderElement {
        Block(BlockState value, float scale, int backgroundColor, float offsetX, float offsetY, float opacity) {
            this(value, scale, 45, -30, 0, null, -1, false, backgroundColor, offsetX, offsetY, opacity);
        }
    }

    record Entity(
            net.minecraft.entity.Entity value,
            float scale,
            float yaw,
            float pitch,
            boolean fullBright,
            boolean useEntityRotation,
            int backgroundColor,
            float offsetX,
            float offsetY,
            float opacity
    ) implements RenderElement {
        Entity(net.minecraft.entity.Entity value, float scale, float yaw, float pitch, boolean fullBright, boolean useEntityRotation, int backgroundColor, float offsetX, float offsetY) {
            this(value, scale, yaw, pitch, fullBright, useEntityRotation, backgroundColor, offsetX, offsetY, 1);
        }
    }

    record Texture(
            Identifier value,
            float scale,
            int backgroundColor,
            float offsetX,
            float offsetY,
            float opacity,
            TextureImage image,
            boolean invertBlend
    ) implements RenderElement {
        Texture(Identifier value, float scale, int backgroundColor, float offsetX, float offsetY) {
            this(value, scale, backgroundColor, offsetX, offsetY, 1, null, false);
        }
    }
}
