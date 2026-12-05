package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaDoc;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.CoreModels;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ServerInfo;


public class SessionModule {
    private SessionModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client, CoreModels models) {
        api.root().namespace("session", session -> session
                .bool("multiplayer", "Whether it's multiplayer", () -> !client.isInSingleplayer())
                .string("name", "Name of the world or server", () -> getName(client))
                .string("ip", "IP address of the current server", () -> getIp(client))
                .value("mods", LuaType.list(models.mod().type()), LuaDoc.of("Mods loaded by Fabric Loader on the client"),
                        () -> FabricLoader.getInstance().getAllMods().stream().map(ModContainer::getMetadata).toList()));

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
