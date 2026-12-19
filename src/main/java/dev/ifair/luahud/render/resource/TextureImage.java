package dev.ifair.luahud.render.resource;

import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.texture.TextureManager;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;

public final class TextureImage {
    private record Pixels(Identifier id, int width, int height, int[] argb) {}

    private final Pixels pixels;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private Integer averageColor;

    private TextureImage(Pixels pixels, int x, int y, int width, int height) {
        this.pixels = pixels;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
    }

    public Identifier id() { return pixels.id(); }
    public int sourceWidth() { return pixels.width(); }
    public int sourceHeight() { return pixels.height(); }
    public int x() { return x; }
    public int y() { return y; }
    public int width() { return width; }
    public int height() { return height; }

    public static TextureImage upload(TextureManager manager, Identifier id, InputStream stream) throws IOException {
        NativeImage image = null;
        try {
            try (stream) {
                image = NativeImage.read(stream);
            }
            TextureImage texture = fromPixels(id, image);
            //? if <1.21.5 {
            var backing = new NativeImageBackedTexture(image);
            //?} else {
            /*var backing = new NativeImageBackedTexture(id::toString, image);
            *///?}
            image = null;
            try {
                manager.registerTexture(id, backing);
            } catch (RuntimeException | Error error) {
                backing.close();
                throw error;
            }
            return texture;
        } finally {
            if (image != null) image.close();
        }
    }

    public static TextureImage fromPixels(Identifier id, NativeImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] argb = new int[Math.multiplyExact(width, height)];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                //? if <1.21.2 {
                int abgr = image.getColor(x, y);
                int color = (abgr & 0xFF00FF00) | ((abgr & 0xFF) << 16) | ((abgr >>> 16) & 0xFF);
                //?} else {
                /*int color = image.getColorArgb(x, y);
                *///?}
                argb[y * width + x] = color;
            }
        }
        return new TextureImage(new Pixels(id, width, height, argb), 0, 0, width, height);
    }

    public TextureImage subImage(int x, int y, int width, int height) {
        if (x < 0 || y < 0 || width <= 0 || height <= 0 || (long) x + width > this.width
                || (long) y + height > this.height) {
            throw new IllegalArgumentException("Sub-image bounds must be inside the image with positive dimensions");
        }
        return new TextureImage(pixels, this.x + x, this.y + y, width, height);
    }

    public int getPixel(int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) {
            throw new IllegalArgumentException("Pixel coordinates must be inside the image");
        }
        return pixels.argb()[pixelIndex(x, y)];
    }

    private int pixelIndex(int x, int y) {
        return (this.y + y) * sourceWidth() + this.x + x;
    }

    public int averageColor() {
        if (averageColor == null) averageColor = calculateAverageColor();
        return averageColor;
    }

    private int calculateAverageColor() {
        long alpha = 0;
        long red = 0;
        long green = 0;
        long blue = 0;
        for (int y = 0; y < height; y++) {
            int start = pixelIndex(0, y);
            for (int i = start; i < start + width; i++) {
                int color = pixels.argb()[i];
                int a = color >>> 24;
                alpha += a;
                red += ((color >>> 16) & 0xFF) * a;
                green += ((color >>> 8) & 0xFF) * a;
                blue += (color & 0xFF) * a;
            }
        }
        if (alpha == 0) return 0;
        return roundedMean(alpha, (long) width * height) << 24 | roundedMean(red, alpha) << 16
                | roundedMean(green, alpha) << 8 | roundedMean(blue, alpha);
    }

    private static int roundedMean(long sum, long count) {
        return (int) ((sum + count / 2) / count);
    }
}
