package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.CoreModels;
import dev.ifair.luahud.render.TextureImage;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.List;
import java.util.UUID;

public class SessionModule {
    private SessionModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models,
                                LuaType<TextureImage> image, LuaType<AbstractClientPlayerEntity> player) {
        var icon = new SessionIcon(client);
        if (client != null) {
            ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> minecraft.execute(icon::clear));
        }
        api.root().namespace("session", session -> session
                .bool("multiplayer", "Whether it's multiplayer", () -> !client.isInSingleplayer())
                .string("name", "Name of the world or server", () -> getName(client))
                .string("ip", "IP address of the current server", () -> getIp(client))
                .value("icon", LuaType.optional(image),
                        LuaDoc.of("Current world's thumbnail or server's icon, or nil when unavailable"), icon::get)
                .value("mods", LuaType.list(models.mod().type()), LuaDoc.of("Mods loaded by Fabric Loader on the client"),
                        () -> FabricLoader.getInstance().getAllMods().stream().map(ModContainer::getMetadata).toList())
                .function("getPlayers", LuaType.list(player),
                        "Players loaded in the client world, including the local player when loaded. Returns an empty list without a world.")
                .call(arguments -> client == null || client.world == null
                        ? List.of() : List.copyOf(client.world.getPlayers())));
    }

    private static final class SessionIcon {
        private final MinecraftClient client;
        private TextureImage image;
        private long nextCheck;

        private SessionIcon(MinecraftClient client) {
            this.client = client;
        }

        private TextureImage get() {
            if (client == null || client.world == null) return null;
            if (image != null) return image;

            // Minecraft can take several seconds after joining to save a new world's thumbnail.
            long now = Util.getMeasuringTimeMs();
            if (now < nextCheck) return null;
            nextCheck = now + 1000;
            try {
                var manager = client.getTextureManager();
                var id = Identifier.of(LuaHUD.MOD_ID, "session/" + UUID.randomUUID());
                InputStream stream = openIcon();
                if (stream == null) return null;
                image = TextureImage.upload(manager, id, stream);
            } catch (IOException ignored) {
                return null;
            }
            return image;
        }

        private InputStream openIcon() throws IOException {
            var server = client.getServer();
            if (server != null) {
                var path = server.getIconFile().orElse(null);
                return path != null && Files.isRegularFile(path) ? Files.newInputStream(path) : null;
            }
            var entry = client.getCurrentServerEntry();
            byte[] favicon = entry == null ? null : entry.getFavicon();
            return favicon == null ? null : new ByteArrayInputStream(favicon);
        }

        private void clear() {
            if (image != null) client.getTextureManager().destroyTexture(image.id());
            image = null;
            nextCheck = 0;
        }
    }

    private static Boolean isMultiplayer(MinecraftClient client) {
        return !client.isInSingleplayer();
    }

    private static ServerInfo getCurrentServer(MinecraftClient client) {
        return client.getCurrentServerEntry();
    }

    private static String getIp(MinecraftClient client) {
        return isMultiplayer(client) ? getCurrentServer(client).address : "";
    }

    private static String getName(MinecraftClient client) {
        if (isMultiplayer(client)) {
            return getCurrentServer(client).name;
        }
        return client.getServer().getSaveProperties().getLevelName();
    }
}
