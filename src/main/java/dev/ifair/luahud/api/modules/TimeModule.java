package dev.ifair.luahud.api.modules;

import dev.ifair.luahud.api.LuaApiRegistrar;
import dev.ifair.luahud.api.LuaType;
import net.minecraft.client.MinecraftClient;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

public final class TimeModule {
    private static final long TICKS_PER_DAY = 24000L;
    private static final long TICKS_PER_HOUR = 1000L;
    private static final long TIME_OFFSET = 6000L;

    private static final String[] MOON_PHASES = {
            "full_moon", "waning_gibbous", "third_quarter", "waning_crescent",
            "new_moon", "waxing_crescent", "first_quarter", "waxing_gibbous"
    };

    private TimeModule() {}

    public static void register(LuaApiRegistrar api, MinecraftClient client) {
        api.root().namespace("time", time -> {
            time
                .number("tick", "Tick within the current Minecraft day", () -> (double) (worldTime(client) % TICKS_PER_DAY))
                .integer("day", "Days elapsed in the world", () -> (int) (worldTime(client) / TICKS_PER_DAY))
                .integer("hour", "Minecraft hour", () -> (int) (shiftedTime(client) / TICKS_PER_HOUR))
                .integer("minute", "Minecraft minute", () -> (int) ((shiftedTime(client) % TICKS_PER_HOUR) * 60 / TICKS_PER_HOUR))
                .integer("second", "Minecraft second", () -> (int) (((shiftedTime(client) % TICKS_PER_HOUR) * 3600 / TICKS_PER_HOUR) % 60))
                .string("moonPhase", "Moon phase name (e.g. full_moon or new_moon)", () -> MOON_PHASES[moonPhaseNumber(client)])
                .integer("moonPhaseNumber", "Moon phase number from 0 (full moon) to 7 (waxing gibbous)", () -> moonPhaseNumber(client))
                .bool("canSleep", "Whether it is night or thundering", () -> client.world.isNight() || client.world.isThundering());

            var format = time.function("formatDateTime", LuaType.string(),
                    "Format the current system date and time using a Java DateTimeFormatter pattern and the system locale and time zone.");
            var pattern = format.parameter("pattern", LuaType.string(), "Java date-time pattern, such as dd.MM.yyyy HH:mm");
            format.call(args -> ZonedDateTime.now().format(DateTimeFormatter.ofPattern(args.get(pattern))));
        });
    }

    private static int moonPhaseNumber(MinecraftClient client) {
        return (int) Math.floorMod(worldTime(client) / TICKS_PER_DAY, 8);
    }

    private static long worldTime(MinecraftClient client) {
        return client.world.getTimeOfDay();
    }

    private static long shiftedTime(MinecraftClient client) {
        return (worldTime(client) + TIME_OFFSET) % TICKS_PER_DAY;
    }
}
