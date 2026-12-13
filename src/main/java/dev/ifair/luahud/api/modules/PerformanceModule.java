package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.PlayerListEntry;

import java.util.Objects;

public final class PerformanceModule {
    private PerformanceModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client) {
        api.root().namespace("perf", perf -> perf
                .integer("fps", "Current rendered frames per second", () -> client.getCurrentFps())
                .integer("maxFps", "Fps limit; 260 if infinite", () -> client.options.getMaxFps().getValue())
                .integer("ping", "Player latency in milliseconds", () -> Objects.requireNonNullElse(latency(client), 0))
                .number("tps", "Integrated-server ticks per second", () -> tps(client)));
    }

    static Integer latency(MinecraftClient client) {
        if (client == null || client.player == null || client.getNetworkHandler() == null) return null;
        PlayerListEntry entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
        return entry == null ? null : entry.getLatency();
    }

    private static double tps(MinecraftClient client) {
        if (client.getServer() == null) return 0;
        float mspt = client.getServer().getAverageTickTime();
        return mspt <= 0 ? 0 : Math.min(20, 1000.0 / mspt);
    }
}
