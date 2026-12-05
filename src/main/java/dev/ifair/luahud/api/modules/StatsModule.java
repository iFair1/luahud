package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import dev.ifair.luahud.api.models.ModelRegistryValues;
import dev.ifair.luahud.api.models.RegistryIds;
import net.minecraft.client.MinecraftClient;
import net.minecraft.network.packet.c2s.play.ClientStatusC2SPacket;
import net.minecraft.registry.Registries;
import net.minecraft.stat.Stat;
import net.minecraft.stat.StatHandler;
import net.minecraft.stat.StatType;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.ToIntFunction;

public final class StatsModule {
    private static final LuaType<String> CUSTOM_STAT = LuaType.stringAlias(
            "CustomStatId", "Namespaced custom statistic ID, such as minecraft:walk_one_cm.",
            () -> Registries.CUSTOM_STAT.getIds().stream().map(Object::toString).toList());
    private static final long REQUEST_INTERVAL = TimeUnit.SECONDS.toNanos(5);

    private StatsModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client) {
        registerReader(api, new ToIntFunction<>() {
            private StatHandler lastRequestedStats;
            private long lastRequest;

            @Override
            public int applyAsInt(Stat<?> stat) {
                if (client == null || client.player == null || client.getNetworkHandler() == null) return 0;
                StatHandler stats = client.player.getStatHandler();
                long now = System.nanoTime();
                if (stats != lastRequestedStats || now - lastRequest >= REQUEST_INTERVAL) {
                    client.getNetworkHandler().sendPacket(new ClientStatusC2SPacket(ClientStatusC2SPacket.Mode.REQUEST_STATS));
                    lastRequestedStats = stats;
                    lastRequest = now;
                }
                return stats.getStat(stat);
            }
        });
    }

    static void registerReader(LuaApiRegistrar api, ToIntFunction<Stat<?>> read) {
        var result = LuaType.integer();
        var getStat = api.root().function("getStat", result,
                "Read a local player statistic by category and registry ID. Use the custom category for general statistics. "
                        + "Returns the raw Minecraft value (e.g. centimeters for walk_one_cm), "
                        + "0 before the server sends a value. "
                        + "While queried, values are refreshed from the server at most once every five seconds.");
        var category = getStat.parameter("category", LuaType.string(), "Statistic category");
        var id = getStat.parameter("id", LuaType.string(), "Registry ID for the statistic category");
        getStat.overload(result, LuaType.literal("custom"), CUSTOM_STAT);
        for (String itemCategory : List.of("used", "crafted", "broken", "picked_up", "dropped")) {
            getStat.overload(result, LuaType.literal(itemCategory), RegistryIds.ITEM);
        }
        getStat.overload(result, LuaType.literal("mined"), RegistryIds.BLOCK);
        getStat.overload(result, LuaType.literal("killed"), RegistryIds.ENTITY_TYPE);
        getStat.overload(result, LuaType.literal("killed_by"), RegistryIds.ENTITY_TYPE);
        getStat.call(args -> {
            StatType<?> type = ModelRegistryValues.registryValue(Registries.STAT_TYPE, args.get(category), "statistic category");
            return read.applyAsInt(resolve(type, args.get(id)));
        });
    }

    private static <T> Stat<T> resolve(StatType<T> type, String id) {
        return type.getOrCreateStat(ModelRegistryValues.registryValue(type.getRegistry(), id, "statistic"));
    }
}
