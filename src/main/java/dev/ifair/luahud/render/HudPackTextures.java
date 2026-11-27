package dev.ifair.luahud.render;

import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.core.HudPack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dynamic textures owned by one loaded hudpack. */
public final class HudPackTextures {
    public record Texture(Identifier id, int width, int height) {}

    private final HudPack pack;
    private final Map<String, Texture> textures = new HashMap<>();

    public HudPackTextures(HudPack pack) {
        this.pack = pack;
    }

    public Texture get(String path) {
        return textures.computeIfAbsent(path, this::load);
    }

    public void close() {
        if (textures.isEmpty()) return;
        var manager = MinecraftClient.getInstance().getTextureManager();
        textures.values().forEach(texture -> manager.destroyTexture(texture.id()));
        textures.clear();
    }

    private Texture load(String path) {
        Identifier id = Identifier.of(LuaHUD.MOD_ID, "hudpack/" + UUID.randomUUID());
        NativeImage image = null;
        try {
            try (InputStream stream = pack.openAsset(path)) {
                if (stream == null) throw new IOException("Texture not found in hudpack assets: " + path);
                image = NativeImage.read(stream);
            }
            Texture texture = new Texture(id, image.getWidth(), image.getHeight());
            //? if <1.21.5 {
            var backing = new NativeImageBackedTexture(image);
            //?} else {
            /*var backing = new NativeImageBackedTexture(id::toString, image);
            *///?}
            image = null;
            try {
                MinecraftClient.getInstance().getTextureManager().registerTexture(id, backing);
            } catch (RuntimeException | Error error) {
                backing.close();
                throw error;
            }
            return texture;
        } catch (IOException error) {
            throw new IllegalArgumentException(error.getMessage(), error);
        } finally {
            if (image != null) image.close();
        }
    }
}
