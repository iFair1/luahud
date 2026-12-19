package dev.ifair.luahud.render.resource;

import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.profile.HudPack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.Identifier;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Dynamic textures owned by one loaded hudpack. */
public final class HudPackTextures {
    private final HudPack pack;
    private final Map<String, TextureImage> textures = new HashMap<>();

    public HudPackTextures(HudPack pack) {
        this.pack = pack;
    }

    public TextureImage get(String path) {
        return textures.computeIfAbsent(path, this::load);
    }

    public void close() {
        if (textures.isEmpty()) return;
        var manager = MinecraftClient.getInstance().getTextureManager();
        textures.values().forEach(texture -> manager.destroyTexture(texture.id()));
        textures.clear();
    }

    private TextureImage load(String path) {
        Identifier id = Identifier.of(LuaHUD.MOD_ID, "hudpack/" + UUID.randomUUID());
        var manager = MinecraftClient.getInstance().getTextureManager();
        try {
            InputStream stream = pack.openAsset(path);
            if (stream == null) throw new IOException("Texture not found in hudpack assets: " + path);
            return TextureImage.upload(manager, id, stream);
        } catch (IOException error) {
            throw new IllegalArgumentException(error.getMessage(), error);
        }
    }
}
