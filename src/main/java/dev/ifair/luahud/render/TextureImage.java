package dev.ifair.luahud.render;

import net.minecraft.client.texture.NativeImage;
import net.minecraft.util.Identifier;

public record TextureImage(Identifier id, int width, int height, int averageColor) {
    public static TextureImage fromPixels(Identifier id, NativeImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        long alpha = 0;
        long red = 0;
        long green = 0;
        long blue = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                //? if <1.21.2 {
                int color = image.getColor(x, y); // ABGR
                int r = color & 0xFF;
                int b = (color >>> 16) & 0xFF;
                //?} else {
                /*int color = image.getColorArgb(x, y);
                int r = (color >>> 16) & 0xFF;
                int b = color & 0xFF;
                *///?}
                int a = color >>> 24;
                alpha += a;
                red += r * a;
                green += ((color >>> 8) & 0xFF) * a;
                blue += b * a;
            }
        }
        int average = 0;
        if (alpha > 0) {
            long pixels = (long) width * height;
            average = roundedMean(alpha, pixels) << 24 | roundedMean(red, alpha) << 16
                    | roundedMean(green, alpha) << 8 | roundedMean(blue, alpha);
        }
        return new TextureImage(id, width, height, average);
    }

    private static int roundedMean(long sum, long count) {
        return (int) ((sum + count / 2) / count);
    }
}
