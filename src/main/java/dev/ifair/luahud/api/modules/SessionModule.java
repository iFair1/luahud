package dev.ifair.luahud.api.modules;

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

import java.util.List;

public class SessionModule {
    private SessionModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models,
                                LuaType<TextureImage> image, LuaType<AbstractClientPlayerEntity> player) {
        var entries = new SessionEntries(client);
        if (client != null) {
            ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> minecraft.execute(entries::clear));
        }

        var world = api.model("WorldEntry", SessionEntries.WorldEntry.class);
        world.field("kind", LuaType.literal("world"), "Entry kind", entry -> "world");
        world.string("name", "World name", SessionEntries.WorldEntry::name);
        world.optionalField("icon", image, "World thumbnail if available", SessionEntries.WorldEntry::image);

        var server = api.model("ServerEntry", SessionEntries.ServerEntry.class);
        server.field("kind", LuaType.literal("server"), "Entry kind", entry -> "server");
        server.string("name", "Server name", SessionEntries.ServerEntry::name);
        server.optionalField("icon", image, "Server icon if available", SessionEntries.ServerEntry::image);
        server.string("address", "Server address, including any specified port", SessionEntries.ServerEntry::address);
        server.optionalInteger("ping", "Local player's latency in milliseconds on the active connection", entries::ping);
        server.optionalInteger("playerCount", "Number of players listed in the active server's player list", entries::playerCount);
        server.optionalInteger("maxPlayers", "Player capacity advertised by the connected server, if available", entries::maxPlayers);
        server.optionalString("motd", "Plain-text description advertised by the connected server, if available", entries::motd);

        LuaType<SessionEntries.Entry> entryType = LuaType.union(world.type(), server.type());
        api.root().namespace("session", session -> {
            session.value("entry", LuaType.optional(entryType), LuaDoc.of("The active world or server"), entries::active)
                    .bool("multiplayer", "Whether it's multiplayer", () -> client != null && !client.isInSingleplayer())
                    .string("name", "Name of the world or server. See also session.entry.name.", () -> {
                        var entry = entries.active();
                        return entry == null ? "" : entry.name();
                    })
                    .string("ip", "Address of the current server. See also session.entry.address.", () ->
                            entries.active() instanceof SessionEntries.ServerEntry entry ? entry.address() : "")
                    .value("icon", LuaType.optional(image),
                            LuaDoc.of("Current world thumbnail or server icon. See also session.entry.icon."), () -> {
                                var entry = entries.active();
                                return entry == null ? null : entry.image();
                            })
                    .value("mods", LuaType.list(models.mod().type()), LuaDoc.of("Mods loaded by Fabric Loader on the client"),
                            () -> FabricLoader.getInstance().getAllMods().stream().map(ModContainer::getMetadata).toList());
            session.function("getPlayers", LuaType.list(player),
                            "Players loaded in the client world, including the local player when loaded. Returns an empty list without a world.")
                    .call(arguments -> client == null || client.world == null
                            ? List.of() : List.copyOf(client.world.getPlayers()));
            session.function("getWorlds", LuaType.list(world.type()),
                            "Saved local worlds in world selection order. The list is loaded once per connection.")
                    .call(arguments -> entries.worlds());
            session.function("getServers", LuaType.list(server.type()),
                            "Saved servers in multiplayer menu order. The list is loaded once per connection. Status is available only for the active server.")
                    .call(arguments -> entries.servers());
        });
    }
}
