package dev.ifair.luahud.render.resource;

import net.minecraft.client.texture.NativeImage;
import net.minecraft.resource.ResourceFactory;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Minecraft resources are shared until resource reload. Pack images belong to the active profile. */
public final class TextureResolver {
    public record ImageSize(int width, int height) {}

    private static final Map<Identifier, TextureImage> RESOURCE_IMAGES = new HashMap<>();
    private static final Map<Identifier, ImageSize> IMAGE_SIZES = new HashMap<>();

    private TextureResolver() {}

    public static void clear() {
        RESOURCE_IMAGES.clear();
        IMAGE_SIZES.clear();
    }

    public static ImageSize size(Identifier texture, Supplier<ResourceFactory> resources) {
        return IMAGE_SIZES.computeIfAbsent(texture, id -> readSize(id, resources.get()));
    }

    public static TextureImage load(String path, Supplier<ResourceFactory> resources, HudPackTextures packTextures) {
        TextureImage asset = hudPackImage(path, packTextures);
        if (asset != null) return asset;
        return RESOURCE_IMAGES.computeIfAbsent(parseTexturePath(path), id -> {
            var resource = resources.get().getResource(id)
                    .orElseThrow(() -> new IllegalArgumentException("Texture not found: " + path));
            try (var stream = resource.getInputStream(); NativeImage pixels = NativeImage.read(stream)) {
                TextureImage image = TextureImage.fromPixels(id, pixels);
                IMAGE_SIZES.put(id, new ImageSize(image.sourceWidth(), image.sourceHeight()));
                return image;
            } catch (IOException error) {
                throw new IllegalArgumentException("Cannot read texture: " + path, error);
            }
        });
    }

    public static TextureImage hudPackImage(String path, HudPackTextures packTextures) {
        return packTextures != null && path.indexOf(':') < 0 ? packTextures.get(path) : null;
    }

    public static Identifier textureIdentifier(String path, Predicate<Identifier> resourceExists) {
        Identifier texture = parseTexturePath(path);
        if (!resourceExists.test(texture)) {
            throw new IllegalArgumentException("Texture not found: " + path);
        }
        return texture;
    }

    private static Identifier parseTexturePath(String path) {
        Identifier texture = Identifier.tryParse(path);
        if (texture == null) throw new IllegalArgumentException("Invalid texture path: " + path);
        return texture;
    }

    private static ImageSize readSize(Identifier texture, ResourceFactory resources) {
        try (var stream = resources.getResourceOrThrow(texture).getInputStream();
             NativeImage image = NativeImage.read(stream)) {
            return new ImageSize(image.getWidth(), image.getHeight());
        } catch (IOException error) {
            throw new IllegalArgumentException("Cannot read texture: " + texture, error);
        }
    }
}
