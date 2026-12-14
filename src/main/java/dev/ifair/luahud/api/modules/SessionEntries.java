package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.LuaHUD;
import dev.ifair.luahud.render.TextureImage;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.client.option.ServerList;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.level.storage.LevelStorageException;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletionException;

final class SessionEntries {
    sealed interface Entry permits WorldEntry, ServerEntry {
        String name();
        Icon icon();

        default TextureImage image() {
            return icon().get();
        }
    }

    record WorldEntry(String name, Icon icon) implements Entry {}

    record ServerEntry(ServerInfo info, Icon icon) implements Entry {
        @Override public String name() { return info.name; }
        String address() { return info.address; }
    }

    private final MinecraftClient client;
    private final List<Identifier> textures = new ArrayList<>();
    private int connection;
    private IntegratedServer integratedServer;
    private WorldEntry worldEntry;
    private ServerEntry serverEntry;
    private List<WorldEntry> savedWorlds;
    private List<ServerEntry> savedServers;

    SessionEntries(MinecraftClient client) {
        this.client = client;
    }

    Entry active() {
        if (client == null || client.world == null) return null;
        var local = client.getServer();
        if (local != null) {
            if (local != integratedServer) {
                integratedServer = local;
                worldEntry = new WorldEntry(local.getSaveProperties().getLevelName(),
                        new Icon(() -> openWorldIcon(local.getIconFile().orElse(null))));
            }
            return worldEntry;
        }
        var info = client.getCurrentServerEntry();
        if (info == null) return null;
        if (serverEntry == null || serverEntry.info() != info) serverEntry = serverEntry(info);
        return serverEntry;
    }

    List<WorldEntry> worlds() {
        if (client == null) return List.of();
        if (savedWorlds == null) {
            var storage = client.getLevelStorage();
            try {
                savedWorlds = storage.loadSummaries(storage.getLevelList()).join().stream()
                        .map(summary -> new WorldEntry(summary.getDisplayName(),
                                new Icon(() -> openWorldIcon(summary.getIconPath()))))
                        .toList();
            } catch (LevelStorageException | CompletionException error) {
                LuaHUD.LOGGER.warn("Unable to read saved worlds", error);
                savedWorlds = List.of();
            }
        }
        return savedWorlds;
    }

    List<ServerEntry> servers() {
        if (client == null) return List.of();
        if (savedServers == null) {
            var servers = new ServerList(client);
            servers.loadFile();
            List<ServerEntry> entries = new ArrayList<>(servers.size());
            for (int index = 0; index < servers.size(); index++) {
                entries.add(serverEntry(servers.get(index)));
            }
            savedServers = List.copyOf(entries);
        }
        return savedServers;
    }

    Integer ping(ServerEntry entry) {
        return connectedServer(entry) == null ? null : PerformanceModule.latency(client);
    }

    Integer playerCount(ServerEntry entry) {
        return connectedServer(entry) == null ? null : client.getNetworkHandler().getListedPlayerListEntries().size();
    }

    Integer maxPlayers(ServerEntry entry) {
        var info = advertisedStatus(entry);
        return info == null || info.players == null ? null : info.players.max();
    }

    String motd(ServerEntry entry) {
        Text label = motdText(entry);
        return label == null ? null : label.getString();
    }

    Text motdText(ServerEntry entry) {
        var info = advertisedStatus(entry);
        return info == null ? null : info.label;
    }

    private ServerInfo advertisedStatus(ServerEntry entry) {
        var info = connectedServer(entry);
        if (info == null) return null;
        return switch (info.getStatus()) {
            case SUCCESSFUL, INCOMPATIBLE -> info;
            default -> null;
        };
    }

    private ServerInfo connectedServer(ServerEntry entry) {
        var info = client == null || client.world == null ? null : client.getCurrentServerEntry();
        return info != null && info.address.equals(entry.address()) ? info : null;
    }

    private ServerEntry serverEntry(ServerInfo info) {
        return new ServerEntry(info, new Icon(() -> {
            byte[] bytes = info.getFavicon();
            return bytes == null ? null : new ByteArrayInputStream(bytes);
        }));
    }

    private InputStream openWorldIcon(Path path) throws IOException {
        if (path == null || !Files.isRegularFile(path)) return null;
        if (Files.isSymbolicLink(path) && !client.getSymlinkFinder().validate(path).isEmpty()) return null;
        return Files.newInputStream(path);
    }

    void clear() {
        connection++;
        textures.forEach(client.getTextureManager()::destroyTexture);
        textures.clear();
        integratedServer = null;
        worldEntry = null;
        serverEntry = null;
        savedWorlds = null;
        savedServers = null;
    }

    @FunctionalInterface
    private interface IconSource {
        InputStream open() throws IOException;
    }

    final class Icon {
        private final int loadedIn = connection;
        private final IconSource source;
        private TextureImage image;
        private long nextCheck;

        private Icon(IconSource source) {
            this.source = source;
        }

        private TextureImage get() {
            if (loadedIn != connection) return null;
            if (image != null) return image;

            // A newly opened world may take several seconds to generate its thumbnail.
            long now = Util.getMeasuringTimeMs();
            if (now < nextCheck) return null;
            nextCheck = now + 1000;
            try {
                var manager = client.getTextureManager();
                var stream = source.open();
                if (stream == null) return null;
                var id = Identifier.of(LuaHUD.MOD_ID, "session/" + UUID.randomUUID());
                image = TextureImage.upload(manager, id, stream);
                textures.add(id);
                return image;
            } catch (IOException ignored) {
                return null;
            }
        }
    }
}
